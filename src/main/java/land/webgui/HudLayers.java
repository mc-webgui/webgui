package land.webgui;

import land.webgui.browser.WebBrowser;
import land.webgui.protocol.HudPlacement;
import land.webgui.protocol.Protocol;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The named HUD layers: HUD pages beside the main one, each with its own browser, its own place
 * on the screen and its own z-order.
 *
 * <p>The main layer stays where it always was, in {@link WebSession} and {@link WebHudOverlay},
 * because a full-screen page parks it and gives it back. A named layer is simpler: it stays open
 * under a full-screen page and closes only when the server, or its own page, closes it.
 *
 * <p>Touched on the game's thread only, except {@link #byNativeId}, which the browser's message
 * thread calls, so the map is guarded.
 */
public final class HudLayers {

    /** Where a HUD page sits on screen. The main layer has one too, in {@link WebHudOverlay}. */
    static final class Frame {
        HudPlacement placement = HudPlacement.FULL;
        /** Opening order: of two layers at one z, the one opened later is drawn on top. */
        long order;
        boolean pageReady;
        int pixelWidth = -1;
        int pixelHeight = -1;
        /** The frame's rectangle in GUI units, as last laid out. */
        int x;
        int y;
        int width;
        int height;

        /** Works out the rectangle for the current window; sizes the browser to it when it changed. */
        void layout(Minecraft client, WebBrowser browser) {
            var window = client.getWindow();
            int guiWidth = window.getGuiScaledWidth();
            int guiHeight = window.getGuiScaledHeight();
            int scale = Math.max(1, (int) Math.round(window.getGuiScale()));
            // A page pixel is a CSS pixel: physical pixels over the content scale, which the
            // page zoom applies. In GUI units that is contentScale / guiScale.
            double pixel = WebViewLayout.contentScale() / scale;
            double[] r = placement.resolve(guiWidth, guiHeight, pixel);
            x = (int) Math.round(r[0]);
            y = (int) Math.round(r[1]);
            width = Math.max(1, Math.min(guiWidth - x, (int) Math.round(r[2])));
            height = Math.max(1, Math.min(guiHeight - y, (int) Math.round(r[3])));
            int[] size = WebViewLayout.browserSize(width, height, window.getGuiScale());
            if (browser != null && (size[0] != pixelWidth || size[1] != pixelHeight)) {
                browser.resize(size[0], size[1]);
                WebViewLayout.applyZoom(browser);
                pixelWidth = size[0];
                pixelHeight = size[1];
            }
        }

        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
        }

        void forgetSize() {
            pixelWidth = -1;
            pixelHeight = -1;
        }
    }

    static final class Layer {
        final String name;
        final WebBrowser browser;
        final Frame frame = new Frame();

        Layer(String name, WebBrowser browser) {
            this.name = name;
            this.browser = browser;
        }
    }

    private static final Map<String, Layer> LAYERS = new LinkedHashMap<>();
    private static long nextOrder;

    private HudLayers() {}

    /** A number for {@link Frame#order}; each call is later than the last. */
    static long nextOrder() {
        return ++nextOrder;
    }

    /**
     * What the server sent on {@code webgui:hud_layer}: opens {@code url} in the layer, or closes
     * it when {@code url} is empty. The main layer is handed to {@link WebHudOverlay}.
     */
    static void apply(Minecraft client, String rawName, String url, int z, String region) {
        String name = HudPlacement.layer(rawName);
        if (name == null) {
            WebGUIMod.LOGGER.warn("webgui: ignoring HUD layer with a bad name: {}", rawName);
            return;
        }
        HudPlacement placement = HudPlacement.fromWire(region, z);
        boolean close = url == null || url.isBlank();
        if (Protocol.MAIN_HUD_LAYER.equals(name)) {
            if (close) {
                WebHudOverlay.closeHud(client);
            } else {
                WebHudOverlay.applyServerOpen(client, url, placement);
            }
            return;
        }
        if (close) {
            close(name);
        } else {
            open(client, name, url, placement);
        }
    }

    private static void open(Minecraft client, String name, String url, HudPlacement placement) {
        Layer layer;
        synchronized (LAYERS) {
            layer = LAYERS.get(name);
        }
        if (layer != null) {
            layer.browser.loadURL(WebGUIAssetServer.resolve(url));
        } else {
            int max = WebGUIClientConfig.hudMaxLayers();
            if (count() >= max) {
                WebGUIMod.LOGGER.warn("webgui: not opening HUD layer {}: {} HUD pages are open, the most this client allows",
                        name, max);
                return;
            }
            WebBrowser browser = WebBrowser.create(WebGUIAssetServer.resolve(url), true,
                    WebviewScriptInject.bridgeSetup(WebGUIAssetServer.base(), true, name));
            layer = new Layer(name, browser);
            synchronized (LAYERS) {
                LAYERS.put(name, layer);
            }
        }
        layer.frame.placement = placement;
        layer.frame.order = nextOrder();
        layer.frame.forgetSize();
        layer.frame.layout(client, layer.browser);
        WebviewClientBridge.clearCache();
    }

    /** Closes a named layer; nothing when there is none by that name. */
    static void close(String name) {
        Layer layer;
        synchronized (LAYERS) {
            layer = LAYERS.remove(name);
        }
        if (layer == null) {
            return;
        }
        WebVanillaHud.clearHud(layer.browser.nativeId());
        PageHotkeys.forget(layer.browser.nativeId());
        layer.browser.close();
    }

    /** Closes every named layer: the player left the world. */
    static void closeAll() {
        List<String> names;
        synchronized (LAYERS) {
            names = new ArrayList<>(LAYERS.keySet());
        }
        names.forEach(HudLayers::close);
    }

    /** HUD pages open now, the main one included. */
    static int count() {
        synchronized (LAYERS) {
            return LAYERS.size() + (WebSession.hudBrowser() != null ? 1 : 0);
        }
    }

    static boolean isEmpty() {
        synchronized (LAYERS) {
            return LAYERS.isEmpty();
        }
    }

    /** The named layers, in no particular order. */
    static List<Layer> all() {
        synchronized (LAYERS) {
            return new ArrayList<>(LAYERS.values());
        }
    }

    /** Their browsers, for whatever goes to every open page. */
    static List<WebBrowser> browsers() {
        List<WebBrowser> out = new ArrayList<>();
        for (Layer layer : all()) {
            out.add(layer.browser);
        }
        return out;
    }

    static Layer byBrowser(WebBrowser browser) {
        if (browser == null) {
            return null;
        }
        for (Layer layer : all()) {
            if (layer.browser == browser) {
                return layer;
            }
        }
        return null;
    }

    /** The layer whose browser has this native id; any thread. */
    static Layer byNativeId(int id) {
        synchronized (LAYERS) {
            for (Layer layer : LAYERS.values()) {
                if (layer.browser.nativeId() == id) {
                    return layer;
                }
            }
        }
        return null;
    }

    /** Refreshes every named layer showing a page from the server's own files. */
    static boolean reloadBundled(String origin) {
        boolean any = false;
        for (Layer layer : all()) {
            String url = layer.browser.getURL();
            if (url != null && url.startsWith(origin)) {
                layer.browser.reload();
                any = true;
            }
        }
        return any;
    }
}
