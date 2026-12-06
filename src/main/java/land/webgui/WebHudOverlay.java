package land.webgui;

import land.webgui.compat.Mc;
import land.webgui.browser.WebBrowser;
//? if fabric {
//? if >=26 {
/*import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
*///? } else {
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
//? }
import net.minecraft.client.Minecraft;
//? if >=26 {
/*// GuiGraphics is gone from the HUD path in 26: the game extracts render state first.
*///? } else {
import net.minecraft.client.gui.GuiGraphics;
//? }
//? if >=1.20.5 {
import net.minecraft.client.DeltaTracker;
//? }
//? if >=1.21.5 {
import net.minecraft.resources.Identifier;
//? }
//? if >=26 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///? }
import net.minecraft.network.chat.Component;
//? } else {
/*import net.minecraft.client.Minecraft;
//? if >=1.21.5 {
import net.minecraft.resources.Identifier;
//? }
//? if >=26 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//? } else {
import net.minecraft.client.gui.GuiGraphics;
//? }
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;*/
//? }

public final class WebHudOverlay {
    private static boolean hudVisible;
    private static boolean hudPageReady;
    private static boolean hudInteractive;
    /** Where the main layer sits; the whole screen unless the server placed it. */
    private static final HudLayers.Frame MAIN = new HudLayers.Frame();
    private static boolean cursorUnlockedForWebHud;
    private static boolean restoreHudAfterGuiClose;
    /** The HUD page under the mouse while the HUD has it, the one whose cursor shows. */
    private static volatile WebBrowser hovered;

    /** A HUD page on screen, with where it is. */
    public record Target(WebBrowser browser, HudLayers.Frame frame) {}

    private WebHudOverlay() {}

    /** Whether the main HUD layer is shown. */
    public static boolean isHudVisible() {
        return hudVisible;
    }

    /** Whether any HUD page is shown: the main layer, or a named one. */
    public static boolean anyVisible() {
        return hudVisible || !HudLayers.isEmpty();
    }

    /** Whether {@code browser} is the HUD page under the mouse, the one that may set the cursor. */
    public static boolean ownsCursor(WebBrowser browser) {
        return hudInteractive && browser != null && browser == hovered;
    }

    public static boolean isHudInteractive() {
        return hudInteractive;
    }

    public static void setHudInteractive(boolean value) {
        hudInteractive = value;
    }

    public static boolean shouldDeliverHudBrowserInput(Minecraft client) {
        if (client == null || !WebBrowser.ready()) {
            return false;
        }
        return hudInteractive && Mc.screen(client) == null && anyVisible();
    }

    public static boolean shouldForwardHudArrowKeys(Minecraft client) {
        if (client == null || !WebBrowser.ready()) {
            return false;
        }
        boolean hasGui2 = Mc.screen(client) != null;
        if (!hudVisible || hasGui2) {
            return false;
        }
        if (hudInteractive) {
            return false;
        }
        if (WebSession.mode() != WebSession.Mode.HUD_OVERLAY) {
            return false;
        }
        return WebSession.browser() != null;
    }

    public static boolean shouldBlockVanillaWorldInteractions(Minecraft client) {
        if (client == null || Mc.screen(client) != null) {
            return false;
        }
        if (!anyVisible() || !hudInteractive) {
            return false;
        }
        return client.level != null;
    }

    public static void tickCursor(Minecraft client) {
        if (Mc.screen(client) != null) {
            return;
        }
        if (!anyVisible()) {
            // The last HUD page closed while it had the mouse: nothing is left to hold it.
            hudInteractive = false;
            hovered = null;
            if (cursorUnlockedForWebHud) {
                client.mouseHandler.grabMouse();
                cursorUnlockedForWebHud = false;
            }
            return;
        }
        if (hudInteractive) {
            client.mouseHandler.releaseMouse();
            cursorUnlockedForWebHud = true;
            return;
        }
        if (cursorUnlockedForWebHud) {
            client.mouseHandler.grabMouse();
            cursorUnlockedForWebHud = false;
        }
    }

    public static void applyServerOpen(Minecraft client, String url) {
        applyServerOpen(client, url, land.webgui.protocol.HudPlacement.FULL);
    }

    /** Opens the main layer where {@code placement} puts it. */
    static void applyServerOpen(Minecraft client, String url, land.webgui.protocol.HudPlacement placement) {
        String u = url == null || url.isBlank() ? StartUrls.primary() : url;
        if (Mc.screen(client) != null) {
            Mc.openScreen(client, null);
        }
        restoreHudAfterGuiClose = false;
        hudVisible = true;
        hudPageReady = false;
        hudInteractive = false;
        MAIN.placement = placement;
        MAIN.order = HudLayers.nextOrder();
        MAIN.forgetSize();
        WebSession.openForHud(u);
        resizeBrowser(client);
    }

    /** Closes the main layer, as its own page's closeGui() does. */
    static void closeHud(Minecraft client) {
        hudVisible = false;
        hudPageReady = false;
        WebSession.closeHudOnly();
        MAIN.forgetSize();
        MAIN.placement = land.webgui.protocol.HudPlacement.FULL;
        if (!anyVisible()) {
            hudInteractive = false;
            if (cursorUnlockedForWebHud) {
                client.mouseHandler.grabMouse();
                cursorUnlockedForWebHud = false;
            }
        }
    }

    public static void toggleHud(Minecraft client) {
        if (Mc.screen(client) instanceof WebViewScreen) {
            return;
        }
        if (!WebBrowser.ready()) {
            notifyMcefMissing(client);
            return;
        }
        if (hudVisible) {
            closeHud(client);
        } else {
            hudVisible = true;
            hudPageReady = false;
            hudInteractive = false;
            MAIN.placement = land.webgui.protocol.HudPlacement.FULL;
            MAIN.order = HudLayers.nextOrder();
            MAIN.forgetSize();
            WebSession.openForHud(StartUrls.primary());
            resizeBrowser(client);
        }
    }

    public static void toggleInteractive(Minecraft client) {
        if (!WebBrowser.ready()) {
            return;
        }
        if (!anyVisible() || Mc.screen(client) != null) {
            return;
        }
        hudInteractive = !hudInteractive;
        if (hudInteractive) {
            client.mouseHandler.releaseMouse();
            cursorUnlockedForWebHud = true;
        } else if (cursorUnlockedForWebHud) {
            client.mouseHandler.grabMouse();
            cursorUnlockedForWebHud = false;
        }
    }

    public static boolean isHudPageReady() {
        return hudPageReady;
    }

    /**
     * Clears all HUD overlay state. Called when leaving a world (disconnect / exit to title)
     * so a server-opened HUD does not linger on the main menu. The owning browser is closed
     * separately via {@link WebSession#dispose()}.
     */
    public static void reset() {
        hudVisible = false;
        hudPageReady = false;
        hudInteractive = false;
        restoreHudAfterGuiClose = false;
        cursorUnlockedForWebHud = false;
        hovered = null;
        MAIN.forgetSize();
        MAIN.placement = land.webgui.protocol.HudPlacement.FULL;
    }

    public static void onGuiOpened() {
        // Only decided when a gui is opening over the hud. A gui replacing another gui
        // runs this too, and by then the mode is already GUI_SCREEN, so recomputing it
        // here answered "there is no hud to put back" and threw the parked one away.
        if (WebSession.mode() == WebSession.Mode.HUD_OVERLAY) {
            restoreHudAfterGuiClose = hudVisible;
        }
        hudInteractive = false;
        hovered = null;
        MAIN.forgetSize();
        Minecraft c = Minecraft.getInstance();
        if (cursorUnlockedForWebHud && c != null) {
            c.mouseHandler.grabMouse();
            cursorUnlockedForWebHud = false;
        }
    }

    public static void onGuiClosed(Minecraft client) {
        if (!restoreHudAfterGuiClose) {
            return;
        }
        restoreHudAfterGuiClose = false;
        if (WebSession.mode() == WebSession.Mode.HUD_OVERLAY && WebSession.browser() != null) {
            hudVisible = true;
            hudInteractive = false;
            MAIN.forgetSize();
            resizeBrowser(client);
        }
    }

    static void onHudBrowserLoadStart(WebBrowser browser) {
        if (browser == null) {
            return;
        }
        if (WebSession.mode() == WebSession.Mode.HUD_OVERLAY && browser == WebSession.browser()) {
            hudPageReady = false;
        }
    }

    static void onHudBrowserLoadFinished(WebBrowser browser) {
        if (browser == null) {
            return;
        }
        if (WebSession.mode() == WebSession.Mode.HUD_OVERLAY && browser == WebSession.browser()) {
            hudPageReady = true;
            WebViewLayout.applyZoom(browser);
        }
    }

    //? if fabric {
    //? if >=26 {
    /*public static void register() {
        // Not an event any more: 26 keeps an ordered list of HUD elements, and a mod adds
        // one rather than hooking the whole HUD being drawn. Last, so the page sits over
        // the game's own bars rather than under them.
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(WebGUIMod.MOD_ID, "page"),
                WebHudOverlay::onHudRender);
    }
    *///? } else {
    public static void register() {
        HudRenderCallback.EVENT.register(WebHudOverlay::onHudRender);
    }
    //? }
    //? } else {
    /*public static void register() {
        NeoForge.EVENT_BUS.addListener(WebHudOverlay::onHudRender);
    }*/
    //? }

    //? if fabric {
    //? if >26.3 {
    /*private static void onHudRender(GuiGraphicsExtractor context) {
    *///? } else if >=26 {
    /*private static void onHudRender(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
    *///? } else {
    //? if >=1.20.5 {
    private static void onHudRender(GuiGraphics context, DeltaTracker tickCounter) {
    //? } else {
    /*private static void onHudRender(GuiGraphics context, float tickDelta) {*/
    //? }
    //? }
    //? } else {
    /*//? if >=1.20.5 {
    private static void onHudRender(RenderGuiEvent.Post event) {
        //? if >=26 {
        GuiGraphicsExtractor context = event.getGuiGraphics();
        //? } else {
        GuiGraphics context = event.getGuiGraphics();
        //? }
    //? } else {
    private static void onHudRender(RenderGuiEvent.Post event) {
        GuiGraphics context = event.getGuiGraphics();
    //? }*/
    //? }
        Minecraft client = Minecraft.getInstance();
        for (Target target : visible(client)) {
            WebBrowser browser = target.browser();
            HudLayers.Frame frame = target.frame();
            if (!frame.pageReady || !browser.isTextureReady()) {
                continue;
            }
            //? if >=1.21.5 {
            net.minecraft.resources.Identifier tex = browser.getTextureIdentifier();
            //? } else {
            /*net.minecraft.resources.ResourceLocation tex = browser.getTextureIdentifier();
            *///? }
            if (tex == null) {
                continue;
            }
            //? if >=1.21.5 {
            context.blit(land.webgui.compat.Pipelines.GUI_TEXTURED, tex, frame.x, frame.y, 0f, 0f,
                    frame.width, frame.height, frame.width, frame.height);
            //? } else {
            /*context.blit(tex, frame.x, frame.y, 0f, 0f, frame.width, frame.height, frame.width, frame.height);
            *///? }
            // Only while the HUD holds the mouse, or a player looking around gets the page's cursor.
            //? if >26.2 {
            /*if (hudInteractive && browser == hovered) {
                browser.requestCursor(context);
            }
            *///? }
        }
    }

    /**
     * The HUD pages on screen, laid out for the current window, bottom first: by z, and by
     * opening order within one z. The main layer only while it is shown.
     */
    static java.util.List<Target> visible(Minecraft client) {
        java.util.List<Target> out = new java.util.ArrayList<>();
        WebBrowser main = WebSession.hudBrowser();
        if (hudVisible && main != null) {
            MAIN.pageReady = hudPageReady;
            MAIN.layout(client, main);
            out.add(new Target(main, MAIN));
        }
        for (HudLayers.Layer layer : HudLayers.all()) {
            layer.frame.layout(client, layer.browser);
            out.add(new Target(layer.browser, layer.frame));
        }
        out.sort(java.util.Comparator.comparingInt((Target t) -> t.frame().placement.z())
                .thenComparingLong(t -> t.frame().order));
        return out;
    }

    /**
     * The topmost HUD page under the mouse, in GUI units, that can take input: the main layer
     * only while it is the session's page rather than parked behind a full-screen one. Null when
     * there is none. Remembers it as the one whose cursor shows.
     */
    public static Target targetAt(double mouseX, double mouseY, Minecraft client) {
        java.util.List<Target> all = visible(client);
        for (int i = all.size() - 1; i >= 0; i--) {
            Target t = all.get(i);
            if (t.frame() == MAIN && WebSession.mode() != WebSession.Mode.HUD_OVERLAY) {
                continue;
            }
            if (t.frame().contains(mouseX, mouseY)) {
                hovered = t.browser();
                return t;
            }
        }
        hovered = null;
        return null;
    }

    /** A point in GUI units, in the target's browser pixels. */
    public static int localX(Target target, double mouseX, Minecraft client) {
        return (int) Math.round((mouseX - target.frame().x) * guiScale(client));
    }

    public static int localY(Target target, double mouseY, Minecraft client) {
        return (int) Math.round((mouseY - target.frame().y) * guiScale(client));
    }

    private static int guiScale(Minecraft client) {
        return Math.max(1, (int) Math.round(client.getWindow().getGuiScale()));
    }

    static void resizeBrowser(Minecraft client) {
        WebBrowser browser = WebSession.hudBrowser();
        if (browser == null) {
            return;
        }
        MAIN.layout(client, browser);
    }

    private static void notifyMcefMissing(Minecraft client) {
        if (client.player != null) {
            //? if >=26 {
            /*client.player.sendSystemMessage(
                    Component.translatable("message.webgui.mcef_not_ready"));
            *///? } else {
            client.player.displayClientMessage(
                    Component.translatable("message.webgui.mcef_not_ready"), false);
            //? }
        }
    }
}
