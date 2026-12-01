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

    private final Plugin plugin;
    private final PaperConfig config;

    Pages(Plugin plugin, PaperConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    /** A {@code webgui://} page, which the server would have to host. */
    static boolean isHosted(String url) {
        return url != null && url.trim().regionMatches(true, 0, "webgui://", 0, 9);
    }

    /**
     * Opens {@code url} for {@code player}.
     *
     * @return false when the client cannot receive it: no WebGUI, or one that does not speak it
     * @throws IllegalArgumentException when the URL, with its token, is longer than a client accepts
     */
    boolean open(Player player, int mode, String url) {
        return send(player, Protocol.Channel.OPEN_WEB,
                new Payloads.OpenWeb(Protocol.VERSION, mode, withToken(player, url)).encode());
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

    boolean hello(Player player, String version) {
        return send(player, Protocol.Channel.HELLO, new Payloads.Hello(Protocol.VERSION, version).encode());
    }

    String withToken(Player player, String url) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty() || !config.enableTokens()) {
            return u;
        }
        String token = SignedToken.create(config.tokenSecret(), player.getUniqueId(),
                Instant.now().getEpochSecond(), config.tokenTtlSeconds());
        return token.isEmpty() ? u : UrlBuilder.appendQueryParam(u, config.queryParamName(), token);
    }

    private boolean send(Player player, Protocol.Channel channel, byte[] payload) {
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
