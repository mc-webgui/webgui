# WebGUI for Paper

The server side of WebGUI as a Paper plugin. Players use the same WebGUI client mod as on a Fabric or NeoForge server; the plugin speaks the same protocol, from the same sources (`../protocol`), and is released with the mod under the same version.

User documentation: <https://webgui.space/guide/paper.html> and, for the plugins it works with, <https://webgui.space/guide/integrations.html>. Tracking issue: #48.

## Layout

| | |
|---|---|
| `WebGUIPaper` | The plugin: channels, page events, reload. |
| `PaperConfig` | `plugins/WebGUI/server.json`, with the mod's field names. |
| `Clients` | The handshake, what a client gets on join (the auto HUD and `joinPage`), and players without WebGUI. |
| `Pages` | Everything sent to a client, with the player's signed token on page URLs. |
| `Commands` | `/webgui gui`, `hud`, `emit`, `toast`, `bind`, `unbind`, `reload`, `status`; `bind blocktype`, `item`, `npc` and `region` in `RuleCommands`. |
| `Bindings` | GUIs bound to entities (in each entity's persistent data) and blocks (in their chunk's), and opened by items. |
| `BoundItems`, `Nbt` | Items whose custom data holds `webgui:url`, and the origins they may open. |
| `RuleBindings`, `RuleCommands` | Pages for every block of a type or tag and for items matched by rule, with the matching shared with the mod (`../protocol`). |
| `NpcBindings` | Pages bound to Citizens NPCs by id, heard only when Citizens is there. |
| `RegionBindings` | Pages opened on entering or leaving WorldGuard regions, through a WorldGuard session handler. |
| `PaperAssets`, `StarterPages` | Pages the server hosts, from `plugins/WebGUI/web/`, as `webgui://` URLs. |
| `Placeholders` | PlaceholderAPI in page URLs and for `resolvePlaceholders`. |
| `DeathScreens` | The death details sent to the page that replaces the death screen. |
| `PageRequests` | Requests pages make on WebGUI's own channels, answered with the request's `id`. |
| `EconomyRequests` | `webgui:economy`: Vault balance and `products`. |
| `PermissionRequests` | `webgui:permissions`: permission checks, and LuckPerms groups, meta and changes. |
| `ProxyRequests` | `webgui:proxy`: Velocity and BungeeCord through the `BungeeCord` plugin channel. |
| `AuthRequests` | `webgui:auth`: AuthMe login and register, and what waits for the login. |
| `QuestRequests` | `webgui:quests`: Quests (PikaMug) and BetonQuest 3. |
| `skript/` | Skript syntax, registered only when Skript is there. |
| `WebGUI`, `PageEventReceivedEvent` | The API for other plugins. |
| `UpdateChecker` | Asks Modrinth for a newer build for this Paper version. |

## Build

From the repository root:

```bash
./gradlew :paper:build
```

The jar is `paper/build/libs/webgui-paper-<version>.jar`. It is compiled against the Paper 1.20.1 API for Java 17, so one jar runs on every Paper from 1.20.1 to 26.x. The protocol tests in `../protocol/src/test` run as part of this build.

## Testing against a real server

`.github/scripts/paper-smoke-test.sh <minecraft-version> <jar>` downloads that Paper, boots it with the plugin and checks it enables, answers `/webgui status` and stops cleanly. CI runs it on every Paper release from 1.20.1 on.

For a manual test, put the jar in a Paper server's `plugins/` and join with a client running the WebGUI mod. `/webgui status` shows which players have WebGUI and which channels their client registered.

