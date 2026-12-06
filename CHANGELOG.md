# Changelog

## 2.11.0 - 2026-12-07

Several HUD pages at once.

### Added
- **HUD layers.** A server can show several HUD pages at once, each a named layer with a browser of its own: a quest tracker, a minimap and a party list from different sources, without merging them into one app. `/webgui hud <targets> <url> [layer] [x y width height [z]]` opens one, and `/webgui hud <targets> close [layer]` closes it; without a layer it is the main HUD, as before. The region is in page pixels or percent of the screen, with a negative `x` or `y` counted from the right or bottom edge (`-8 8 200 120` is a box near the top right corner), so a small widget costs a small texture; layers with a higher `z` are drawn over lower ones. In code: `WebviewApi.openHud(player, url, layer, region, z)`, `closeHud` and `supportsHudLayers` on the mod, the same on `WebGUI` on Paper. ([#55](https://github.com/mc-webgui/webgui/issues/55))
- A page finds its layer in `window.webgui.hudLayer`: `"main"`, the layer's name, or `null` outside a HUD.
- Every HUD layer gets the player's state and the server's events, may hide vanilla HUD elements, and may register hotkeys; a key one layer holds is refused to the others. Named layers stay open under a full-screen page.
- While the HUD has the mouse, a click goes to the topmost layer under the cursor.
- A client setting, **HUD pages** (4 by default, up to 8), caps how many HUD pages a server may open at once, the main one included.

### Changed
- `closeGui()` from a HUD page closes only its own layer. Before, a HUD page closed whatever full-screen page was open over it instead.
- On a client with HUD layers, leaving a WorldGuard region whose HUD replaced no auto HUD now closes the HUD rather than leaving an empty one open.
- A layer, region and z after the URL in `/webgui hud` are read as such, so the URL is the first word, or the text in quotes.

### Compatibility
- Named layers need WebGUI 2.11.0 on the client; the server checks, and the command reports who was skipped. The main layer works with every 2.x client.

## 2.10.0 - 2026-12-07

Pages that work with the server's plugins, and more ways to open them: on join, from any block of a type, from other plugins' items, from Citizens NPCs and WorldGuard regions.

### Added
- **Pages that work with the server's plugins.** A page asks on one of WebGUI's own channels and the plugin answers with the same `id`, so a page needs no backend of its own for any of the below. Nothing to install on the client: any 2.x client sends what these need. Each integration starts by itself when its plugin is there and stays away when it is not. The [client library](https://github.com/mc-webgui/client) 1.13.0 wraps all of them, with hooks that keep a value up to date. Documentation: [Plugin integrations](https://webgui.space/guide/integrations).
- **Vault.** `webgui:economy` gives the player's balance, the products the server sells and buying them. Products live in the new `products` setting, each with a `price`, an optional `permission` and the console `commands` that deliver it (`{player_name}`, `{player_uuid}` and PlaceholderAPI filled in). The page only names a product: the server checks the permission and the balance, takes the money and runs the commands, and refuses a product whose command no plugin provides before taking anything. Every page the player has open hears the new balance.
- **LuckPerms, on Paper and on the mod.** `webgui:permissions` answers whether the player has up to 64 permissions at a time, and the primary group, groups with their display names and weights, prefix, suffix and the meta keys listed in the new `pageMetaKeys` setting. Pages hear `{ op: "changed" }` when the player's permissions or groups change. On Paper the permission check works with any permissions plugin; on Fabric and NeoForge everything needs the LuckPerms mod.
- **Velocity and BungeeCord.** `webgui:proxy` lists the servers behind the proxy with their player counts and sends the player to one, through the proxy's own `BungeeCord` channel, so nothing goes on the proxy. Only servers in the new `proxyServers` setting can be reached from a page; it is empty by default.
- **AuthMe.** A player who still has to log in gets a page for it: `loginPageUrl`, `webgui://login.html` by default, which WebGUI writes the first time it finds AuthMe. The password goes to AuthMe as the player's own `/login` or `/register`, so AuthMe's attempt limits, captcha and bans still apply. Until the login, pages get no token, the main-menu key opens the login page and the server ignores what pages send apart from the login; the HUD opens after it, and the login page comes back after a logout. AuthMe 6's own dialogs should be turned off.
- **Skript.** With Skript 2.10 or newer: `open webgui [page|hud] %string% to %players%`, `send webgui event %string% [with data %string%] to %players%`, `show webgui toast ...`, the condition `%players% have webgui`, the event `on webgui event [%string%]` and, inside it, `webgui event data` and `webgui event value %string%`.
- **Quests and BetonQuest.** `webgui:quests` lists the player's quests with their objectives and progress, from Quests by PikaMug or BetonQuest 3 (with the journal), and pages hear `{ op: "changed" }` when one starts, advances, finishes or is dropped.
- **A page on join.** The new `joinPage` setting (`url`, `firstJoinOnly`, `delayTicks`) opens a full-screen page once a player has joined: rules, news, a welcome. It comes `delayTicks` after the auto HUD (40 by default), carries the player's token, and `{first_join}` in its URL tells a first visit from the others. With AuthMe it waits for the login. Mod and Paper.
- **Pages for every block of a type or tag.** `/webgui bind blocktype <block|#tag> <url> [cancel_interaction]` and `/webgui unbind blocktype <block|#tag>`: every lectern, or every block in `#minecraft:signs`, opens the page, with the same `webgui.block` and placeholders as a block bound by position. A block bound by position wins, then the block's own type, then its tag, then the item in the hand. Kept in `block_type_bindings.json`, where a binding can also be limited to one `dimension`. In code: `WebviewApi.bindBlockType` on the mod, `WebGUI.bindBlockType` on Paper.
- **Pages for other plugins' items.** Rules in `item_bindings.json` match an item without `webgui:url` by an id another plugin keeps in its custom data (`tag`, with an optional `equals`) or by its look (`material`, `name`, `nameContains`, `lore`, `customModelData`, `itemModel`); every field a rule gives must match, and the first matching rule wins. `/webgui bind item hand <url> [cancel_interaction]` writes a rule from the held item: the id of ExecutableItems, Oraxen, Nexo, Slimefun, zMenu, ItemsAdder, MMOItems or ItemJoin when it has one, otherwise its material and name. `/webgui bind item list` numbers the rules and `/webgui unbind item hand|<number>` removes one. `{item_tag}` is the id the rule matched. The item's own use is stopped unless the rule says otherwise. These rules are the server's own, so `itemUrlOrigins` does not apply to them. Mod and Paper.
- **Citizens NPCs** (Paper). `/webgui bind npc <id|selected> <url> [cancel_interaction]` and `/webgui unbind npc <id|selected>` bind a page to an NPC by its Citizens id, which survives restarts and the NPC respawning. The page gets the entity's details plus `npcId` and `npcName`; `{npc_id}` and `{npc_name}` go in the URL. Kept in `npc_bindings.json`; `WebGUI.bindNpc` in code.
- **WorldGuard regions** (Paper). `/webgui bind region <region> <url> [enter|leave] [gui|hud]` and `/webgui unbind region <region>` open a page when a player walks, teleports or respawns into or out of a region. A HUD opened on entering goes when the player leaves: the auto HUD comes back, or an empty one when there is none. `{region}` goes in the URL and `webgui.entity` has `kind: "region"`; a page does not open again for the same region within 3 seconds. Kept in `region_bindings.json`.

### Changed
- An item's `webgui:url` is also found under `PublicBukkitValues`, where a Paper plugin's PersistentDataContainer keeps it, so a plugin can make such items with `meta.getPersistentDataContainer().set(new NamespacedKey("webgui", "url"), ...)`. Mod and Paper.

## 2.9.0 - 2026-12-06

The mod and the Paper plugin.

### Added
- **Pages bound to blocks.** `/webgui bind block <pos> <url> [cancel_interaction]` makes a right click on a block open a page: a lectern that is a rules board, a sign that is a shop terminal, a button that opens a quest log, without an NPC. `/webgui unbind block <pos>` removes it. The binding belongs to the position in the dimension the command runs in, survives restarts (`config/webgui/block_bindings.json` on the mod, with the entity bindings on Paper) and `/webgui reload`, and, with `cancel_interaction`, stops the block's own interaction. The page finds the block in `window.webgui.block` (`{ id, pos: { x, y, z }, dimension }`), with a `webgui:block` event when it arrives, and the URL can carry `{block_pos}` (`12,64,-3`), `{block_id}` and `{block_dimension}`. Other mods call `WebviewApi.bindBlock`, `unbindBlock` and `getBlockBinding`. ([#49](https://github.com/mc-webgui/webgui/issues/49))
- **Items that open pages.** Any item whose custom data has `"webgui:url"` opens that page on right click, in the air or on a block: `/give @p compass[custom_data={"webgui:url":"webgui://quests.html"}]`, or the same from a datapack, a loot table or a plugin, with nothing to register (on 1.20.1, an NBT tag of the same name: `/give @p compass{"webgui:url":"webgui://quests.html"}`). The item's own use is cancelled. The page finds the item in `window.webgui.item` (`{ id, name, count }`), with a `webgui:item` event, and the URL can carry `{item_id}`. A bound block wins over a bound item in the hand. ([#49](https://github.com/mc-webgui/webgui/issues/49))
  - Every page gets the player's signed token, and anyone in creative can make such an item and hand it to someone else. So an item opens the server's own `webgui://` pages, and other sites only when their origin is listed in the new `itemUrlOrigins` setting; it is empty by default. Anything else is refused with a line in the server log, and the item works as usual.
- **Hotkeys for the HUD page.** `webgui.registerHotkey({ id: 'journal', key: 'J' })` gives the HUD page a key of its own: it hears `webgui:hotkey` with `{ id }` when the key goes down and `webgui:hotkeyup` when it comes up, while the player plays and the page does not have the keyboard. Enough for "press J for the journal" or "hold G for the quest tracker" without interactive mode. `unregisterHotkey(id)` takes a key back. ([#52](https://github.com/mc-webgui/webgui/issues/52))
  - Keys are letters, digits, F1–F25, Tab, Space, Enter, Backspace, Insert, Delete, Home, End, PageUp, PageDown and the arrows, also in `KeyboardEvent.code` spelling (`KeyJ`, `Digit7`, `Numpad7`). The promise resolves to `false` for a key the game or another mod already has bound, for a page that is not the HUD, and when the player has switched page hotkeys off. Tab is the player list in a vanilla game, so most pages will get `false` for it.
  - Keys fire only while no screen is open, chat and inventory included, like the game's own. They go when the HUD page closes or goes to another address, and when the player leaves the server.
  - Players switch them off under **Mods → WebGUI → Config → Page hotkeys**.
- **Minecraft 26.4, on Fabric, as a beta.** Built against `26.4-rc-1` with Fabric API `0.169.1+26.4`, and listed on Modrinth under that release candidate until 26.4 is out; then it leaves beta. 26.4 replaced the game's texture classes, so the browser hands the game its picture through 26.4's own texture handles. NeoForge follows once it has a 26.4 build. ([#63](https://github.com/mc-webgui/webgui/issues/63))

## 2.8.0 - 2026-12-05

The mod and the Paper plugin.

### Added
- **Screens that let clicks through.** A screen can now be made decorative, for an ad, a banner or a sign in the sky: `/webgui screen interactive <id> false` makes the crosshair pass through it as if it were not there. Its page gets no mouse movement and no clicks, and the player's attack, block breaking and item use act on the world behind it as usual. A decorative screen in front of an interactive one does not hide it either. `/webgui screen interactive <id> true` makes it clickable again. It is drawn exactly as before. Other mods and plugins pass `interactive` to the `Screens.Screen` record, or call `withInteractive(false)` on one, before `putScreen`.
  - Screens are interactive unless told otherwise, so existing screens, saved `webgui-screens.json` and `screens.json` files, and plugins built against 2.7 behave exactly as before. The field travels as `"interactive"` in the screen JSON; a client or a file without it reads it as `true`, and a 2.7 client ignores it and keeps every screen clickable.

## 2.7.1 - 2026-12-03

The mod and the Paper plugin.

### Fixed
- **The main menu page now carries the player's signed token.** Every other page WebGUI opens has one, but the page the main-menu key opens (`mainMenuUrl`, or one set with `sendMainMenuUrl`) went out without it, so its backend could not tell who was looking. It now gets the token like any other page, and since the client opens it whenever the key is pressed, long after the server sent it, the server sends it again, freshly signed, halfway through `tokenTtlSeconds` while the player is online. An open main menu stays as it is when that happens.

## 2.7.0 - 2026-12-03

The mod and the Paper plugin.

### Added
- **Screens in the world.** A page can now hang in the world: on a wall, over a spawn, flat on a table. `/webgui screen here <id> <width> <height> <url>` puts one on the block face you look at, `/webgui screen add <id> <x> <y> <z> <facing> <width> <height> <url>` at a position; `remove`, `list`, `url`, `resolution`, `transparent` and `emit` manage them. Screens are saved with the world (`webgui-screens.json` in the world folder on the mod, `plugins/WebGUI/screens.json` on Paper) and every player with WebGUI sees them. Other mods and plugins use `putScreen`, `removeScreen`, `getScreen`, `screens` and `emitToScreen` on `WebviewApi` and `WebGUI`. ([#56](https://github.com/mc-webgui/webgui/issues/56))
  - Players click a screen with the crosshair, from up to 16 blocks, with either mouse button; the click goes to the page and the game neither swings nor uses an item. Hover works too.
  - A page knows it is on a screen from `window.webgui.screen` (`{ id, width, height }`). Its events reach the server with a `"screen"` field the client sets, so a page cannot speak for another screen. It may play sounds only while the player is within 16 blocks, and it cannot close GUIs, hide the HUD, show toasts, chat or run commands.
  - What it costs is bounded on the client: only screens within 48 blocks get a page, nearest first, at most 4 at once, each a browser of its own; further away a screen is a dark panel. A page paints at 60 frames a second up close, 30 from 8 blocks, 15 from 24 and once a second while out of view, and its picture is uploaded only while the player can see it.
  - A page is drawn with about as many pixels as it covers on the player's screen: further away it is drawn smaller, at the same layout, so a distant screen costs what it shows. All the pages in view together paint no more than the player's **Screen quality** allows (Low, Medium, High or Full; Medium by default), and past that the furthest paint slower, but never below 5 frames a second. On Medium, sixteen pages that animate every frame at 320 pixels per block cost the game about a quarter of a millisecond a frame; on Full the same wall costs about 6 ms (both on a Ryzen 5 5500).
  - Players set how many screens may run at once and their quality, or turn them off, under **Mods → WebGUI → Config**.
  - A screen lights itself like a display and shows a grey back from behind. A page with a transparent background has no casing: it shows from behind too, the right way round, and nothing at all while there is no page to show. Screens are drawn furthest first, so one behind a transparent page shows through it.
  - A page is loaded only when the player comes near, which can be long after they joined, so the client asks the server for a fresh signed address first and the token is never stale.

## 2.6.0 - 2026-12-02

The mod only; the Paper plugin stays at 2.5.0, unchanged.

### Added
- **Game sounds, for pages.** `window.webgui.playSound('minecraft:ui.button.click', { volume, pitch })` plays one of the game's sounds the way the game plays its own menu sounds: not positional, and under the player's Master volume, which an `<audio>` element ignores. No sound files to ship, and any sound the game knows works, including those a server resource pack adds. Volume is 0–1 and pitch 0.5–2, both 1 by default; the game's own buttons click at volume 0.25. An unknown id is ignored, and a page may play twenty a second; the rest are dropped. It never reaches the server. ([#46](https://github.com/mc-webgui/webgui/issues/46))
- **What the player carries, for pages.** `window.webgui.client` now has `selectedSlot`, `hotbar` (nine slots), `inventory` (the 27 main slots), `offhand`, `armor` (`head`, `chest`, `legs`, `feet`), `armorValue`, `effects` (`{ id, amplifier, duration, ambient }`, duration in ticks and -1 for an effect without an end), `air`, `maxAir` and `xpProgress`. An item is `{ id, count, name, damage?, maxDamage?, enchanted }` and an empty slot is `null`. A page can replace the hotbar, the armor bar and the effect icons, or grey out "Sell" for an item the player does not have, without the server sending the same data again. ([#45](https://github.com/mc-webgui/webgui/issues/45))
- **The world and the vanilla HUD, for pages.** `window.webgui.client.world` has the time of day (`time`, 0–23999), `day`, `weather` (`clear`, `rain` or `thunder`), the `biome` and the block and sky `light` at the player's feet. Alongside it: `bossBars` (`{ id, name, json, progress, color, overlay }`), the `sidebar` as the game draws it (the team-colour sidebar first, at most 15 lines, highest score on top, scores formatted as the objective says, `json` for the colours), and the `title` and `actionBar` on screen right now, `null` once they fade. Enough for a clock, a weather indicator, a styled boss bar or a sidebar of your own. ([#53](https://github.com/mc-webgui/webgui/issues/53))
  - The client state is still sent only when something in it changed; with all of this it is about 2 KB.
- **Hiding the vanilla HUD, for pages.** `window.webgui.hideVanilla(['hotbar', 'health'])` hides the vanilla elements a page draws itself: `hotbar`, `health` (hearts, armor, food and air), `effects`, `crosshair`, `bossbar`, `sidebar`, `title` and `actionbar`; `hideVanilla([])` shows them again. They stay hidden only while the page that asked is on screen, and come back on their own when it closes, navigates or reloads, so a player is never left without a hotbar because of a page that is gone. On 1.20.1 the title and the action bar cannot be hidden. ([#84](https://github.com/mc-webgui/webgui/issues/84))

## 2.5.0 - 2026-12-01

The Paper plugin only; the mod stays at 2.3.1, unchanged. With this the plugin does everything the mod's server side does.

### Added
- **GUIs bound to entities, on Paper.** `/webgui bind entity <entities> <url> [cancel_interaction]` and `/webgui unbind entity <entities>`, with the mod's syntax: right-clicking a bound villager, armor stand or any other entity opens its page, with `{entity_id}`, `{entity_type}`, `{player_name}`, `{player_uuid}` and `{player_language}` in the URL filled in and the entity's details in `webgui.entity`. Other plugins use `WebGUI.bindEntity`, `unbindEntity` and `getEntityBinding`. A binding is kept on the entity itself, so it survives restarts and goes away with the entity. ([#72](https://github.com/mc-webgui/webgui/issues/72))

## 2.4.0 - 2026-12-01

The Paper plugin only; the mod stays at 2.3.1, unchanged. The plugin catches up with the mod on everything but GUIs bound to entities.

### Added
- **Pages the server hosts, on Paper.** Put files in `plugins/WebGUI/web/` and open them as `webgui://page.html`, sent down the player's own connection: no web host, no port to open. The first start creates a starter `index.html` and `hud.html`, and `autoHudUrl` and `mainMenuUrl` point at them, as on the mod. Edit a file and run `/webgui reload`, and the pages players have open refresh. ([#74](https://github.com/mc-webgui/webgui/issues/74))
- **Placeholders on Paper, through [PlaceholderAPI](https://modrinth.com/plugin/placeholderapi).** `%expansion_params%` in a page URL, `%player_name%` for instance, is filled in for the player the page opens for and URL-encoded; only placeholders of installed expansions are touched, so `%20` and the like stay as they are. A page asks for values with `webgui.resolvePlaceholders([...])`, answered for the ids in `pagePlaceholders`. ([#75](https://github.com/mc-webgui/webgui/issues/75))
- **Toasts on Paper.** `/webgui toast <targets> "<title>" [description]`, and `WebGUI.showToast(player, title, description, icon)` for other plugins. ([#76](https://github.com/mc-webgui/webgui/issues/76))
- **The web death screen on Paper.** `deathScreenUrl` replaces the vanilla death screen with a page, which gets the same death details as on the mod: the cause, the death message, the killer and whether the player can respawn. ([#73](https://github.com/mc-webgui/webgui/issues/73))

### Changed
- The store behind hosted pages moved into the module the mod and the plugin share, so both scan, limit and hash pages the same way.

## 2.3.1 - 2026-12-01

The mod only; the Paper plugin stays at 2.3.0, unchanged.

### Fixed
- **The HUD came back after respawning from a web death screen.** With `deathScreenUrl` set, pressing a page's respawn button closed the HUD overlay as well as the death page, and it stayed gone until the player rejoined. Now only the death page closes and the HUD returns, as when any other page closes.

## 2.3.0 - 2026-12-01

### Added
- **WebGUI for Paper.** A Paper plugin, `webgui-paper-2.3.0.jar`, published next to the mod on Modrinth for the `paper` and `purpur` loaders. A Paper server can now show pages to players running the WebGUI client mod, which stays the same mod they already have. Runs on every Paper release from 1.20.1 to 26.3; CI boots it on each. ([#48](https://github.com/mc-webgui/webgui/issues/48))
  - The same `server.json` as the mod, in `plugins/WebGUI/`: signed tokens, the auto HUD on join, the main-menu page, `trustedCommandOrigins`, `requireClientMod`, `pageEventsPerSecond`, `updateNotifyInChat`. A file copied from a mod server works, and a backend that checks tokens needs no change.
  - `/webgui gui`, `/webgui hud`, `/webgui emit`, `/webgui reload` and `/webgui status`, with vanilla target selectors and a permission per subcommand.
  - For other plugins: `WebGUI.openGui`, `openHud`, `emitToPage` and `sendMainMenuUrl`, and `PageEventReceivedEvent` for what pages send.
  - Not yet: GUIs bound to entities, the death screen, pages the server hosts (`webgui://`), placeholders and toasts. Pages must be on the web for now.

### Changed
- The protocol, the signed token and the rate limiter now live in one module both the mod and the plugin are built from, and the mod's tests check, on every Minecraft version, that its packets match the module byte for byte. Nothing changes on the wire. ([#65](https://github.com/mc-webgui/webgui/issues/65))

## 2.2.0 - 2026-12-01

### Added
- **Minecraft 26.1 – 26.1.2 on Fabric.** One build covers the whole 26.1 line, as Fabric API does; NeoForge stays on 26.1.2, the only 26.1 version it has stable builds for. ([#61](https://github.com/mc-webgui/webgui/issues/61))
- **The 1.21.1 builds are listed under 1.21 as well,** which they have always run on. A player who filters Modrinth by 1.21 now finds them, and a 1.21 server's update check sees new versions. ([#60](https://github.com/mc-webgui/webgui/issues/60))

### Changed
- **Minecraft 26.3 is out of beta.** Both builds ship as regular releases, built against NeoForge's first stable line for 26.3 and the current Fabric API. Launchers and modpack tools that hide betas now offer them. ([#59](https://github.com/mc-webgui/webgui/issues/59))
- Updated NeoForge (26.3.0.118, 26.2.0.95, 26.1.2.130, 21.11.48, 21.1.268), Fabric API (0.167.0 for 26.3, 0.116.18 for 1.21.1) and Fabric Loader 0.20.1 for development. The mod still runs on Fabric Loader 0.18 and later. ([#62](https://github.com/mc-webgui/webgui/issues/62))
- **The install steps no longer ask NeoForge players for Rinku.** The browser engine has shipped inside WebGUI since 2.0.0; the README and the Modrinth page had not caught up.

## 2.1.0 - 2026-12-01

### Added
- **The game's font, for pages.** `window.webgui.gameFont` is a stylesheet that declares `font-family: "Minecraft"`: link it and set the family, and a page's text looks like the game's, Cyrillic and accented Latin included. The font is built from the game's own bitmap sheets, from the player's resource packs, into a TrueType file where every pixel is a square, so at sizes that are multiples of 8px it is as crisp as in the game. No font file to ship, and no licence to worry about. Characters the game draws with its fallback unifont are left to the browser's fallback font. ([#44](https://github.com/mc-webgui/webgui/issues/44))
- **Placeholders from [Text Placeholder API](https://placeholders.pb4.eu/)**, when it is installed (Fabric). Every `%namespace:name%` in a page URL — from `/webgui gui`, `/webgui hud`, a bound entity or the config — is filled in for the player the page opens for, URL-encoded: `?rank=%luckperms:prefix%` arrives as the player's rank. A page can also ask: `await webgui.resolvePlaceholders(['player:playtime'])`, answered only for the ids listed in the new `pagePlaceholders` setting in `config/webgui/server.json`, so a page reads what the operator chose to share; any other id comes back `null`. Without the mod a URL is left as it is. ([#50](https://github.com/mc-webgui/webgui/issues/50))
- **Chat, for pages from a trusted origin.** Each message the player receives arrives as a `webgui:chat` event: `{ text, json, type, sender? }`, where `json` is the game's own text format so a page can keep the colours, `type` is `chat` or `system`, and `sender` (`{ uuid, name }`) is there for a player's message. `window.webgui.sendChat(message)` says something in chat as the player, signed like a typed message; anything starting with `/` is refused, as commands keep going through `runCommand`. Both are limited to the origins in [`trustedCommandOrigins`](https://webgui.space/guide/server-config.html#trusted-command-origins): a player's chat, private messages included, is not for just any page. At most five messages every ten seconds. The action bar is not chat and is left out. ([#51](https://github.com/mc-webgui/webgui/issues/51))
- **The game's own resources, for pages.** `window.webgui.gameAssets` is an address a page can append `namespace/path` to — `gameAssets + 'minecraft/textures/item/diamond.png'` — and get the file as the player's resource packs have it. A shop or an inventory page can show the real item icons without shipping copies of them, and they change with the player's resource pack. Read-only, behind a token minted once per game, and only what a resource id can name. ([#44](https://github.com/mc-webgui/webgui/issues/44))
- **Toasts.** `window.webgui.showToast({ title, description, icon, duration })` shows a toast in the corner of the screen, drawn like an advancement: the same frame, an item for an icon (`minecraft:diamond`), a title and a line below it. It belongs to the game rather than the page, so it stays up after the page closes — a shop can close on a purchase and still confirm it. A page may show five every ten seconds; the rest are dropped. ([#54](https://github.com/mc-webgui/webgui/issues/54))
  - The server can show one without any page open: `WebviewApi.showToast(player, title, description, icon)` or `/webgui toast <targets> <title> [description]`. It travels as the page event `webgui:toast`, so no new channel is involved; a client older than 2.1.0 hands it to an open page instead of showing it.
- **`client.language`** — the language the game is set to, such as `en_us` or `ru_ru`, so a page can pick its own translation to match. `navigator.language` is the operating system's, which is not always what the player plays in. Also available as `{player_language}` in the URL of a GUI bound to an entity; empty on 1.20.1 servers, which do not keep it. ([#47](https://github.com/mc-webgui/webgui/issues/47))

### Fixed
- **The 1.21.11 builds no longer claim to run on 1.21.5 – 1.21.10.** They declared that range, so the loader accepted them there and the game crashed on start: 1.21.11 renamed a class the mod uses throughout. On an older 1.21 the loader now says the mod needs 1.21.11 instead. Builds before 2.1.0 still declare the old range; use them only on the version they were built for.

## 2.0.2 - 2026-12-01

### Fixed
- **`window.webgui.on()` called every handler twice.** The mod both dispatched the event and called the handlers `on()` had registered for it, and `on()` registers them as listeners for that same event. A page using `on()` — the way the docs show for plain JavaScript — saw every server event twice, so a "buy" handler bought twice. Pages using `@webgui/client` were not affected: it listens for the event only.
- **A page's own scripts could run before `window.webgui` existed.** The bridge was injected as the page started loading, but that is a message to the renderer, and a small page served from the same machine had already run its inline scripts by the time it arrived: they found no bridge, and the listeners they meant to register never were. The bridge is now installed through Chromium's developer-tools protocol to run at the start of every document, before anything the page runs itself.

## 2.0.1 - 2026-11-30

### Fixed
- **Text in a page was blurry whenever a side of the window did not divide by the GUI Scale.** The page was rendered at the window's size but drawn across the GUI's, which the game rounds up to whole GUI-Scale steps, so the picture was stretched by a pixel or two and every pixel of it resampled. A maximised window usually happened to divide evenly and looked fine; a smaller one did not, and a pixel font became hard to read. The browser is now sized to the GUI, so the page reaches the screen pixel for pixel at any window size. ([#42](https://github.com/mc-webgui/webgui/issues/42))
- **Coloured fringes around text.** Chromium smoothed text for an LCD panel's subpixels, which in a texture drawn over the game shows up as red and blue edges on every letter. Text is now smoothed in grey. A page could not turn this off itself: `-webkit-font-smoothing` only works on macOS.

## 2.0.0 - 2026-10-13

A major version for one reason: WebGUI no longer depends on another mod. Nothing in the page
API changed and the network protocol is the same, so existing pages keep working and a 2.0.0
client still talks to a 1.8.x server.

### Added
- **Minecraft 26.2 on Fabric, and 26.3 on both loaders.** 26.3 is published as a beta: the game itself is still in snapshots, and it replaced GLFW with SDL and moved the GPU API out of `blaze3d`, so the parts of this mod that touch the window and the screen are new there.

### Changed
- **The update check is built in and always runs.** The server asks Modrinth on start whether a newer WebGUI exists for its Minecraft version and loader, and falls back to GitHub releases if Modrinth cannot be reached. It used to do nothing at all unless an operator found `updateCheckUrl` and filled in an endpoint of their own, which almost nobody did.
  - Operators are also told in chat when they join, so an update is not something only the start-up log knows. Set `updateNotifyInChat` to `false` to keep the console notice and drop the chat one. Ordinary players are never told.
  - **`updateCheckUrl` is gone.** The address is fixed in the mod now. A config that still has the key is not an error; it is ignored.
- **A page URL must now name a scheme the mod will open:** `webgui://`, `https://`, `http://`, `wss://` or `ws://`. Anything else is refused with a line in the log instead of being handed to the browser — a URL arrives from a server, and `file://` would read the player's disk while `javascript:` would run inside whatever page is open.
  - `webgui:name.html` and `webgui:/name.html` used to mean the same as `webgui://name.html` and no longer do. One spelling is easier to check than three. Settings that use the old form need the two slashes.
- **A server now starts with a HUD page as well as a full-screen one.** `config/webgui/web/hud.html` is created beside `index.html` on first start: a small corner card naming the keys — <kbd>F6</kbd> for the main menu, <kbd>`</kbd> to interact with the overlay, <kbd>F12</kbd> for developer tools — and linking to webgui.space. It paints no background of its own, which is what an overlay drawn over the world has to do.
  - It is shown on join out of the box: `autoHudUrl` points at it and `autoHudOnJoin` is now on unless the config says otherwise. A server that set either of them keeps what it set.
- **The mod's settings screen now explains itself.** Every option has a tooltip saying what it does and what it costs, in the spirit of the game's own video settings, and two more settings are there instead of only in the config file:
  - **Ask where to save downloads.** Off, a file goes into `webgui-downloads/` and the name is said in chat; on, the system save dialog opens for each one. The engine could always do this and the mod never offered it.
  - **Let pages play sound on their own.** Off by default, as it already was: video and audio wait for a click, the way a browser treats a tab you did not open.
  - **Page frame rate** was in the config file and nowhere else; it is now a setting like the rest.
  - The screen used to tell everyone to add `--remote-debugging-port=9222` to their launcher. That was true of the old browser library, whose command line was fixed before any mod ran; this one takes the port from the mod, so the advice was for a problem that no longer exists. The inspector's address is shown when it is actually listening, and only while the developer tools are on.
- **Scrolling a page starts at 25 notches instead of 7,** and the setting now goes to 40. Seven was picked to fix a wheel that barely moved, and it still read as slow on a long page. A client that already has the setting saved keeps its own value; it is in the mod's settings screen either way.
- **The main-menu key no longer opens `example.com`.** That placeholder was what a player saw after installing the mod and pressing the key on the title screen, where no server has sent any settings yet. It now opens webgui.space, which at least says what the key is for.
- **`mainMenuUrl` now points at the server's own page out of the box.** A fresh server writes `webgui://index.html` into its config, which is the starter page it also creates, so the key that opens the main menu shows something of the server's from the first launch instead of `example.com`. A config that already has the setting is left alone.
- **WebGUI no longer needs another mod to run.** The embedded browser is part of WebGUI now instead of being provided by a separate library mod, so installing WebGUI is one file and nothing else. Chromium itself is still downloaded once per machine on first start, outside the game directory, and shared by every instance.

### Fixed
- **The custom death screen on Fabric 26.2 and later.** It hooked a method the game no longer has, which the mixin configuration treats as fatal — the game would not start at all on those versions.
- **The game can be closed again.** Quitting left two threads running — the page server and Chromium — so the process never exited: silently on 1.21.1 and earlier, and from 1.21.11 as a crash report written by the game's own shutdown watchdog.
- **Typing into a page on 26.3.** SDL only delivers typed characters while text input has been started, and the game starts it for its own text fields. Keys arrived and shortcuts such as Ctrl+A and Ctrl+V worked, but letters did not reach the page.
- **Cursor shapes on 26.3.** The cursor is now decided once per frame by the game, so setting it directly was overwritten before it could be seen.
- **Enter in a page.** It never produced a character event, on any version, so a `textarea` took every key but this one and a form could not be submitted with it.
- A NeoForge warning on every launch of 26.3 about deprecated mod metadata.

## 1.8.1 - 2026-09-12

### Fixed
- **Right clicking an entity with a page bound to it crashed the game on NeoForge.** The interaction event arrives on both the client and the server, and the client's copy was being handed to code that only a server can run: the first click on a bound entity took the whole client down. Fabric was never affected.
- **A page opened from an entity was told nothing about the entity.** `window.webgui.entity` was `null`, so one page bound to several NPCs had no way to tell which of them had been clicked. The entity was sent a moment before the screen that needed it, and opening that screen threw it away.
- **The HUD disappeared when one page replaced another.** Dying with a shop open — the death screen replaces the shop — or simply sending a second `/webgui gui` destroyed the HUD, and it stayed gone until the server sent it again.
- The pages a server hosts kept being served for a moment after the player left that server, on a token that leaving was supposed to revoke.

## 1.8.0 - 2026-09-10

### Added
- **Custom death screen.** Set `deathScreenUrl` in `config/webgui/server.json` and the vanilla death screen is replaced by your page. Leave it empty and nothing changes — the feature is opt-in because replacing that screen takes away the player's only way to respawn.
  - The page receives a `webgui:death` event describing what happened: `killer` (`{type: "player" | "mob" | "environment", name, uuid}`, plus `entityType` such as `minecraft:zombie` for mobs), the damage `cause`, the vanilla `deathMessage`, and `hardcore` / `canRespawn` flags.
  - `window.webgui.respawn()` respawns the player, standing in for the vanilla Respawn button.
  - Escape does not close the page, exactly as the vanilla screen refuses to close. If the page fails to load, Escape starts working again and respawns instead, so a broken page can never trap a player.
  - The vanilla screen is left alone while the browser is still starting, so dying during the first seconds of a session shows the normal screen rather than nothing.
- **Version mismatches now say so.** The server introduces itself on join, and a client whose WebGUI speaks a different protocol gets a message naming both versions instead of watching pages quietly fail to open.
- **`requireClientMod`** in `config/webgui/server.json` (default `false`). When enabled, players without a compatible WebGUI are refused with a message that names this mod and the version the server runs.
- **`pageEventsPerSecond`** in `config/webgui/server.json` (default `20`, `0` disables). Caps how many `postToGame` messages one player's pages may send per second.
- **One JavaScript library: [`@webgui/client`](https://www.npmjs.com/package/@webgui/client).** Plain JS, React, Vue and Svelte in a single package with subpath imports (`@webgui/client/react` and so on). `@webgui/react`, `@webgui/vue` and `@webgui/svelte` were three parallel implementations of the same logic that had to be updated together for every new event; they still install and work, now as re-exports.
- The mod leaves the last death payload on `window.webgui.death`, the way it already did for `client` and `entity`, so a page whose bundle starts listening after the event has fired can still read it.
- **The server can host its own pages.** Drop files in `config/webgui/web/` and point any URL setting at them with `webgui:/index.html` — no web host, no domain, no port to open. They travel down the connection the player is already on, so it works behind NAT like everything else a server sends.
  - Addressed by SHA-256: a client that already has a file never asks for it again, and a changed file is simply a different name, so a page can never be stale.
  - The folder is created on first start with a working page in it, and `/webgui reload` picks up edits without a restart — everyone online is told about the new files, and a bundled page a player already has open is refreshed in place, so you can edit a file and watch the result.
  - Limits, so a mistake here cannot take a server down: 8 MiB per file, 64 MiB in total, 2000 files, and `assetBytesPerSecond` (default 4 MiB/s per player).
  - **External hosting is unchanged.** `http://` and `https://` URLs behave exactly as before, and the two mix freely.
  - One thing to know: a bundled page is served from `http://127.0.0.1:25580`, not from your domain, so your API needs to allow that origin in CORS.
- `window.webgui.assetsBase` — where the server's own files are served from, so a page can build a URL to one without knowing the port.
- `serveBundledPages`, `bundledPagesDir` and `assetBytesPerSecond` in `config/webgui/server.json`.
- **`client.fov`** — the vertical field of view in degrees. A page already knew where the player was and which way they faced, and could read its own viewport, but not this; without it there was no way to turn a point in the world into a point on the screen. It is the setting, not the momentary value — the game stretches it while sprinting or under a speed effect.
- **`client.lookingAt`** — what the crosshair is on: `{type: "block", block, pos, face, distance}`, `{type: "entity", uuid, entityType, name, pos, distance}`, or `{type: "none"}`. This is the game's own answer, the one it uses for the block outline and the name above a mob, rather than a second ray cast with its own idea of reach. `type` is always there, so a page switches on it instead of testing for a field that comes and goes.
- **The mod has settings of its own, in the game's mod list.** NeoForge shows a **Config** button on WebGUI's entry; on Fabric it is Mod Menu's config button. Choices are saved as you make them, to `config/webgui/client.json`.
- **Page developer tools**, the first setting on that screen. With it on, what Chromium knows about the page goes into the game log: `console.*` calls with the file and line that made them, uncaught exceptions with where they were thrown, failed requests with their URL and status, and browser warnings — blocked mixed content, CORS refusals — that were previously invisible. A page in the game has no inspector, and until now a blank page left nothing to go on. Off by default and capped at 20 messages a second. It is not the DevTools window: that needs a remote debugging port the browser library does not open. See [Debugging a page](https://webgui.space/guide/debugging.html).
- **A file can be downloaded from a page.** Files land in `webgui-downloads/` under the game directory and the player is told the name. Previously CEF asked the host where to put a download, heard nothing, and threw it away — so an invoice or a CSV export was simply unclickable.

### Changed
- **A NeoForge server no longer refuses clients that lack WebGUI.** Its channels were registered as required, so anyone without the mod — or with an older build of it — was disconnected with *"Incompatible client! Please use NeoForge &lt;version&gt;"*, which blames the wrong mod. They now join and are told, in chat, what the server runs and what they are missing. Set `requireClientMod: true` to keep turning them away, with a message that actually explains why.

### Fixed
- **Fixed the death screen arriving late on NeoForge.** The page URL was pushed on join on Fabric but not on NeoForge, where the client only learned about it from the death packet itself.
- Fixed a page event flood from one player being able to saturate the server thread.
- **`/webgui reload` now applies every setting it claims to.** `trustedCommandOrigins` and `mainMenuUrl` are copies each connected client holds, and the reload never re-sent them: removing an origin from the trusted list, or changing the main menu page, quietly did nothing for anyone already online until they reconnected. Joining and reloading now push the same set through one path, so they cannot drift apart again.
- **Fixed `window.webgui` being undefined while a page was still loading.** The bridge was injected only after the document finished, so a plain inline script calling it threw `Cannot read properties of undefined`; only pages that waited for `DOMContentLoaded` or later ever worked.

### Known limitations
- **A second game client on the same machine gets no browser.** The browser library keeps one Chromium cache for the whole machine and locks it, so the second client to start finds it taken. Reported upstream; nothing WebGUI can do from its side.
- **`window.open` does nothing.** Pop-up windows are not supported; open pages through the mod instead.
- **On Fabric, the settings screen needs [Mod Menu](https://modrinth.com/mod/modmenu)**, since Fabric has no mod list of its own. Without it, `config/webgui/client.json` can be edited by hand.

## 1.7.0 - 2026-09-08

### Changed
- **The browser library is now [Rinku](https://modrinth.com/mod/rinku), not MCEF.** MCEF [Keksuccino's Fork] was renamed, and its mod id changed from `mcef` to `rinku`.
  - **On Fabric there is nothing to do** — Rinku ships inside the WebGUI jar, as MCEF did before it.
  - **On NeoForge, install [Rinku](https://modrinth.com/mod/rinku) alongside WebGUI** and remove MCEF. WebGUI now declares Rinku as a required dependency, so launchers install it for you; if you copy jars by hand you need to add it yourself.
- Chromium is now version 151. The browser is no longer capped at 60 FPS, and browser windows can be muted.
- **Minecraft 26.1 and 26.2 are out of beta.** Both ship as regular releases now instead of beta builds.
- Updated NeoForge (26.2.0.82, 26.1.2.107, 21.11.45, 21.1.250), Fabric Loader 0.19.5, Fabric API, and Yarn for 1.21.11.

### Fixed
- **Fixed a client crash on Minecraft 26.2** that hit after opening a web GUI a handful of times: `Texture view Sampler0 (MCEF Browser Texture 1x1) has been closed!`. If you worked around it by setting `browser-preload-enabled=false`, you can turn browser preloading back on.
- **Fixed the browser refusing to start against current Chromium.** WebGUI passed `--use-gl=desktop`, a switch Chromium removed years ago. It went unnoticed while the browser library still shipped an older Chromium, and would have broken on any Chromium update.
- **Fixed the game crashing on startup on NeoForge when the browser library was missing.** WebGUI declared no dependency on it at all, so launchers installed nothing and the game died during mod loading with `NoClassDefFoundError: org/cef/handler/CefDisplayHandler` instead of telling you what was missing. Fabric was never affected, because the library ships inside the jar there.
- Fixed the Minecraft 26 development server failing to boot, which made the mod impossible to test locally on those versions. Released servers were never affected.

## 1.6.2 - 2026-07-26

### Fixed
- The web page now renders crisply on HiDPI/Retina displays and no longer looks mis-scaled or changes size with Minecraft's GUI Scale setting.

## 1.6.1 - 2026-07-26

### Fixed
- Fixed a NeoForge 1.21.11 startup crash: `MouseMixin` still targeted the removed `MouseHandler.onPress`; it now injects into `onButton` on 1.21.5+.

## 1.6.0 - 2026-07-25

### Added
- **Commands from the page.** A page can now run a Minecraft command, executed **as the player** — exactly as if they typed it in chat, so there is no privilege escalation. Commands are only accepted from the main frame of an origin the server declared trusted via `trustedCommandOrigins` in `config/webgui/server.json`; requests from any other origin (e.g. after a redirect or from an iframe) are dropped. The trusted-origin list is sent to the client on join and cleared on disconnect, so it never carries across servers.
- `@webgui/react`: `runCommand(command)` and the `useRunCommand()` hook.

## 1.5.0 - 2026-07-24

### Added
- `window.webgui.client` now includes more player data: `health`, `maxHealth`, `food`, `xpLevel`, `gamemode`, and a `look` object with `yaw`/`pitch`.

### Fixed
- Server-opened HUDs and GUIs are now closed automatically when leaving a world (disconnect / exit to title), instead of lingering in the background on the main menu.
- Fixed NeoForge crash when loading a URL with a leading slash.
- Fixed NeoForge mixin error in `MouseMixin` (#7).
- Fixed crash on dedicated servers caused by loading client-only classes during payload registration (#9).
- Fixed MCEF failing to load on NeoForge 1.21.11 (NeoForge bumped to 21.11.44).

## 1.4.1
