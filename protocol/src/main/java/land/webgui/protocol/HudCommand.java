package land.webgui.protocol;

import java.util.Arrays;

/**
 * What follows the targets in {@code /webgui hud}, read the same way on the mod and on Paper:
 * {@code <url> [layer] [x y width height [z]]}. The URL may be in quotes; it is the first word
 * otherwise. Without a layer the page goes to the main one, over the whole screen.
 */
public record HudCommand(String url, String layer, HudPlacement placement) {

    /** The usage line, for a command's error. */
    public static final String USAGE = "<url> [layer] [x y width height [z]]";

    /**
     * Reads the text after the targets.
     *
     * @throws IllegalArgumentException with a message for the player when it cannot be read
     */
    public static HudCommand parse(String text) {
        String rest = text == null ? "" : text.strip();
        String url;
        String tail;
        if (rest.startsWith("\"") && rest.indexOf('"', 1) > 0) {
            int close = rest.indexOf('"', 1);
            url = rest.substring(1, close).strip();
            tail = rest.substring(close + 1).strip();
        } else {
            int space = indexOfSpace(rest);
            url = space < 0 ? rest : rest.substring(0, space);
            tail = space < 0 ? "" : rest.substring(space + 1).strip();
        }
        if (url.isEmpty()) {
            throw new IllegalArgumentException("Give a URL: " + USAGE);
        }
        if (tail.isEmpty()) {
            return new HudCommand(url, Protocol.MAIN_HUD_LAYER, HudPlacement.FULL);
        }
        String[] words = tail.split("\\s+");
        String layer = HudPlacement.layer(words[0]);
        if (layer == null) {
            throw new IllegalArgumentException("Not a layer name: " + words[0]
                    + ". A layer is 1 to 32 of a-z, 0-9, _ . and -");
        }
        String region = String.join(" ", Arrays.copyOfRange(words, 1, words.length));
        HudPlacement placement = HudPlacement.parse(region, true);
        if (placement == null) {
            throw new IllegalArgumentException("Not a region: " + region
                    + ". Write x y width height [z], in page pixels or with %, a negative x or y from the right or bottom");
        }
        return new HudCommand(url, layer, placement);
    }

    private static int indexOfSpace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    /** {@code /webgui hud <targets> close [layer]}: the layer to close, {@code main} without one; null for a bad name. */
    public static String closeLayer(String text) {
        String t = text == null ? "" : text.strip();
        return t.isEmpty() ? Protocol.MAIN_HUD_LAYER : HudPlacement.layer(t);
    }
}
