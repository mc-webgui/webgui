package land.webgui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
//? if fabric {
import net.fabricmc.loader.api.FabricLoader;
//? } else {
/*import net.neoforged.fml.loading.FMLPaths;*/
//? }

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Settings that belong to the player, not the server.
 *
 * Written on change rather than on exit: the choice here is often made to diagnose a
 * crash, and a crash must not lose it.
 */
public final class WebGUIClientConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** As fast as this setting goes. Past it a notch throws a page across its own length. */
    public static final int SCROLL_MAX = 40;

    /** Off by default: a developer's tool, and it makes the log noisier. */
    private boolean devTools = false;

    /** How often the browser may paint. 0 leaves whatever CEF defaults to. */
    private int browserFrameRate = 144;

    /**
     * How many wheel notches a page is told about for each one the game reports.
     *
     * One for one is what a browser does, and in a page it reads as barely moving — the game
     * counts a notch where a desktop browser counts several lines.
     */
    private int scrollNotches = 25;

    /** Whether Chromium opens the system save dialog instead of filing downloads itself. */
    private boolean askWhereToSaveDownloads = false;

    /** Whether a page may start audio or video without the player touching it first. */
    private boolean allowPageAutoplay = false;

    /** Whether the HUD page may listen for keys of its own while the player plays. */
    private boolean pageHotkeys = true;

    /** How close, in blocks, a screen in the world has to be before its page is loaded. */
    private int screenDistance = 48;

    /**
     * How many screens in the world may have a page loaded at once. Each is a browser of its
     * own, so this is the setting that bounds what screens cost. 0 turns their pages off.
     */
    private int screenMaxActive = 4;

    /**
     * How many HUD pages a server may show at once, the main one included. Each is a browser of
     * its own drawn over the game every frame, so this bounds what HUD layers cost.
     */
    private int hudMaxLayers = 4;

    /**
     * How much the pages on screens in the world may draw: 0 low, 1 medium, 2 high, 3 full.
     * Sets how many frames they may paint and pixels they may send to the GPU together, a
     * second, and how sharp a distant one is drawn; full draws every page at its own size and
     * rate, as it asks.
     */
    private int screenQuality = 1;

    private static WebGUIClientConfig instance = new WebGUIClientConfig();

    private WebGUIClientConfig() {}

    private static Path configPath() {
        //? if fabric {
        return FabricLoader.getInstance().getConfigDir().resolve("webgui").resolve("client.json");
        //? } else {
        /*return FMLPaths.CONFIGDIR.get().resolve("webgui").resolve("client.json");*/
        //? }
    }

    public static void load() {
        Path path = configPath();
        try {
            if (Files.isRegularFile(path)) {
                WebGUIClientConfig read = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8),
                        WebGUIClientConfig.class);
                if (read != null) {
                    instance = read;
                }
            }
        } catch (IOException | RuntimeException e) {
            // A typo in a hand-edited file must not stop the game starting.
            WebGUIMod.LOGGER.warn("webgui: could not read {} - using defaults ({})", path, e.toString());
        }
    }

    private static void save() {
        Path path = configPath();
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(instance), StandardCharsets.UTF_8);
        } catch (IOException e) {
            WebGUIMod.LOGGER.warn("webgui: could not write {}: {}", path, e.toString());
        }
    }

    public static boolean devTools() {
        return instance.devTools;
    }

    public static int browserFrameRate() {
        return Math.max(0, instance.browserFrameRate);
    }

    /** Clamped, because a hand-edited zero would stop a page scrolling at all. */
    public static int scrollNotches() {
        return Math.min(SCROLL_MAX, Math.max(1, instance.scrollNotches));
    }

    public static void setScrollNotches(int value) {
        int wanted = Math.min(SCROLL_MAX, Math.max(1, value));
        if (instance.scrollNotches == wanted) {
            return;
        }
        instance.scrollNotches = wanted;
        save();
    }

    public static void setDevTools(boolean value) {
        if (instance.devTools == value) {
            return;
        }
        instance.devTools = value;
        save();
    }

    public static boolean askWhereToSaveDownloads() {
        return instance.askWhereToSaveDownloads;
    }

    public static void setAskWhereToSaveDownloads(boolean value) {
        if (instance.askWhereToSaveDownloads == value) {
            return;
        }
        instance.askWhereToSaveDownloads = value;
        save();
    }

    public static boolean allowPageAutoplay() {
        return instance.allowPageAutoplay;
    }

    public static void setAllowPageAutoplay(boolean value) {
        if (instance.allowPageAutoplay == value) {
            return;
        }
        instance.allowPageAutoplay = value;
        save();
    }

    public static boolean pageHotkeys() {
        return instance.pageHotkeys;
    }

    public static void setPageHotkeys(boolean value) {
        if (instance.pageHotkeys == value) {
            return;
        }
        instance.pageHotkeys = value;
        save();
    }

    public static void setBrowserFrameRate(int value) {
        int wanted = Math.max(0, value);
        if (instance.browserFrameRate == wanted) {
            return;
        }
        instance.browserFrameRate = wanted;
        save();
    }

    /** Whether screens a server puts in the world are shown as pages, or only as dark panels. */
    public static boolean worldScreens() {
        return screenMaxActive() > 0;
    }

    /** Clamped: past 128 blocks a screen is a few pixels across and not worth a browser. */
    public static int screenDistance() {
        return Math.min(128, Math.max(8, instance.screenDistance));
    }

    /** Clamped, so a hand-edited value cannot start dozens of browsers. */
    public static int screenMaxActive() {
        return Math.min(16, Math.max(0, instance.screenMaxActive));
    }

    public static void setScreenMaxActive(int value) {
        int wanted = Math.min(16, Math.max(0, value));
        if (instance.screenMaxActive == wanted) {
            return;
        }
        instance.screenMaxActive = wanted;
        save();
    }

    /** Clamped: one is the main HUD alone, and past eight a HUD is a second game screen. */
    public static int hudMaxLayers() {
        return Math.min(8, Math.max(1, instance.hudMaxLayers));
    }

    public static void setHudMaxLayers(int value) {
        int wanted = Math.min(8, Math.max(1, value));
        if (instance.hudMaxLayers == wanted) {
            return;
        }
        instance.hudMaxLayers = wanted;
        save();
    }

    public static final int SCREEN_QUALITY_FULL = 3;

    /** Clamped to the four levels; see the field. */
    public static int screenQuality() {
        return Math.min(SCREEN_QUALITY_FULL, Math.max(0, instance.screenQuality));
    }

    public static void setScreenQuality(int value) {
        int wanted = Math.min(SCREEN_QUALITY_FULL, Math.max(0, value));
        if (instance.screenQuality == wanted) {
            return;
        }
        instance.screenQuality = wanted;
        save();
    }
}
