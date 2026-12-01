#!/usr/bin/env bash
#
# What a release has to publish: the mod, the Paper plugin, or both. Compares the commit being
# released with the previous release tag and prints, for $GITHUB_OUTPUT:
#
#   mod=true|false     the mod's sources, its Minecraft targets or its build changed
#   paper=true|false   the plugin's sources or build changed
#
# The protocol module and the Gradle wrapper are part of both. gradle.properties is left out:
# every release changes it, for the version number alone.
#
# Usage: release-scope.sh [<previous-tag>]   (default: the newest v* tag before HEAD)
# Without a previous tag, both are published.

set -euo pipefail

prev="${1:-}"
if [ -z "$prev" ]; then
    prev="$(git describe --tags --abbrev=0 --match 'v*' HEAD^ 2>/dev/null || true)"
fi
if [ -z "$prev" ]; then
    echo "mod=true"
    echo "paper=true"
    echo "No previous release tag: publishing everything." >&2
    exit 0
fi

changed="$(git diff --name-only "$prev" HEAD)"
both='^(protocol/src/main/|gradle/|gradlew|gradlew\.bat$)'
mod='^(src/main/|versions/[^/]+/gradle\.properties$|build\.gradle$|settings\.gradle$|stonecutter\.gradle$)'
paper='^(paper/src/main/|paper/build\.gradle$)'

mod_changed=false
paper_changed=false
if grep -Eq "$both" <<<"$changed"; then
    mod_changed=true
    paper_changed=true
fi
grep -Eq "$mod" <<<"$changed" && mod_changed=true
grep -Eq "$paper" <<<"$changed" && paper_changed=true

echo "mod=$mod_changed"
echo "paper=$paper_changed"
{
    echo "Changes since $prev: mod=$mod_changed, paper=$paper_changed"
    grep -E "$both|$mod|$paper" <<<"$changed" | sed 's/^/  /' | head -n 40 || true
} >&2
