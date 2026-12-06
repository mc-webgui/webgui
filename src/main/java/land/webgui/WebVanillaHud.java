package land.webgui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * The vanilla HUD elements a page has asked to hide, because it draws its own.
 *
 * <p>A page's choice holds only while that page is on screen: a HUD page's while it is
 * shown, the GUI's while the GUI is open. With several HUD layers, an element is hidden when
 * any of them hides it. Each starts empty when its page loads, so a page that closes,
 * navigates away or reloads gives the elements back, and the player is never left without a
 * hotbar because of a page that is no longer there.
 */
public final class WebVanillaHud {

    public enum Element {
        /** The nine slots and the offhand slot. */
        HOTBAR,
        /** Hearts, armor, food and air. */
        HEALTH,
        EFFECTS,
        CROSSHAIR,
        BOSSBAR,
        SIDEBAR,
        TITLE,
        ACTIONBAR
    }

    /** By the native id of the HUD page's browser. */
    private static final java.util.Map<Integer, Set<Element>> fromHud = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile Set<Element> fromGui = EnumSet.noneOf(Element.class);

    private WebVanillaHud() {
    }

    /** Whether the game should leave this element out. Called while drawing the HUD. */
    public static boolean hidden(Element element) {
        if (WebSession.mode() == WebSession.Mode.GUI_SCREEN) {
            return fromGui.contains(element);
        }
        if (fromHud.isEmpty()) {
            return false;
        }
        var main = WebSession.hudBrowser();
        if (main != null && WebHudOverlay.isHudVisible() && hides(main.nativeId(), element)) {
            return true;
        }
        for (HudLayers.Layer layer : HudLayers.all()) {
            if (hides(layer.browser.nativeId(), element)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hides(int browser, Element element) {
        Set<Element> set = fromHud.get(browser);
        return set != null && set.contains(element);
    }

    /**
     * Replaces what one page hides with the elements named in {@code names}; an empty list
     * shows everything again. Unknown names are ignored, and so is a page that is neither the
     * open GUI nor a HUD layer.
     *
     * @param browser the native id of the page's browser
     */
    static void set(int browser, JsonArray names) {
        Set<Element> next = EnumSet.noneOf(Element.class);
        if (names != null) {
            for (JsonElement name : names) {
                if (!name.isJsonPrimitive()) {
                    continue;
                }
                try {
                    next.add(Element.valueOf(name.getAsString().trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException unknown) {
                    WebGUIMod.LOGGER.debug("webgui: unknown vanilla HUD element {}", name);
                }
            }
        }
        var gui = WebSession.mode() == WebSession.Mode.GUI_SCREEN ? WebSession.browser() : null;
        if (gui != null && gui.nativeId() == browser) {
            fromGui = next;
            return;
        }
        var main = WebSession.hudBrowser();
        if ((main != null && main.nativeId() == browser) || HudLayers.byNativeId(browser) != null) {
            fromHud.put(browser, next);
        }
    }

    /** A HUD page closed or loaded a new document. */
    static void clearHud(int browser) {
        fromHud.remove(browser);
    }

    /** The GUI closed or loaded a new document. */
    static void clearGui() {
        fromGui = EnumSet.noneOf(Element.class);
    }
}
