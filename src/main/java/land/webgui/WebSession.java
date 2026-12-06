package land.webgui;

import land.webgui.browser.WebBrowser;

public final class WebSession {
    private static WebBrowser browser;
    private static WebBrowser suspendedHudBrowser;
    private static Mode mode = Mode.NONE;

    public enum Mode {
        NONE,
        GUI_SCREEN,
        HUD_OVERLAY
    }

    private WebSession() {}

    public static WebBrowser browser() {
        return browser;
    }

    public static WebBrowser hudBrowser() {
        if (mode == Mode.HUD_OVERLAY) {
            return browser;
        }
        if (mode == Mode.GUI_SCREEN) {
            return suspendedHudBrowser;
        }
        return null;
    }

    public static Mode mode() {
        return mode;
    }

    /**
     * The HUD layer {@code browser} shows: {@code main} for the main HUD, parked or not, the
     * layer's name for a named one, and null for anything else, such as a full-screen page.
     */
    public static String hudLayerOf(WebBrowser target) {
        if (target == null) {
            return null;
        }
        if (target == hudBrowser()) {
            return land.webgui.protocol.Protocol.MAIN_HUD_LAYER;
        }
        HudLayers.Layer layer = HudLayers.byBrowser(target);
        return layer != null ? layer.name : null;
    }

    public static void dispose() {
        closeActiveBrowser();
        closeSuspendedHudBrowser();
        HudLayers.closeAll();
        mode = Mode.NONE;
        WebviewClientBridge.clearCache();
    }

    private static void closeActiveBrowser() {
        // Whatever the closing page hid comes back with it.
        if (mode == Mode.GUI_SCREEN) {
            WebVanillaHud.clearGui();
        } else if (mode == Mode.HUD_OVERLAY && browser != null) {
            WebVanillaHud.clearHud(browser.nativeId());
            PageHotkeys.forget(browser.nativeId());
        }
        if (browser != null) {
            browser.close();
            browser = null;
        }
    }

    private static void closeSuspendedHudBrowser() {
        if (suspendedHudBrowser != null) {
            WebVanillaHud.clearHud(suspendedHudBrowser.nativeId());
            PageHotkeys.forget(suspendedHudBrowser.nativeId());
            suspendedHudBrowser.close();
            suspendedHudBrowser = null;
        }
    }

    public static void closeGuiAndRestoreHud() {
        if (mode != Mode.GUI_SCREEN) {
            return;
        }
        closeActiveBrowser();
        if (suspendedHudBrowser != null) {
            browser = suspendedHudBrowser;
            suspendedHudBrowser = null;
            mode = Mode.HUD_OVERLAY;
        } else {
            mode = Mode.NONE;
        }
        WebviewClientBridge.clearCache();
    }

    /**
     * The bridge, run before each document's own scripts. A browser keeps the mode it was
     * opened in: a parked HUD comes back as a HUD, and a GUI is never turned into one.
     */
    private static String bridgeScript(boolean hud) {
        return WebviewScriptInject.bridgeSetup(WebGUIAssetServer.base(), hud,
                hud ? land.webgui.protocol.Protocol.MAIN_HUD_LAYER : null);
    }

    public static WebBrowser openForGui(String url) {
        if (mode == Mode.HUD_OVERLAY && browser != null) {
            // Coming from the hud: park it. Nothing should already be parked in this mode,
            // but closing first keeps that from becoming a leak if it ever is.
            closeSuspendedHudBrowser();
            suspendedHudBrowser = browser;
            browser = null;
        } else {
            // One gui replacing another, which is ordinary: dying with a gui open does it.
            // Only the outgoing gui is closed here - whatever hud is parked belongs to
            // whoever opened the first gui, and closing it here left the player with no
            // hud at all once they escaped out.
            closeActiveBrowser();
        }
        browser = WebBrowser.create(WebGUIAssetServer.resolve(url), true, bridgeScript(false));
        mode = Mode.GUI_SCREEN;
        WebviewClientBridge.clearCache();
        return browser;
    }

    public static WebBrowser openForHud(String url) {
        closeSuspendedHudBrowser();
        if (mode == Mode.HUD_OVERLAY && browser != null) {
            browser.loadURL(WebGUIAssetServer.resolve(url));
            WebviewClientBridge.clearCache();
            return browser;
        }
        closeActiveBrowser();
        browser = WebBrowser.create(WebGUIAssetServer.resolve(url), true, bridgeScript(true));
        mode = Mode.HUD_OVERLAY;
        WebviewClientBridge.clearCache();
        return browser;
    }

    /**
     * Refreshes any open page that came from the server's own files.
     *
     * The address does not change across a reload, only the bytes behind it, so nothing
     * would make the browser ask again on its own. A page from a web host is left alone.
     */
    public static void reloadBundledPages() {
        String origin = WebGUIAssetServer.origin();
        if (origin.isEmpty()) {
            return;
        }
        boolean any = reloadIfBundled(browser, origin) | reloadIfBundled(suspendedHudBrowser, origin)
                | HudLayers.reloadBundled(origin);
        if (any) {
            // The bridge only pushes what changed, and a reloaded page has nothing.
            WebviewClientBridge.clearCache();
        }
    }

    private static boolean reloadIfBundled(WebBrowser target, String origin) {
        if (target == null) {
            return false;
        }
        String url = target.getURL();
        if (url == null || !url.startsWith(origin)) {
            return false;
        }
        target.reload();
        return true;
    }

    public static void closeHudOnly() {
        if (mode == Mode.HUD_OVERLAY) {
            closeActiveBrowser();
            mode = Mode.NONE;
        }
        closeSuspendedHudBrowser();
    }
}
