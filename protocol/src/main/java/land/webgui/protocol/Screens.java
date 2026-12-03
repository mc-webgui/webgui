package land.webgui.protocol;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Screens placed in the world: pages drawn on a flat panel at a fixed spot, seen by every
 * player who walks past.
 *
 * <p>They travel as one reserved event on the emit channel rather than as a payload of their
 * own. A client that predates them hands the event to its open page as an ordinary event and
 * nothing else happens, so neither side has to refuse the other, and the Paper plugin needs no
 * new channel to speak it.
 *
 * <p>Every message is a JSON object with an {@code op}:
 * <ul>
 * <li>{@code put}: {@code {"op":"put","screen":{...}}} adds a screen or replaces the one with
 *     the same id;</li>
 * <li>{@code remove}: {@code {"op":"remove","id":"..."}};</li>
 * <li>{@code clear}: {@code {"op":"clear"}}, every screen goes, sent before a full sync;</li>
 * <li>{@code emit}: {@code {"op":"emit","id":"...","event":"...","data":...}}, an event for
 *     the page on one screen;</li>
 * <li>{@code url}: {@code {"op":"url","id":"...","url":"..."}}, a fresh address for one
 *     screen, in answer to {@link #URL_REQUEST}.</li>
 * </ul>
 *
 * <p>Each player is sent each address with their own token in it, as a page opened for them
 * would be. A token runs out, though, and a screen's page is loaded only when the player comes
 * near it, which may be hours later; so a client about to load a page it was sent a while ago
 * first asks for the address again, with {@link #URL_REQUEST} on the page event channel.
 *
 * <p>The client keeps the screens of every world and draws the ones in the world the player
 * is in, so a change of dimension needs no message at all.
 */
public final class Screens {

    private Screens() {
    }

    /** The emit event every screen message travels under. */
    public static final String EVENT = "webgui:screens";

    /** The page event a client asks for a fresh address on: {@code {"id":"..."}}. */
    public static final String URL_REQUEST = "webgui:screen_url";

    /** Short and plain: it goes into commands, file names and page events. */
    public static final Pattern ID = Pattern.compile("[a-z0-9_.-]{1,64}");

    /** Per server. Past this a client would spend more on screens than on the game. */
    public static final int MAX_SCREENS = 256;

    /** Either side, in blocks. A screen larger than this is a skybox, not a screen. */
    public static final double MIN_SIZE = 0.125;
    public static final double MAX_SIZE = 64;

    /**
     * Page pixels per block. The default puts a two-block screen at the width of a small
     * laptop page; the ceiling keeps one screen's texture within what a card holds easily.
     */
    public static final int MIN_RESOLUTION = 16;
    public static final int MAX_RESOLUTION = 512;
    public static final int DEFAULT_RESOLUTION = 128;
    /** Either side of the page, in pixels, whatever size and resolution ask for. */
    public static final int MAX_PAGE_PIXELS = 4096;

    /**
     * One screen.
     *
     * @param id          unique per server
     * @param world       the dimension it is in, as {@code minecraft:overworld}
     * @param x           the centre of the panel
     * @param yaw         which way its face points, in the game's degrees: 0 south, 90 west
     * @param pitch       tilt, in the game's degrees: 90 faces straight down, -90 up
     * @param width       in blocks
     * @param height      in blocks
     * @param url         as the server was given it; each player gets their own signed copy
     * @param resolution  page pixels per block
     * @param transparent whether the page's own background shows through
     * @param interactive whether the crosshair points at it and clicks it; a screen that is not
     *                    lets the crosshair through to the world, as if it were not there
     */
    public record Screen(String id, String world, double x, double y, double z, float yaw, float pitch,
                         double width, double height, String url, int resolution, boolean transparent,
                         boolean interactive) {

        public Screen {
            if (id == null || !ID.matcher(id).matches()) {
                throw new IllegalArgumentException("screen id must match " + ID.pattern());
            }
            if (world == null || world.isBlank()) {
                throw new IllegalArgumentException("screen world is missing");
            }
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("screen position is not a number");
            }
            if (!(width >= MIN_SIZE && width <= MAX_SIZE && height >= MIN_SIZE && height <= MAX_SIZE)) {
                throw new IllegalArgumentException("screen size must be " + MIN_SIZE + " to " + MAX_SIZE + " blocks");
            }
            if (url == null || url.isBlank() || url.length() > Protocol.MAX_URL_LENGTH) {
                throw new IllegalArgumentException("screen url is missing or too long");
            }
            yaw = Float.isFinite(yaw) ? wrapDegrees(yaw) : 0f;
            pitch = Float.isFinite(pitch) ? Math.max(-90f, Math.min(90f, pitch)) : 0f;
            resolution = Math.max(MIN_RESOLUTION, Math.min(MAX_RESOLUTION, resolution));
        }

        /** An interactive screen, as every screen was before {@code interactive} existed. */
        public Screen(String id, String world, double x, double y, double z, float yaw, float pitch,
                      double width, double height, String url, int resolution, boolean transparent) {
            this(id, world, x, y, z, yaw, pitch, width, height, url, resolution, transparent, true);
        }

        /** The same screen showing another address: what each player is sent. */
        public Screen withUrl(String newUrl) {
            return new Screen(id, world, x, y, z, yaw, pitch, width, height, newUrl, resolution, transparent,
                    interactive);
        }

        /**
         * The same screen, taking the crosshair or letting it through: {@code false} for a
         * banner or a sign that should not get in the way of the world behind it.
         */
        public Screen withInteractive(boolean value) {
            return new Screen(id, world, x, y, z, yaw, pitch, width, height, url, resolution, transparent, value);
        }

        /**
         * The JSON a client reads, and the JSON a server saves. A reader takes a missing
         * {@code interactive} as true: what a server or a file from before it meant.
         */
        public String toJson() {
            StringBuilder out = new StringBuilder(160 + url.length());
            out.append("{\"id\":").append(quote(id))
                    .append(",\"world\":").append(quote(world))
                    .append(",\"x\":").append(number(x))
                    .append(",\"y\":").append(number(y))
                    .append(",\"z\":").append(number(z))
                    .append(",\"yaw\":").append(number(yaw))
                    .append(",\"pitch\":").append(number(pitch))
                    .append(",\"width\":").append(number(width))
                    .append(",\"height\":").append(number(height))
                    .append(",\"url\":").append(quote(url))
                    .append(",\"resolution\":").append(resolution)
                    .append(",\"transparent\":").append(transparent)
                    .append(",\"interactive\":").append(interactive)
                    .append('}');
            return out.toString();
        }
    }

    /**
     * The direction a face points, as a yaw and pitch.
     *
     * @param name north, south, east, west, up or down
     * @return {yaw, pitch}, or null for a name that is none of those
     */
    public static float[] facing(String name) {
        if (name == null) {
            return null;
        }
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "south" -> new float[] {0f, 0f};
            case "west" -> new float[] {90f, 0f};
            case "north" -> new float[] {180f, 0f};
            case "east" -> new float[] {-90f, 0f};
            case "up" -> new float[] {0f, -90f};
            case "down" -> new float[] {0f, 90f};
            default -> null;
        };
    }

    /**
     * A screen, as one player is sent it.
     *
     * @param signedUrl the screen's address with this player's token in it
     */
    public static String put(Screen screen, String signedUrl) {
        // The token changes with every send, so the address alone cannot tell a client whether
        // the page itself changed; this can, and a page that has not is left running.
        String page = Integer.toHexString((screen.url() + '|' + screen.transparent()).hashCode());
        return "{\"op\":\"put\",\"page\":" + quote(page) + ",\"screen\":"
                + screen.withUrl(signedUrl).toJson() + "}";
    }

    public static String remove(String id) {
        return "{\"op\":\"remove\",\"id\":" + quote(id) + "}";
    }

    public static String clear() {
        return "{\"op\":\"clear\"}";
    }

    /**
     * An event for the page on one screen.
     *
     * @param json the event's data, already JSON; null or blank sends null
     */
    public static String emit(String id, String event, String json) {
        String data = json == null || json.isBlank() ? "null" : json;
        return "{\"op\":\"emit\",\"id\":" + quote(id) + ",\"event\":" + quote(event) + ",\"data\":" + data + "}";
    }

    public static String url(String id, String url) {
        return "{\"op\":\"url\",\"id\":" + quote(id) + ",\"url\":" + quote(url) + "}";
    }

    private static float wrapDegrees(float degrees) {
        float d = degrees % 360f;
        if (d >= 180f) {
            d -= 360f;
        }
        if (d < -180f) {
            d += 360f;
        }
        return d;
    }

    private static String number(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    /** A JSON string literal. */
    static String quote(String s) {
        StringBuilder out = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    // U+2028 and U+2029 too: legal JSON, but a line break to the JavaScript
                    // the client builds around it.
                    if (c < 0x20 || c == ' ' || c == ' ') {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
