package land.webgui.protocol;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Caps how much of the server one player's pages may consume per second.
 *
 * <p>Everything a client can push at a WebGUI server comes from web content: a loop in someone's
 * JavaScript, or a hostile page a player was talked into opening, can fire as fast as the socket
 * allows, and the work lands on the server thread. Without a ceiling that is a tick-rate denial
 * of service any player can trigger from a browser.
 *
 * <p>Two things are metered, in separate buckets, because they fail differently: page events
 * cost server-thread time and are counted one by one, while asset requests cost bandwidth and are
 * counted in bytes.
 *
 * <p>A fixed window rather than a token bucket: it needs one long per player per bucket, and the
 * failure it guards against is a flood, not a precisely shaped burst.
 */
public final class RateLimiter {

    /** What is being metered. */
    public enum Bucket {
        /** {@code postToGame} messages, counted one each. */
        PAGE_EVENTS("page events", "pageEventsPerSecond"),
        /** Hosted page bytes, counted by file size. */
        ASSET_BYTES("asset bytes", "assetBytesPerSecond");

        private final String what;
        private final String setting;

        Bucket(String what, String setting) {
            this.what = what;
            this.setting = setting;
        }

        /** What is counted, for a log line. */
        public String what() {
            return what;
        }

        /** The config field that sets the limit. */
        public String setting() {
            return setting;
        }
    }

    /** Told once per window when a player goes over a limit, so the log is not flooded too. */
    @FunctionalInterface
    public interface Warning {
        void overLimit(String playerName, Bucket bucket, long limitPerSecond);
    }

    /** Stops a churn of joining players from growing the map without bound. */
    private static final int MAX_TRACKED = 1000;
    /** 26 bits of count: enough for a bandwidth budget in bytes, not just a message tally. */
    private static final int COUNT_BITS = 26;
    private static final long COUNT_MASK = (1L << COUNT_BITS) - 1;

    /**
     * nanoTime is only meaningful as a difference — its absolute value may be negative — and a
     * negative second would not survive being packed into the high bits, leaving every call
     * looking like a fresh window and the limit never firing.
     */
    private final long startNanos = System.nanoTime();
    private final Map<UUID, Window[]> windows = new ConcurrentHashMap<>();
    private final Warning warning;

    public RateLimiter(Warning warning) {
        this.warning = warning;
    }

    private static final class Window {
        /** High bits: the second this window covers. Low bits: what has been spent in it. */
        final AtomicLong state = new AtomicLong();
        volatile boolean warned;
    }

    /**
     * Whether this much may be spent. Charges the cost either way, so something that keeps
     * hammering stays blocked for the rest of its second rather than slipping through whenever
     * the budget briefly allows.
     *
     * @param cost           what this call consumes: one message, or a file's bytes
     * @param limitPerSecond the ceiling; zero or less disables the bucket
     */
    public boolean allow(UUID playerId, String playerName, Bucket bucket, long cost, long limitPerSecond) {
        if (limitPerSecond <= 0 || playerId == null) {
            return true;
        }
        if (windows.size() > MAX_TRACKED) {
            windows.clear();
        }
        Window[] buckets = windows.computeIfAbsent(playerId, id -> new Window[Bucket.values().length]);
        Window w = buckets[bucket.ordinal()];
        if (w == null) {
            // Racing here at worst creates a second window and loses a few counts of a single
            // second, which is not worth a lock on every asset request.
            w = new Window();
            buckets[bucket.ordinal()] = w;
        }
        long nowSecond = (System.nanoTime() - startNanos) / 1_000_000_000L;
        long charge = Math.max(1L, cost);
        Window window = w;
        long updated = window.state.updateAndGet(prev -> {
            long second = prev >>> COUNT_BITS;
            long spent = prev & COUNT_MASK;
            if (second != nowSecond) {
                return (nowSecond << COUNT_BITS) | Math.min(charge, COUNT_MASK);
            }
            // Saturate rather than wrap into the second field.
            return (second << COUNT_BITS) | Math.min(spent + charge, COUNT_MASK);
        });
        if ((updated & COUNT_MASK) <= limitPerSecond) {
            window.warned = false;
            return true;
        }
        if (!window.warned) {
            window.warned = true;
            warning.overLimit(playerName, bucket, limitPerSecond);
        }
        return false;
    }

    /** Called when a player leaves, so their windows do not outlive the session. */
    public void forget(UUID playerId) {
        if (playerId != null) {
            windows.remove(playerId);
        }
    }
}
