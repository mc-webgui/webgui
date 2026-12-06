package land.webgui.paper;

import java.time.Instant;
import java.util.UUID;
import land.webgui.protocol.MainMenuUrls;
import land.webgui.protocol.HudPlacement;
import land.webgui.protocol.Payloads;
import land.webgui.protocol.Protocol;
import land.webgui.protocol.SignedToken;
import land.webgui.protocol.UrlBuilder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Everything the plugin sends to a client, as the mod sends it: page URLs carry the player's
 * signed token, and nothing goes to a client that has not registered the channel, because Paper
 * would drop it without a word.
 */
final class Pages {

    /** The page event a toast travels as, so it needs no channel of its own. */
    static final String TOAST_EVENT = "webgui:toast";

    private final Plugin plugin;
    private final PaperConfig config;
    private final Placeholders placeholders;
    /** The main-menu page each player was given, to renew its token. */
    private final MainMenuUrls mainMenus = new MainMenuUrls();

    Pages(Plugin plugin, PaperConfig config, Placeholders placeholders) {
        this.plugin = plugin;
        this.config = config;
        this.placeholders = placeholders;
    }

    /**
     * Opens {@code url} for {@code player}.
     *
     * @return false when the client cannot receive it: no WebGUI, or one that does not speak it
     * @throws IllegalArgumentException when the URL, with its token, is longer than a client accepts
     */
    boolean open(Player player, int mode, String url) {
        if (!loggedIn(player)) {
            plugin.getLogger().fine("Not opening " + url + " for " + player.getName() + ": not logged in yet");
            return false;
        }
        byte[] open = new Payloads.OpenWeb(Protocol.VERSION, mode, withToken(player, url)).encode();
        // A page opened any other way has no entity behind it; clear what a bound one left.
        send(player, Protocol.Channel.ENTITY_CONTEXT, new Payloads.EntityContext("null").encode());
        return send(player, Protocol.Channel.OPEN_WEB, open);
    }

    /**
     * Opens a full-screen page with no token, for a player who may not have one yet: the login
     * page, shown before AuthMe has logged them in.
     */
    boolean openUnsigned(Player player, String url) {
        return openUnsigned(player, Protocol.MODE_GUI, url);
    }

    /** The same in either mode: also an empty HUD, {@code about:blank}, which has nothing to sign. */
    boolean openUnsigned(Player player, int mode, String url) {
        String u = url == null ? "" : url.trim();
        send(player, Protocol.Channel.ENTITY_CONTEXT, new Payloads.EntityContext("null").encode());
        return send(player, Protocol.Channel.OPEN_WEB, new Payloads.OpenWeb(Protocol.VERSION, mode, u).encode());
    }

    /** Whether the player may have pages and tokens: always, unless AuthMe has not logged them in. */
    private boolean loggedIn(Player player) {
        return !(plugin instanceof WebGUIPaper webgui) || webgui.loggedIn(player);
    }

    /** Opens a page for an entity the player clicked, and tells it which, as {@code webgui.entity}. */
    boolean open(Player player, int mode, String url, String entityJson) {
        if (!loggedIn(player)) {
            return false;
        }
        byte[] open = new Payloads.OpenWeb(Protocol.VERSION, mode, withToken(player, url)).encode();
        if (!send(player, Protocol.Channel.OPEN_WEB, open)) {
            return false;
        }
        send(player, Protocol.Channel.ENTITY_CONTEXT, new Payloads.EntityContext(entityJson).encode());
        return true;
    }

    /** Whether the player's client can show named HUD layers: WebGUI 2.11.0 or newer. */
    static boolean supportsHudLayers(Player player) {
        return listens(player, Protocol.Channel.HUD_LAYER);
    }

    /**
     * Opens {@code url} in a HUD layer, where {@code placement} puts it. The main layer over the
     * whole screen at z 0 goes out as a HUD always has, so every WebGUI client shows it; anything
     * else needs a client with HUD layers, and an older one gets the main layer over the whole
     * screen, or nothing for a named one.
     *
     * @return false when the client cannot show it
     * @throws IllegalArgumentException when the URL, with its token, is longer than a client accepts
     */
    boolean openHud(Player player, String layer, String url, HudPlacement placement) {
        boolean main = Protocol.MAIN_HUD_LAYER.equals(layer);
        boolean layers = supportsHudLayers(player);
        if (main && (!layers || (placement.full() && placement.z() == 0))) {
            return open(player, Protocol.MODE_HUD, url);
        }
        if (!layers || !loggedIn(player)) {
            return false;
        }
        byte[] payload = new Payloads.HudLayer(layer, withToken(player, url), placement.z(), placement.region()).encode();
        send(player, Protocol.Channel.ENTITY_CONTEXT, new Payloads.EntityContext("null").encode());
        return send(player, Protocol.Channel.HUD_LAYER, payload);
    }

    /**
     * Closes a HUD layer. A client without HUD layers can only have its main layer emptied, which
     * it is, with a blank page.
     *
     * @return false when the client cannot have that layer
     */
    boolean closeHud(Player player, String layer) {
        if (supportsHudLayers(player)) {
            return send(player, Protocol.Channel.HUD_LAYER, new Payloads.HudLayer(layer, "", 0, "").encode());
        }
        return Protocol.MAIN_HUD_LAYER.equals(layer) && openUnsigned(player, Protocol.MODE_HUD, "about:blank");
    }

    boolean emit(Player player, String eventName, String json) {
        return send(player, Protocol.Channel.EMIT_TO_PAGE, new Payloads.EmitToPage(eventName, json).encode());
    }

    /**
     * The page the main-menu key opens, with the player's token like any other page. The client
     * opens it whenever the key is pressed, long after this, so {@link #renewMainMenus()} sends it
     * again, freshly signed, before the token runs out.
     */
    boolean mainMenu(Player player, String url) {
        if (!loggedIn(player)) {
            // Until they are in, the key brings the login page back, unsigned.
            String login = plugin instanceof WebGUIPaper webgui ? webgui.config().loginPageUrl() : "";
            return send(player, Protocol.Channel.MAIN_MENU, new Payloads.MainMenu(login).encode());
        }
        String u = url == null ? "" : url.trim();
        mainMenus.sent(player.getUniqueId(), u, Instant.now().getEpochSecond());
        String signed = u.isEmpty() ? "" : withToken(player, u);
        return send(player, Protocol.Channel.MAIN_MENU, new Payloads.MainMenu(signed).encode());
    }

    /** Sends each online player whose main-menu token is half spent the same page, signed again. */
    void renewMainMenus() {
        if (!config.enableTokens()) {
            return;
        }
        mainMenus.due(Instant.now().getEpochSecond(), config.tokenTtlSeconds()).forEach((id, url) -> {
            Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline()) {
                mainMenus.forget(id);
                return;
            }
            try {
                mainMenu(player, url);
            } catch (IllegalArgumentException tooLong) {
                // Said once, not every second: the page is not renewed again until it is set anew.
                mainMenus.forget(id);
                plugin.getLogger().warning("Main menu for " + player.getName() + " not renewed: " + tooLong.getMessage());
            }
        });
    }

    /** Forgets the main menu of a player who left. */
    void forgetMainMenu(UUID player) {
        mainMenus.forget(player);
    }

    boolean trustedOrigins(Player player, Iterable<String> origins) {
        return send(player, Protocol.Channel.TRUSTED_ORIGINS,
                new Payloads.TrustedOrigins(String.join("\n", origins)).encode());
    }

    /**
     * The death page, with what killed the player as JSON. Sent on join with empty info as well, so
     * the client knows before anyone dies whether to hold back the vanilla screen; deciding at
     * death time would race the vanilla death packet.
     */
    boolean deathScreen(Player player, String url, String infoJson) {
        String u = url == null || url.isBlank() ? "" : withToken(player, url);
        return send(player, Protocol.Channel.DEATH_SCREEN,
                new Payloads.DeathScreen(u, infoJson == null ? "" : infoJson).encode());
    }

    /**
     * A toast in the corner of the player's screen, drawn like an advancement. A client older than
     * 2.1.0 hands the event to an open page instead of showing it.
     */
    boolean toast(Player player, String title, String description, String icon) {
        com.google.gson.JsonObject spec = new com.google.gson.JsonObject();
        spec.addProperty("title", title);
        if (description != null && !description.isBlank()) {
            spec.addProperty("description", description);
        }
        if (icon != null && !icon.isBlank()) {
            spec.addProperty("icon", icon);
        }
        return emit(player, TOAST_EVENT, spec.toString());
    }

    boolean hello(Player player, String version) {
        return send(player, Protocol.Channel.HELLO, new Payloads.Hello(Protocol.VERSION, version).encode());
    }

    String withToken(Player player, String url) {
        String u = url == null ? "" : placeholders.expandUrl(player, url.trim());
        if (u.isEmpty() || !config.enableTokens() || !loggedIn(player)) {
            return u;
        }
        String token = SignedToken.create(config.tokenSecret(), player.getUniqueId(),
                Instant.now().getEpochSecond(), config.tokenTtlSeconds());
        return token.isEmpty() ? u : UrlBuilder.appendQueryParam(u, config.queryParamName(), token);
    }

    boolean send(Player player, Protocol.Channel channel, byte[] payload) {
        if (!listens(player, channel)) {
            return false;
        }
        player.sendPluginMessage(plugin, channel.id(), payload);
        return true;
    }

    static boolean listens(Player player, Protocol.Channel channel) {
        return player.getListeningPluginChannels().contains(channel.id());
    }
}
