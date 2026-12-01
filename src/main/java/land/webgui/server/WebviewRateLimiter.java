package land.webgui.server;

import java.util.UUID;

import land.webgui.WebGUIMod;
import land.webgui.protocol.RateLimiter;

/**
 * The mod's rate limiter: one {@link RateLimiter}, shared with the Paper plugin, with its limits
 * from the server config and its warnings in the mod's log.
 */
public final class WebviewRateLimiter {

    /** The buckets, under the names the mod has always used. */
    public static final class Bucket {
        public static final RateLimiter.Bucket PAGE_EVENTS = RateLimiter.Bucket.PAGE_EVENTS;
        public static final RateLimiter.Bucket ASSET_BYTES = RateLimiter.Bucket.ASSET_BYTES;

        private Bucket() {}
    }

    private static volatile RateLimiter limiter = create();

    private WebviewRateLimiter() {}

    private static RateLimiter create() {
        return new RateLimiter((playerName, bucket, limit) -> WebGUIMod.LOGGER.warn(
                "webgui: dropping {} from {} — over {}/s. Raise or disable {} in config/webgui/server.json if this is legitimate.",
                bucket.what(), playerName, limit, bucket.setting()));
    }

    /** Convenience for the page-event channel, whose limit lives in the config. */
    public static boolean allowPageEvent(UUID playerId, String playerName) {
        return allow(playerId, playerName, Bucket.PAGE_EVENTS, 1, WebviewServerConfig.pageEventsPerSecond());
    }

    /** See {@link RateLimiter#allow}. */
    public static boolean allow(UUID playerId, String playerName, RateLimiter.Bucket bucket, long cost, long limitPerSecond) {
        return limiter.allow(playerId, playerName, bucket, cost, limitPerSecond);
    }

    /** Called when a player leaves, so their windows do not outlive the session. */
    public static void forget(UUID playerId) {
        limiter.forget(playerId);
    }

    /** Test seam: drops every window so one test cannot inherit another's budget. */
    static void resetForTests() {
        limiter = create();
    }
}
