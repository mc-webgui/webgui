package land.webgui.protocol;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The main-menu page each player was last given, so its token can be renewed before it runs out.
 *
 * <p>The client keeps the main-menu URL until it is told another one, and opens it whenever the
 * player presses the key: minutes or hours after the server sent it. A token signed on join would
 * long have expired by then, so the server sends the same page again, freshly signed, while the
 * player is online. Sending it again only replaces the URL the client holds; a main menu that is
 * open stays as it is.
 *
 * <p>The URL is kept as it was set, before placeholders and the token: each renewal expands and
 * signs it anew.
 */
public final class MainMenuUrls {

    /** Never renew more often than this, however short the token lifetime. */
    static final long MIN_INTERVAL_SECONDS = 30;

    private record Sent(String url, long atEpochSeconds) {}

    private final Map<UUID, Sent> sent = new ConcurrentHashMap<>();

    /**
     * Notes that {@code player} was sent {@code url} at {@code nowEpochSeconds}. An empty URL
     * clears the main menu, and with it anything to renew.
     */
    public void sent(UUID player, String url, long nowEpochSeconds) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty()) {
            sent.remove(player);
        } else {
            sent.put(player, new Sent(u, nowEpochSeconds));
        }
    }

    /** Forgets a player who left. */
    public void forget(UUID player) {
        sent.remove(player);
    }

    /**
     * The players whose main-menu token is due for renewal, each with the URL to send again: half
     * the token's lifetime after it was last sent, so it never expires in between.
     */
    public Map<UUID, String> due(long nowEpochSeconds, int tokenTtlSeconds) {
        long interval = interval(tokenTtlSeconds);
        Map<UUID, String> due = new LinkedHashMap<>();
        for (Map.Entry<UUID, Sent> e : sent.entrySet()) {
            if (nowEpochSeconds - e.getValue().atEpochSeconds() >= interval) {
                due.put(e.getKey(), e.getValue().url());
            }
        }
        return due;
    }

    /** Seconds between renewals for a token lifetime: half of it, and not under half a minute. */
    static long interval(int tokenTtlSeconds) {
        return Math.max(MIN_INTERVAL_SECONDS, tokenTtlSeconds / 2L);
    }
}
