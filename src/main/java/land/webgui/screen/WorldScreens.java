package land.webgui.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import land.webgui.WebGUIAssetServer;
import land.webgui.WebGUIClientConfig;
import land.webgui.WebGUIMod;
import land.webgui.WebviewScriptInject;
import land.webgui.browser.WebBrowser;
import land.webgui.compat.Mc;
import land.webgui.protocol.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * The screens the server has put in the world, as this client sees them.
 *
 * <p>Every screen the server knows about is held here, in every dimension, but a browser is
 * an expensive thing — a renderer process, a texture, a page running its scripts — so only a
 * few of them get one. Which few is decided once a tick from where the player stands:
 *
 * <ul>
 * <li>only screens in the player's dimension, within {@link WebGUIClientConfig#screenDistance}
 *     blocks, and no more than {@link WebGUIClientConfig#screenMaxActive} of them, nearest
 *     first;</li>
 * <li>a screen that has a browser keeps it until the player is some way past that distance,
 *     so walking along the edge does not load the page over and over;</li>
 * <li>a page paints as often as it is worth: at the full rate close up, less further away, and
 *     once a second when the player cannot see it at all;</li>
 * <li>and with as many pixels as it covers on the player's screen: a page far away is drawn
 *     smaller, at the same layout, so it costs what it shows;</li>
 * <li>all of them together paint no more frames, and send no more pixels to the GPU, than the
 *     player's {@link WebGUIClientConfig#screenQuality} allows: past that, the furthest paint
 *     slower.</li>
 * </ul>
 *
 * <p>A screen with no browser is still drawn — as a dark panel, so the world looks the same
 * whether or not this client is spending anything on it. A transparent one has no panel to
 * show and is not drawn.
 *
 * <p>Clicking: the crosshair over a screen within {@link #REACH} blocks moves the page's mouse,
 * and either mouse button clicks it instead of swinging or using an item. A screen that is not
 * {@linkplain Screens.Screen#interactive() interactive} is left out of that: the crosshair goes
 * through it to the world, and its page hears nothing of the mouse.
 */
public final class WorldScreens {

    /** Kept past the activation distance by this much, so a browser is not thrown away at the edge. */
    private static final double HYSTERESIS = 8;
    /** How far away a screen can be pointed at and clicked. */
    public static final double REACH = 16;
    /**
     * An address older than this is asked for again before its page is loaded: it carries a
     * token, and the server decides how long that lasts.
     */
    private static final long FRESH_URL_MILLIS = 30_000;
    /** How long to wait for that answer before loading the old address anyway. */
    private static final long URL_ANSWER_MILLIS = 3_000;
    /** Further than this nothing is drawn at all, browser or not. */
    private static final double DRAW_DISTANCE = 160;

    /**
     * The scales a page is drawn at, each about half the pixels of the one before: few enough
     * that a screen does not change texture size with every step the player takes.
     */
    private static final double[] SCALES = {1, 0.71, 0.5, 0.35, 0.25};
    /** How long a screen has to want fewer pixels before it gets them; more it gets at once. */
    private static final long SCALE_DOWN_MILLIS = 1000;
    /** A page in view never paints slower than this, however tight the budget. */
    private static final int MIN_VISIBLE_RATE = 5;
    /**
     * Per {@link WebGUIClientConfig#screenQuality}: what all pages in view together may do in a
     * second, and how sharp a page is drawn, in texture pixels per pixel it covers on the
     * player's screen.
     *
     * <p>Two budgets, because a page costs in two ways. Every frame it paints costs Chromium
     * its scripts, layout and painting, a couple of milliseconds of a core for a busy page
     * whatever its size; and every pixel it sends costs the game's render thread, about 1.5 ms
     * a second for each million.
     */
    private static final int[] FRAME_BUDGETS = {60, 120, 300, Integer.MAX_VALUE};
    private static final long[] PIXEL_BUDGETS = {10_000_000L, 25_000_000L, 60_000_000L, Long.MAX_VALUE};
    private static final double[] SHARPNESS = {0.75, 1.0, 1.5, Double.POSITIVE_INFINITY};

    private static final com.google.gson.Gson GSON = new com.google.gson.Gson();
    private static final Map<String, Live> SCREENS = new LinkedHashMap<>();
    /** Which screen each open browser belongs to, for lookups off the client thread. */
    private static final Map<WebBrowser, String> OWNERS = new java.util.concurrent.ConcurrentHashMap<>();
    /** The screens drawn this frame, in the player's dimension, refreshed every tick. */
    private static List<Live> drawable = List.of();
    private static Live hovered;
    private static long lastClickAt;
    private static final long CLICK_REPEAT_MILLIS = 250;
    private static int hoverX = -1;
    private static int hoverY = -1;

    private WorldScreens() {
    }

    // --- what the server says ---------------------------------------------------------------

    /** A message from the server; see {@link Screens}. Called on the client thread. */
    public static void onMessage(String json) {
        JsonObject message;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                return;
            }
            message = parsed.getAsJsonObject();
        } catch (RuntimeException e) {
            WebGUIMod.LOGGER.debug("webgui screens: unreadable message: {}", e.toString());
            return;
        }
        String op = string(message, "op");
        if (op == null) {
            return;
        }
        switch (op) {
            case "put" -> {
                Screens.Screen spec = read(message.get("screen"));
                if (spec != null) {
                    String page = string(message, "page");
                    put(spec, page != null ? page : spec.url());
                }
            }
            case "remove" -> {
                Live gone = SCREENS.remove(string(message, "id"));
                if (gone != null) {
                    gone.close();
                }
            }
            case "clear" -> clear();
            case "url" -> {
                Live screen = SCREENS.get(string(message, "id"));
                String url = string(message, "url");
                if (screen != null && url != null && !url.isBlank()) {
                    screen.freshUrl(url);
                }
            }
            case "emit" -> {
                Live screen = SCREENS.get(string(message, "id"));
                String event = string(message, "event");
                if (screen != null && event != null && screen.browser != null) {
                    JsonElement data = message.get("data");
                    screen.dispatch(event, data == null ? "null" : data.toString());
                }
            }
            default -> WebGUIMod.LOGGER.debug("webgui screens: unknown op {}", op);
        }
    }

    private static void put(Screens.Screen spec, String page) {
        Live existing = SCREENS.get(spec.id());
        if (existing != null) {
            if (existing.page.equals(page)) {
                // The same page: moved, resized or simply sent again with a new token.
                existing.place(spec);
                existing.freshUrl(spec.url());
                return;
            }
            existing.close();
        } else if (SCREENS.size() >= Screens.MAX_SCREENS) {
            return;
        }
        SCREENS.put(spec.id(), new Live(spec, page));
    }

    /** Every screen goes: on leaving a server, and before the server sends its list again. */
    public static void clear() {
        for (Live screen : SCREENS.values()) {
            screen.close();
        }
        SCREENS.clear();
        drawable = List.of();
        hovered = null;
    }

    private static Screens.Screen read(JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return null;
        }
        JsonObject o = element.getAsJsonObject();
        try {
            return new Screens.Screen(string(o, "id"), string(o, "world"),
                    o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble(),
                    o.has("yaw") ? o.get("yaw").getAsFloat() : 0f,
                    o.has("pitch") ? o.get("pitch").getAsFloat() : 0f,
                    o.get("width").getAsDouble(), o.get("height").getAsDouble(),
                    string(o, "url"),
                    o.has("resolution") ? o.get("resolution").getAsInt() : Screens.DEFAULT_RESOLUTION,
                    o.has("transparent") && o.get("transparent").getAsBoolean(),
                    !o.has("interactive") || o.get("interactive").getAsBoolean());
        } catch (RuntimeException e) {
            WebGUIMod.LOGGER.debug("webgui screens: bad screen: {}", e.toString());
            return null;
        }
    }

    private static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    // --- every tick --------------------------------------------------------------------------

    /** Once, at start: before the first screen's browser, which it has to hear about. */
    public static void register() {
        WebBrowser.addListener(new BridgeInjector());
        WorldScreenRenderer.register();
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || SCREENS.isEmpty()) {
            if (!drawable.isEmpty()) {
                drawable = List.of();
            }
            hovered = null;
            return;
        }
        String world = land.webgui.compat.Levels.dimension(mc.level);
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getViewVector(1f);
        double viewCone = viewCone(mc);
        boolean enabled = WebGUIClientConfig.worldScreens() && WebBrowser.ready();
        double distance = WebGUIClientConfig.screenDistance();
        int maxActive = WebGUIClientConfig.screenMaxActive();

        List<Live> here = new ArrayList<>();
        for (Live screen : SCREENS.values()) {
            if (!screen.spec.world().equals(world)) {
                screen.close();
                continue;
            }
            screen.measure(eye, look, viewCone);
            if (screen.distance <= DRAW_DISTANCE) {
                here.add(screen);
            } else {
                screen.close();
            }
        }

        // Who gets a browser: the nearest, with the ones the player can see ahead of the ones
        // behind them, and a screen that already has one keeping it a little longer.
        List<Live> wanted = new ArrayList<>();
        if (enabled) {
            for (Live screen : here) {
                double limit = screen.browser != null ? distance + HYSTERESIS : distance;
                if (screen.distance <= limit) {
                    wanted.add(screen);
                }
            }
            wanted.sort(Comparator.comparingDouble(s -> s.visible ? s.distance : s.distance * 3));
            if (wanted.size() > maxActive) {
                wanted = wanted.subList(0, maxActive);
            }
        }
        long now = System.currentTimeMillis();
        int quality = WebGUIClientConfig.screenQuality();
        // Pixels on the player's screen per block, one block away.
        double pixelsPerBlock = mc.getWindow().getHeight()
                / (2 * Math.tan(Math.toRadians(mc.options.fov().get()) / 2));
        for (Live screen : here) {
            if (wanted.contains(screen)) {
                screen.open();
                screen.rescale(pixelsPerBlock, SHARPNESS[quality], now);
                screen.sampleCost(now);
            } else {
                screen.close();
            }
        }
        share(here, FRAME_BUDGETS[quality], PIXEL_BUDGETS[quality]);
        for (Live screen : here) {
            screen.pace();
        }
        drawable = here;
        updateHover(mc, eye, look);
    }

    /**
     * Shares the budget out among the pages in view, nearest first: each gets the rate its
     * distance allows while the budget lasts, and those past it paint slower.
     *
     * <p>A page is charged what it actually did lately, not what it could: a board that
     * changes once a second costs next to nothing and does not hold anyone else back. Only a
     * page painting about as fast as it is allowed to might want more, and it is charged for
     * all of that.
     */
    private static void share(List<Live> screens, int frameBudget, long pixelBudget) {
        List<Live> shown = new ArrayList<>();
        for (Live screen : screens) {
            if (screen.browser != null && screen.visible) {
                shown.add(screen);
            }
        }
        shown.sort(Comparator.comparingDouble(s -> s.distance));
        double framesLeft = frameBudget;
        double pixelsLeft = pixelBudget;
        for (Live screen : shown) {
            int full = screen.distanceRate();
            if (frameBudget == Integer.MAX_VALUE) {
                screen.budgetRate = full;
                continue;
            }
            double frame = screen.drawnPixels();
            boolean busy = screen.frameRate <= 0 || screen.paintRate >= 0.6 * screen.frameRate;
            double wantsFrames = busy ? full : screen.paintRate;
            double wantsPixels = busy ? full * frame : screen.pixelRate;
            int rate;
            if (wantsFrames <= framesLeft && wantsPixels <= pixelsLeft) {
                rate = full;
            } else {
                double affordable = Math.min(Math.max(0, framesLeft), Math.max(0, pixelsLeft) / frame);
                rate = (int) Math.max(MIN_VISIBLE_RATE, Math.min(full, Math.floor(affordable)));
            }
            screen.budgetRate = rate;
            framesLeft -= Math.min(wantsFrames, rate);
            pixelsLeft -= Math.min(wantsPixels, rate * frame);
        }
    }

    /**
     * Half the angle across the corners of the view, in radians, with a margin: a screen
     * whose centre is off to the side may still have a corner in view.
     */
    private static double viewCone(Minecraft mc) {
        double fov = Math.toRadians(mc.options.fov().get());
        var window = mc.getWindow();
        double aspect = window.getHeight() > 0 ? (double) window.getWidth() / window.getHeight() : 16.0 / 9.0;
        double halfDiagonal = Math.atan(Math.tan(fov / 2) * Math.sqrt(1 + aspect * aspect));
        return halfDiagonal + Math.toRadians(10);
    }

    // --- pointing at one ---------------------------------------------------------------------

    private static void updateHover(Minecraft mc, Vec3 eye, Vec3 look) {
        Live previous = hovered;
        Hit hit = Mc.hasScreen(mc) ? null : pick(mc, eye, look);
        hovered = hit != null ? hit.screen : null;
        if (previous != null && previous != hovered && previous.browser != null) {
            // Out of the page entirely, so whatever it highlights under the mouse lets go.
            previous.browser.sendMouseMove(-1, -1);
        }
        if (hit != null && hovered.browser != null && (hit.x != hoverX || hit.y != hoverY || previous != hovered)) {
            hovered.browser.sendMouseMove(hovered.viewX(hit.x), hovered.viewY(hit.y));
        }
        hoverX = hit != null ? hit.x : -1;
        hoverY = hit != null ? hit.y : -1;
    }

    private record Hit(Live screen, int x, int y, double distance) {
    }

    /**
     * The screen under the crosshair, if one is close enough and nothing stands in front of it.
     * A screen that is not interactive is not there as far as the crosshair is concerned: it is
     * never picked, and it does not hide one behind it.
     */
    private static Hit pick(Minecraft mc, Vec3 eye, Vec3 look) {
        Hit best = null;
        for (Live screen : drawable) {
            if (screen.browser == null || screen.distance > REACH || !screen.spec.interactive()) {
                continue;
            }
            Hit hit = screen.intersect(eye, look);
            if (hit != null && (best == null || hit.distance < best.distance)) {
                best = hit;
            }
        }
        if (best == null) {
            return null;
        }
        Vec3 point = eye.add(look.scale(best.distance));
        HitResult blocked = mc.level.clip(new ClipContext(eye, point,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (blocked != null && blocked.getType() != HitResult.Type.MISS
                && blocked.getLocation().distanceToSqr(eye) < (best.distance - 0.05) * (best.distance - 0.05)) {
            return null;
        }
        return best;
    }

    /** Whether the crosshair is on a screen, so a click belongs to the page and not the world. */
    public static boolean pointingAtScreen() {
        return hovered != null && hovered.browser != null;
    }

    /**
     * Clicks the page under the crosshair.
     *
     * @return whether there was one, in which case the game must not act on the click itself
     */
    public static boolean click() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return false;
        }
        Hit hit = pick(mc, mc.player.getEyePosition(), mc.player.getViewVector(1f));
        if (hit == null) {
            return false;
        }
        // Holding the use button repeats it every few ticks; one press is one click.
        long now = System.currentTimeMillis();
        if (now - lastClickAt < CLICK_REPEAT_MILLIS) {
            return true;
        }
        lastClickAt = now;
        WebBrowser browser = hit.screen.browser;
        int x = hit.screen.viewX(hit.x);
        int y = hit.screen.viewY(hit.y);
        browser.sendMouseMove(x, y);
        browser.sendMousePress(x, y, 0);
        browser.sendMouseRelease(x, y, 0);
        return true;
    }

    // --- for the renderer and the bridge -----------------------------------------------------

    static boolean anyToDraw() {
        return !drawable.isEmpty();
    }

    static Collection<Live> drawable() {
        return drawable;
    }

    /** The id of the screen a browser shows, or null for a browser that is not a screen's. */
    public static String screenOf(WebBrowser browser) {
        if (browser == null) {
            return null;
        }
        for (Live screen : SCREENS.values()) {
            if (screen.browser == browser) {
                return screen.spec.id();
            }
        }
        return null;
    }

    /**
     * The id of the screen showing a native browser, by Chromium's own number for it, or null
     * for a browser that is not a screen's. Safe from any thread: the page bridge asks from
     * Chromium's.
     */
    public static String screenOfNative(int nativeId) {
        if (nativeId < 0) {
            return null;
        }
        for (Map.Entry<WebBrowser, String> owner : OWNERS.entrySet()) {
            if (owner.getKey().nativeId() == nativeId) {
                return owner.getValue();
            }
        }
        return null;
    }

    /** How far the player is from a screen, or infinity when it is not in their dimension. */
    public static double distanceTo(String id) {
        Live screen = SCREENS.get(id);
        return screen != null && drawable.contains(screen) ? screen.distance : Double.POSITIVE_INFINITY;
    }

    /** How many screens have a browser right now; for the debug screen and the tests. */
    public static int activeCount() {
        int count = 0;
        for (Live screen : SCREENS.values()) {
            if (screen.browser != null) {
                count++;
            }
        }
        return count;
    }

    // --- one screen --------------------------------------------------------------------------

    static final class Live {
        Screens.Screen spec;

        // Where it is, worked out once when it is placed.
        double cx;
        double cy;
        double cz;
        double nx;
        double ny;
        double nz;
        private double rx;
        private double ry;
        private double rz;
        private double ux;
        private double uy;
        private double uz;
        float halfWidth;
        float halfHeight;
        final Quaternionf rotation = new Quaternionf();

        // What the player sees of it, as of the last tick.
        double distance = Double.POSITIVE_INFINITY;
        boolean visible;

        WebBrowser browser;
        /** When the address in {@link #spec} arrived; its token may be stale by now. */
        long receivedAt = System.currentTimeMillis();
        private long askedAt;
        private int pageWidth;
        private int pageHeight;
        private int frameRate = -1;
        private Object lastTexture;
        /** What the page is drawn at, of its layout size; see {@link WebBrowser#setRenderScale}. */
        private double scale = 1;
        private boolean scaled;
        private double scaleWanted = 1;
        private long scaleWantedSince;
        /** Pixels a second the page has been sending to the GPU lately, and frames it painted. */
        private double pixelRate;
        private double paintRate;
        private long pixelsMark = -1;
        private long paintsMark;
        private long pixelsMarkAt;
        /** The rate the budget leaves this page; see {@link #share}. */
        private int budgetRate = Integer.MAX_VALUE;

        /** What the page is, apart from the token in its address; see {@link Screens#put}. */
        final String page;

        Live(Screens.Screen spec, String page) {
            this.page = page;
            place(spec);
        }

        void place(Screens.Screen spec) {
            this.spec = spec;
            cx = spec.x();
            cy = spec.y();
            cz = spec.z();
            halfWidth = (float) (spec.width() / 2);
            halfHeight = (float) (spec.height() / 2);
            // The face points along the game's look direction for this yaw and pitch: turned
            // about y by -yaw, then tipped about x by pitch, from facing south (+z).
            rotation.identity()
                    .rotateY((float) Math.toRadians(-spec.yaw()))
                    .rotateX((float) Math.toRadians(spec.pitch()));
            org.joml.Vector3f n = rotation.transform(new org.joml.Vector3f(0, 0, 1));
            org.joml.Vector3f r = rotation.transform(new org.joml.Vector3f(1, 0, 0));
            org.joml.Vector3f u = rotation.transform(new org.joml.Vector3f(0, 1, 0));
            nx = n.x;
            ny = n.y;
            nz = n.z;
            rx = r.x;
            ry = r.y;
            rz = r.z;
            ux = u.x;
            uy = u.y;
            uz = u.z;

            int w = Math.min(Screens.MAX_PAGE_PIXELS, Math.max(1, (int) Math.round(spec.width() * spec.resolution())));
            int h = Math.min(Screens.MAX_PAGE_PIXELS, Math.max(1, (int) Math.round(spec.height() * spec.resolution())));
            boolean resized = w != pageWidth || h != pageHeight;
            pageWidth = w;
            pageHeight = h;
            if (browser != null && resized) {
                if (scaled) {
                    browser.setRenderScale(w, h, scale);
                } else {
                    browser.resize(w, h);
                }
            }
        }

        /** Distance to the nearest point of the panel, and whether it is in front of the player. */
        void measure(Vec3 eye, Vec3 look, double viewCone) {
            double dx = eye.x - cx;
            double dy = eye.y - cy;
            double dz = eye.z - cz;
            double along = dx * rx + dy * ry + dz * rz;
            double up = dx * ux + dy * uy + dz * uz;
            double out = dx * nx + dy * ny + dz * nz;
            double clampedAlong = Math.max(-halfWidth, Math.min(halfWidth, along));
            double clampedUp = Math.max(-halfHeight, Math.min(halfHeight, up));
            double ea = along - clampedAlong;
            double eu = up - clampedUp;
            distance = Math.sqrt(ea * ea + eu * eu + out * out);

            // In view: the player is on its face side, or either side of a transparent page,
            // which shows from behind too, and the panel's bounding sphere is inside the cone
            // the camera sees.
            if (out <= 0 && !spec.transparent()) {
                visible = false;
                return;
            }
            double radius = Math.sqrt(halfWidth * halfWidth + halfHeight * halfHeight);
            double toX = cx - eye.x;
            double toY = cy - eye.y;
            double toZ = cz - eye.z;
            double toLength = Math.sqrt(toX * toX + toY * toY + toZ * toZ);
            if (toLength <= radius) {
                visible = true;
                return;
            }
            double cos = (toX * look.x + toY * look.y + toZ * look.z) / toLength;
            double angle = Math.acos(Math.max(-1, Math.min(1, cos)));
            visible = angle <= viewCone + Math.asin(Math.min(1, radius / toLength));
        }

        /** Whether the page has a transparent background, and so no casing around it. */
        boolean transparent() {
            return spec.transparent();
        }

        Hit intersect(Vec3 eye, Vec3 look) {
            double facing = look.x * nx + look.y * ny + look.z * nz;
            if (facing >= -1e-6) {
                // Looking at its back, or along it.
                return null;
            }
            double toPlane = ((cx - eye.x) * nx + (cy - eye.y) * ny + (cz - eye.z) * nz) / facing;
            if (toPlane <= 0 || toPlane > REACH) {
                return null;
            }
            double px = eye.x + look.x * toPlane - cx;
            double py = eye.y + look.y * toPlane - cy;
            double pz = eye.z + look.z * toPlane - cz;
            double along = px * rx + py * ry + pz * rz;
            double up = px * ux + py * uy + pz * uz;
            if (Math.abs(along) > halfWidth || Math.abs(up) > halfHeight) {
                return null;
            }
            int x = (int) Math.floor((along + halfWidth) / (2 * halfWidth) * pageWidth);
            int y = (int) Math.floor((halfHeight - up) / (2 * halfHeight) * pageHeight);
            return new Hit(this, Math.min(pageWidth - 1, x), Math.min(pageHeight - 1, y), toPlane);
        }

        void open() {
            if (browser != null) {
                return;
            }
            long now = System.currentTimeMillis();
            if (now - receivedAt > FRESH_URL_MILLIS) {
                if (askedAt == 0) {
                    askedAt = now;
                    JsonObject request = new JsonObject();
                    request.addProperty("id", spec.id());
                    land.webgui.WebviewPageToClientBridge.sendToServer(Screens.URL_REQUEST, request.toString());
                    return;
                }
                if (now - askedAt < URL_ANSWER_MILLIS) {
                    return;
                }
                // No answer: a server that cannot give one, so the address it gave will do.
            }
            askedAt = 0;
            browser = WebBrowser.create(WebGUIAssetServer.resolve(spec.url()), spec.transparent(), bridge());
            browser.resize(pageWidth, pageHeight);
            OWNERS.put(browser, spec.id());
            frameRate = -1;
            lastTexture = null;
            resetCost();
        }

        private void resetCost() {
            scale = 1;
            scaled = false;
            scaleWanted = 1;
            pixelRate = 0;
            paintRate = 0;
            pixelsMark = -1;
            budgetRate = Integer.MAX_VALUE;
        }

        void freshUrl(String url) {
            spec = spec.withUrl(url);
            receivedAt = System.currentTimeMillis();
            askedAt = 0;
        }

        /** The rate the player could tell apart at this distance, budget aside. */
        int distanceRate() {
            int full = WebGUIClientConfig.browserFrameRate() > 0 ? WebGUIClientConfig.browserFrameRate() : 60;
            if (distance < 8) {
                return Math.min(full, 60);
            }
            if (distance < 24) {
                return Math.min(full, 30);
            }
            return Math.min(full, 15);
        }

        /** Pixels in one whole frame of the page as it is drawn now. */
        double drawnPixels() {
            return Math.max(1, pageWidth * scale) * Math.max(1, pageHeight * scale);
        }

        /**
         * Draws the page with about as many pixels as it covers on the player's screen.
         *
         * <p>Only while it is in view: out of view it shows nothing, and coming back into view
         * it should not start blurred. More pixels are given at once, fewer only once they have
         * been enough for a second, so walking about does not resize it back and forth.
         */
        void rescale(double pixelsPerBlock, double sharpness, long now) {
            if (browser == null || !visible) {
                return;
            }
            double target = 1;
            if (!Double.isInfinite(sharpness)) {
                double covered = 2 * halfHeight / Math.max(0.5, distance) * pixelsPerBlock;
                double needed = covered * sharpness / pageHeight;
                for (double step : SCALES) {
                    if (step >= needed) {
                        target = step;
                    }
                }
            }
            if (target > scale) {
                applyScale(target);
            } else if (target < scale) {
                if (target != scaleWanted) {
                    scaleWanted = target;
                    scaleWantedSince = now;
                } else if (now - scaleWantedSince >= SCALE_DOWN_MILLIS) {
                    applyScale(target);
                }
            } else {
                scaleWanted = scale;
            }
        }

        private void applyScale(double value) {
            scale = value;
            scaleWanted = value;
            scaled = true;
            browser.setRenderScale(pageWidth, pageHeight, value);
        }

        /** Keeps {@link #pixelRate} and {@link #paintRate} current. */
        void sampleCost(long now) {
            if (browser == null) {
                return;
            }
            long pixels = browser.uploadedPixels();
            long paints = browser.paints();
            if (pixelsMark < 0) {
                pixelsMark = pixels;
                paintsMark = paints;
                pixelsMarkAt = now;
                return;
            }
            long elapsed = now - pixelsMarkAt;
            if (elapsed >= 500) {
                // A new texture or view counts from zero again; that half second counts as none.
                pixelRate = pixelRate * 0.5 + Math.max(0, pixels - pixelsMark) * 500.0 / elapsed;
                paintRate = paintRate * 0.5 + Math.max(0, paints - paintsMark) * 500.0 / elapsed;
                pixelsMark = pixels;
                paintsMark = paints;
                pixelsMarkAt = now;
            }
        }

        /**
         * A position on the page, in its layout pixels, as the browser drawing it takes one: in
         * the pixels it draws, which the emulated layout then scales back up.
         */
        int viewX(int x) {
            return (int) Math.floor(x * scale);
        }

        int viewY(int y) {
            return (int) Math.floor(y * scale);
        }

        /** How often the page paints: what the player could tell apart, and the budget allows. */
        void pace() {
            if (browser == null || browser.view() == null) {
                return;
            }
            int wanted = visible ? Math.min(distanceRate(), budgetRate) : 1;
            if (wanted != frameRate) {
                frameRate = wanted;
                browser.setWindowlessFrameRate(wanted);
            }
        }

        /**
         * The page's texture for this frame, or null while there is nothing to show.
         *
         * <p>Brought up to date only while the player can see it: a page out of view still
         * paints now and then, and sending those pictures to the card buys nothing.
         */
        Object textureForFrame() {
            if (browser == null || !browser.isTextureReady()) {
                return null;
            }
            if (visible || lastTexture == null) {
                lastTexture = browser.getTextureIdentifier();
            }
            return lastTexture;
        }

        String bridge() {
            JsonObject info = new JsonObject();
            info.addProperty("id", spec.id());
            info.addProperty("width", spec.width());
            info.addProperty("height", spec.height());
            return WebviewScriptInject.screenBridgeSetup(WebGUIAssetServer.base(), info.toString());
        }

        void dispatch(String event, String dataJson) {
            String js = "(function(){var d=" + dataJson + ";"
                    + "window.dispatchEvent(new CustomEvent('webgui:'+" + GSON.toJson(event) + ",{detail:d}));})();";
            String url = browser.getURL();
            browser.executeJavaScript(js, url != null ? url : "", 0);
        }

        void close() {
            if (browser != null) {
                OWNERS.remove(browser);
                browser.close();
                browser = null;
            }
            lastTexture = null;
            frameRate = -1;
            resetCost();
            if (hovered == this) {
                hovered = null;
            }
        }
    }

    /**
     * Sets the bridge up again in every document a screen loads; the same fallback the main
     * page gets, for the case where setting it up front failed.
     */
    private static final class BridgeInjector implements WebBrowser.Listener {
        @Override
        public void onLoadStart(WebBrowser browser, String url) {
            inject(browser);
        }

        @Override
        public void onLoadEnd(WebBrowser browser, String url, int httpStatus) {
            inject(browser);
        }

        private static void inject(WebBrowser browser) {
            Minecraft.getInstance().execute(() -> {
                for (Live screen : SCREENS.values()) {
                    if (screen.browser == browser) {
                        String url = browser.getURL();
                        browser.executeJavaScript(screen.bridge(), url != null ? url : "", 0);
                        // Asked again on the next tick: the rate set as the browser opened may
                        // have reached it before Chromium had made it, and been lost, leaving a
                        // page out of view painting at full speed. By its first load it exists.
                        screen.frameRate = -1;
                        return;
                    }
                }
            });
        }
    }
}
