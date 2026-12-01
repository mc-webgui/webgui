package land.webgui.paper;

import java.time.Instant;
import land.webgui.protocol.Payloads;
import land.webgui.protocol.Protocol;
import land.webgui.protocol.SignedToken;
import land.webgui.protocol.UrlBuilder;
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
        byte[] open = new Payloads.OpenWeb(Protocol.VERSION, mode, withToken(player, url)).encode();
        // A page opened any other way has no entity behind it; clear what a bound one left.
        send(player, Protocol.Channel.ENTITY_CONTEXT, new Payloads.EntityContext("null").encode());
        return send(player, Protocol.Channel.OPEN_WEB, open);
    }

    /** Opens a page for an entity the player clicked, and tells it which, as {@code webgui.entity}. */
    boolean open(Player player, int mode, String url, String entityJson) {
        byte[] open = new Payloads.OpenWeb(Protocol.VERSION, mode, withToken(player, url)).encode();
        if (!send(player, Protocol.Channel.OPEN_WEB, open)) {
            return false;
        }
        send(player, Protocol.Channel.ENTITY_CONTEXT, new Payloads.EntityContext(entityJson).encode());
        return true;
    }

    boolean emit(Player player, String eventName, String json) {
        return send(player, Protocol.Channel.EMIT_TO_PAGE, new Payloads.EmitToPage(eventName, json).encode());
    }

    /** The page the main-menu key opens. Carries no token: it is opened later, when the token may have expired. */
    boolean mainMenu(Player player, String url) {
        return send(player, Protocol.Channel.MAIN_MENU, new Payloads.MainMenu(url == null ? "" : url.trim()).encode());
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
        if (u.isEmpty() || !config.enableTokens()) {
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
