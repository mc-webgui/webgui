#!/usr/bin/env bash
#
# CI smoke test for the Paper plugin: download a real Paper server for one Minecraft version,
# start it headless with the plugin, and assert that the plugin enables, answers
# /webgui status, and that the server stops cleanly.
#
# Usage: paper-smoke-test.sh <minecraft-version> <plugin-jar> [timeout-seconds]
#   e.g. paper-smoke-test.sh 1.21.11 paper/build/libs/webgui-paper-2.3.0.jar 300
#
# Uses whatever `java` is on PATH; Minecraft 26 needs Java 25, older versions run on 21.

set -uo pipefail

MC="${1:?usage: paper-smoke-test.sh <minecraft-version> <plugin-jar> [timeout-seconds]}"
JAR="${2:?plugin jar}"
TIMEOUT="${3:-300}"

DIR="$(mktemp -d)"
LOG="$DIR/server.log"
cleanup() {
    [ -n "${SERVER_PID:-}" ] && kill -KILL "$SERVER_PID" 2>/dev/null || true
    exec 3>&- 2>/dev/null || true
}
trap cleanup EXIT

echo "==> Paper $MC: finding the newest build"
API="https://fill.papermc.io/v3/projects/paper/versions/$MC/builds/latest"
META="$(curl -fsSL -A "webgui-ci (github.com/mc-webgui/webgui)" "$API")" || { echo "::error::no Paper build for $MC"; exit 1; }
URL="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["downloads"]["server:default"]["url"])' <<<"$META")"
SHA="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["downloads"]["server:default"]["checksums"]["sha256"])' <<<"$META")"
curl -fsSL -A "webgui-ci (github.com/mc-webgui/webgui)" -o "$DIR/paper.jar" "$URL"
echo "$SHA  $DIR/paper.jar" | sha256sum -c --quiet || { echo "::error::Paper download checksum mismatch"; exit 1; }

mkdir -p "$DIR/plugins"
cp "$JAR" "$DIR/plugins/"
printf 'eula=true\n' > "$DIR/eula.txt"
# Flat world, tiny view distance and no port clash with anything else on the runner.
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nview-distance=4\nsimulation-distance=4\nserver-port=25599\nspawn-protection=0\n' \
    > "$DIR/server.properties"

mkfifo "$DIR/stdin"
(cd "$DIR" && exec java -Xmx1G -jar paper.jar --nogui <"$DIR/stdin" >"$LOG" 2>&1) &
SERVER_PID=$!
exec 3>"$DIR/stdin"

echo "==> Booting (timeout ${TIMEOUT}s)"
deadline=$((SECONDS + TIMEOUT))
until grep -q 'Done (' "$LOG"; do
    if ! kill -0 "$SERVER_PID" 2>/dev/null; then
        echo "::error::Paper $MC exited before it finished starting"; tail -n 80 "$LOG"; exit 1
    fi
    if [ $SECONDS -ge $deadline ]; then
        echo "::error::Paper $MC did not finish starting in ${TIMEOUT}s"; tail -n 80 "$LOG"; exit 1
    fi
    sleep 2
done

fail=0
if ! grep -q '\[WebGUI\] WebGUI .* for Paper, protocol' "$LOG"; then
    echo "::error::the WebGUI plugin did not enable on Paper $MC"; fail=1
fi
if grep -Eq 'Error occurred while enabling WebGUI|Could not load .*webgui-paper|land\.webgui\.[A-Za-z.]+Exception|at land\.webgui\.' "$LOG"; then
    echo "::error::WebGUI threw on Paper $MC"; fail=1
fi
if [ ! -s "$DIR/plugins/WebGUI/server.json" ]; then
    echo "::error::plugins/WebGUI/server.json was not written"; fail=1
fi

before=$(grep -c 'for Paper, protocol' "$LOG")
echo "webgui status" >&3
sleep 3
if [ "$(grep -c 'for Paper, protocol' "$LOG")" -le "$before" ]; then
    echo "::error::/webgui status did not answer"; fail=1
fi

echo "stop" >&3
for _ in $(seq 60); do
    kill -0 "$SERVER_PID" 2>/dev/null || break
    sleep 1
done
if kill -0 "$SERVER_PID" 2>/dev/null; then
    echo "::error::Paper $MC did not stop within 60s"; fail=1
fi

grep -E '\[WebGUI\]|WebGUI ' "$LOG" | head -n 20
if [ $fail -ne 0 ]; then
    tail -n 80 "$LOG"
    exit 1
fi
echo "==> Paper $MC: WebGUI enabled, answered and stopped cleanly"
