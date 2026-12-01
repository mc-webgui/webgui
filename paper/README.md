# WebGUI for Paper (prototype)

A Paper plugin that speaks the WebGUI protocol, so players with the unchanged WebGUI client mod can be shown pages by a Paper server. Tracking issue: #48.

This is a prototype. Its job is to answer one question before anything else is built: **does each loader's client announce its WebGUI channels to a Paper server?** Paper delivers a plugin message only on a channel the client registered and silently drops everything else, so a client that does not register looks exactly like a client without the mod.

## What it does

| | |
|---|---|
| Handshake | Sends `webgui:hello` once the client registers it, so a protocol mismatch is reported to the player as with the mod. |
| `/webgui gui <player> <url>` | Opens a full-screen page. |
| `/webgui hud <player> <url>` | Opens a HUD overlay. |
| `/webgui emit <player> <event> <json>` | Sends an event to the open page. |
| Page events | Logged, and echoed back to the page as `paper:echo` with `{ channel, data }`. |
| `/webgui trust <player> <origin>...` | Tells the client which origins may run commands and use chat, as `trustedCommandOrigins` does on the mod. |
| `/webgui status [player]` | Which `webgui:*` channels each client registered, and whether it was greeted. |

Not yet: signed tokens, entity binding, the death screen, server-hosted pages, config, rate limiting.

## Build

From the repository root:

```bash
./gradlew -p paper build
```

The jar is `paper/build/libs/webgui-paper-<version>.jar`. It is a separate Gradle build for now, so it cannot affect the mod's Stonecutter build. It is compiled against Paper 1.20.1 and Java 17, so the same jar should load on every newer server.

## Testing it

1. Run a Paper server (1.21.11 matches a mod target on both loaders) with the jar in `plugins/`.
2. Join with a **Fabric** client running WebGUI. The server log prints `<name> listens on: …`, and `Sent hello to <name>` if the handshake channel was registered.
3. Run `/webgui gui <name> https://example.com`. The page should open.
4. Run `/webgui emit <name> test {"a":1}`. A page listening with `onWebGUIEvent('test', …)` should receive it.
5. From a page, call `postToGame({ channel: 'ping', x: 1 })`. The server log shows it, and the page receives `paper:echo`.
6. Repeat 2–5 with a **NeoForge** client. This is the step the prototype exists for.

Record the result for each loader and version in #48. If NeoForge reports `no webgui channels`, the client needs a change before the plugin can serve NeoForge players.
