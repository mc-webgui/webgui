package land.webgui.protocol;

/**
 * The WebGUI network protocol: its version, its channels and the limits on what travels over
 * them.
 *
 * <p>Both server sides speak it, the mod through the game's own networking and the Paper plugin
 * through plugin messaging, and every client checks it. Nothing here may depend on the game, so
 * the two sides build from the same source and cannot drift apart.
 */
public final class Protocol {

    private Protocol() {
    }

    /**
     * Bumped when a payload's layout changes. A client compares it with its own and tells the
     * player when the server speaks a different one, instead of misreading the bytes.
     */
    public static final int VERSION = 1;

    /** The namespace of every channel. */
    public static final String NAMESPACE = "webgui";

    /** {@link Payloads.OpenWeb#mode()}: a full-screen page. */
    public static final int MODE_GUI = 0;
    /** {@link Payloads.OpenWeb#mode()}: a transparent overlay. */
    public static final int MODE_HUD = 1;

    /**
     * The HUD layer {@link Payloads.OpenWeb} opens: the one HUD page every client has. Named
     * layers beside it travel on {@link Channel#HUD_LAYER}.
     */
    public static final String MAIN_HUD_LAYER = "main";

    // --- Limits. A reader refuses anything longer, and a client drops the connection on a
    // string over its limit, so a writer must refuse rather than cut.

    public static final int MAX_URL_LENGTH = 16_384;
    public static final int MAX_EVENT_NAME_LENGTH = 256;
    public static final int MAX_EVENT_DATA_LENGTH = 32_768;
    public static final int MAX_VERSION_LENGTH = 64;
    /** One asset path. Longer than any sane bundle nests, short enough to bound the manifest. */
    public static final int MAX_ASSET_PATH_LENGTH = 256;
    /** The whole file list, sent once per join. Half of a custom payload's 1 MiB ceiling. */
    public static final int MAX_MANIFEST_LENGTH = 512 * 1024;
    /**
     * Bytes per asset chunk: well under the ceiling in either direction, and small enough that
     * one player's download does not sit in front of everyone else's gameplay packets.
     */
    public static final int ASSET_CHUNK_BYTES = 32 * 1024;
    /** A HUD layer's name; see {@link HudPlacement#validLayer}. */
    public static final int MAX_HUD_LAYER_LENGTH = 32;
    /** A HUD layer's region, {@code x y width height}; see {@link HudPlacement}. */
    public static final int MAX_HUD_REGION_LENGTH = 64;

    /** The channels, by the path under {@link #NAMESPACE}. */
    public enum Channel {
        /** S2C: open a page as a GUI or a HUD. */
        OPEN_WEB("open_web"),
        /** S2C: the page the main-menu key opens. */
        MAIN_MENU("set_main_menu"),
        /** S2C: a named event for the open page. */
        EMIT_TO_PAGE("emit_to_page"),
        /** C2S: a named event from a page. */
        PAGE_EVENT("page_event"),
        /** S2C: the entity a bound GUI was opened from. */
        ENTITY_CONTEXT("entity_context"),
        /** S2C: origins whose pages may run commands and use chat. */
        TRUSTED_ORIGINS("trusted_origins"),
        /** S2C: the page that replaces the death screen. */
        DEATH_SCREEN("death_screen"),
        /** S2C: what the server runs, sent on join. */
        HELLO("hello"),
        /** S2C: the pages the server hosts. */
        ASSET_MANIFEST("asset_manifest"),
        /** C2S: one hosted file, please. */
        ASSET_REQUEST("asset_request"),
        /** S2C: one slice of a hosted file. */
        ASSET_CHUNK("asset_chunk"),
        /** S2C: open or close a named HUD layer. A client without it has the main HUD only. */
        HUD_LAYER("hud_layer");

        private final String path;

        Channel(String path) {
            this.path = path;
        }

        /** The path, e.g. {@code open_web}. */
        public String path() {
            return path;
        }

        /** The full id, e.g. {@code webgui:open_web}, as plugin messaging names a channel. */
        public String id() {
            return NAMESPACE + ":" + path;
        }
    }
}
