package land.webgui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * The vanilla HUD elements a page has asked to hide, because it draws its own.
 *
 * <p>A page's choice holds only while that page is on screen: the HUD page's while the HUD
 * is shown, the GUI's while the GUI is open. Each starts empty when its page loads, so a
 * page that closes, navigates away or reloads gives the elements back, and the player is
 * never left without a hotbar because of a page that is no longer there.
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

    private static volatile Set<Element> fromHud = EnumSet.noneOf(Element.class);
    private static volatile Set<Element> fromGui = EnumSet.noneOf(Element.class);

    private WebVanillaHud() {
    }

    /** Whether the game should leave this element out. Called while drawing the HUD. */
    public static boolean hidden(Element element) {
        return switch (WebSession.mode()) {
            case HUD_OVERLAY -> WebHudOverlay.isHudVisible() && fromHud.contains(element);
            case GUI_SCREEN -> fromGui.contains(element);
            case NONE -> false;
        };
    }

    /**
     * Replaces what one page hides with the elements named in {@code names}; an empty list
     * shows everything again. Unknown names are ignored.
     */
    static void set(boolean hud, JsonArray names) {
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
        if (hud) {
            fromHud = next;
        } else {
            fromGui = next;
        }
    }

    /** The HUD page closed or loaded a new document. */
    static void clearHud() {
        fromHud = EnumSet.noneOf(Element.class);
    }

    /** The GUI closed or loaded a new document. */
    static void clearGui() {
        fromGui = EnumSet.noneOf(Element.class);
    }
}
