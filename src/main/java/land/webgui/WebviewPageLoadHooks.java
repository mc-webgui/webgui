package land.webgui;

import land.webgui.browser.WebBrowser;
import net.minecraft.client.Minecraft;

public final class WebviewPageLoadHooks {
    private WebviewPageLoadHooks() {}

    public static void register() {
        // Attached to every browser as it opens, rather than to the engine once: java-cef
        // keeps a single load handler per client and the engine's own is in that slot.
        WebBrowser.addListener(new WebBrowser.Listener() {

            @Override
            public void onLoadStart(WebBrowser browser, String url) {
                // Whatever keys the page that was here registered went with it.
                PageHotkeys.onLoadStart(browser);

                HudLayers.Layer layer = HudLayers.byBrowser(browser);
                if (layer != null) {
                    WebGUIDevTools.attachOnce(browser);
                    WebGUIBrowserTuning.applyOnce(browser);
                    injectBridgeScript(browser);
                    WebVanillaHud.clearHud(browser.nativeId());
                    layer.frame.pageReady = false;
                    return;
                }

                WebBrowser active = WebSession.browser();
                if (active == null || browser != active) return;

                // Here rather than where the browser is created: the protocol needs a
                // browser that exists natively, and the first load is the earliest point
                // where that is certainly true.
                WebGUIDevTools.attachOnce(active);
                WebGUIBrowserTuning.applyOnce(active);

                // A fallback now. The bridge is set up front, to run before each
                // document's own scripts (see WebBrowser.create); this message reaches the
                // renderer only after a small local page has already run its inline
                // scripts, which is why that was needed. It stays for a browser where the
                // up-front setup failed, and it is injected again at load end; the script
                // is idempotent, and a page that replaces its own document would otherwise
                // lose the bridge.
                injectBridgeScript(active);

                // A new document starts with every vanilla element shown; it hides what it
                // draws itself once its scripts run.
                if (WebSession.mode() == WebSession.Mode.HUD_OVERLAY) {
                    WebVanillaHud.clearHud(active.nativeId());
                    WebHudOverlay.onHudBrowserLoadStart(active);
                } else if (WebSession.mode() == WebSession.Mode.GUI_SCREEN) {
                    WebVanillaHud.clearGui();
                    WebViewScreen.onGuiBrowserLoadStart(active);
                }
            }

            @Override
            public void onLoadEnd(WebBrowser browser, String url, int httpStatusCode) {
                HudLayers.Layer layer = HudLayers.byBrowser(browser);
                if (layer != null) {
                    injectBridgeScript(browser);
                    WebViewLayout.applyZoom(browser);
                    layer.frame.pageReady = true;
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) {
                        mc.execute(() -> WebviewClientBridge.pushAfterDocumentLoad(mc));
                    }
                    return;
                }

                WebBrowser active = WebSession.browser();
                if (active == null || browser != active) return;

                injectBridgeScript(active);

                Minecraft mc = Minecraft.getInstance();
                if (mc != null) {
                    mc.execute(() -> WebviewClientBridge.pushAfterDocumentLoad(mc));
                }

                // The death payload lands while this page is still being created, so
                // an immediate emit would arrive before any listener exists. Replay it
                // now that the document is up.
                String death = WebGUIDeathScreen.info();
                if (death != null && WebGUIDeathScreen.active()) {
                    WebviewClientEmit.dispatchDeath(death);
                }

                if (WebSession.mode() == WebSession.Mode.HUD_OVERLAY) {
                    WebHudOverlay.onHudBrowserLoadFinished(active);
                } else if (WebSession.mode() == WebSession.Mode.GUI_SCREEN) {
                    WebViewScreen.onGuiBrowserLoadFinished(active);
                }
            }

            @Override
            public void onLoadFailed(WebBrowser browser, String failedUrl, int errorCode,
                                     String errorText) {
                HudLayers.Layer layer = HudLayers.byBrowser(browser);
                if (layer != null) {
                    // Drawn anyway, as the main HUD is: an error page says more than nothing.
                    layer.frame.pageReady = true;
                    return;
                }

                WebBrowser active = WebSession.browser();
                if (active == null || browser != active) return;

                // A death page that will not load would otherwise leave the player
                // staring at nothing with no way to respawn, so let Escape out.
                if (WebGUIDeathScreen.active()) {
                    WebGUIDeathScreen.setLoadFailed(true);
                    WebGUIMod.LOGGER.warn("webgui: death page failed to load ({}): {} — Escape will respawn instead",
                            errorText, failedUrl);
                }

                if (WebSession.mode() == WebSession.Mode.HUD_OVERLAY) {
                    WebHudOverlay.onHudBrowserLoadFinished(active);
                } else if (WebSession.mode() == WebSession.Mode.GUI_SCREEN) {
                    WebViewScreen.onGuiBrowserLoadFinished(active);
                }
            }
        });
    }

    private static void injectBridgeScript(WebBrowser browser) {
        try {
            String url = browser.getURL();
            String layer = WebSession.hudLayerOf(browser);
            browser.executeJavaScript(WebviewScriptInject.bridgeSetup(WebGUIAssetServer.base(), layer != null, layer),
                    url != null ? url : "", 0);
        } catch (Throwable t) {
            WebGUIMod.LOGGER.debug("webgui bridge inject: {}", t.toString());
        }
    }
}
