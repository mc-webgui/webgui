package land.webgui.protocol;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Where a HUD layer sits: a region of the screen and a z-order.
 *
 * <p>The region is written {@code x y width height}. Each value is in page pixels, the CSS
 * pixels a full-screen HUD page has, or a percentage of the screen with {@code %}. A negative
 * {@code x} or {@code y} counts from the right or bottom edge instead, so {@code -8 8 200 120}
 * is a 200 by 120 box 8 pixels in from the top right corner. The empty region is the whole
 * screen. A fifth value, when a command gives one, is the z-order: higher layers are drawn over
 * lower ones.
 */
public record HudPlacement(Value x, Value y, Value width, Value height, int z) {

    /** One coordinate or size: an amount, in pixels or percent, counted from the far edge or not. */
    public record Value(double amount, boolean percent, boolean fromEnd) {

        /** In {@code screen}'s units; {@code pixel} is how many of them one page pixel is. */
        double resolve(double screen, double pixel) {
            return percent ? screen * amount / 100.0 : amount * pixel;
        }

        @Override
        public String toString() {
            String n = amount == Math.rint(amount) ? Long.toString((long) amount) : Double.toString(amount);
            return (fromEnd ? "-" : "") + n + (percent ? "%" : "");
        }
    }

    private static final Value ZERO = new Value(0, false, false);
    private static final Value ALL = new Value(100, true, false);

    /** The whole screen, at z 0. */
    public static final HudPlacement FULL = new HudPlacement(ZERO, ZERO, ALL, ALL, 0);

    private static final Pattern LAYER = Pattern.compile("[a-z0-9_.-]{1," + Protocol.MAX_HUD_LAYER_LENGTH + "}");
    private static final Pattern NUMBER = Pattern.compile("-?(\\d{1,5}(\\.\\d{1,3})?)%?");

    /** Whether {@code name} may name a layer: 1 to 32 of {@code a-z 0-9 _ . -}. */
    public static boolean validLayer(String name) {
        return name != null && LAYER.matcher(name).matches();
    }

    /** {@code name} as a layer name, lower case and trimmed; null when it cannot be one. */
    public static String layer(String name) {
        if (name == null) {
            return null;
        }
        String n = name.trim().toLowerCase(Locale.ROOT);
        return validLayer(n) ? n : null;
    }

    /** Whether this is the whole screen, whatever the z. */
    public boolean full() {
        return x.equals(ZERO) && y.equals(ZERO) && width.equals(ALL) && height.equals(ALL);
    }

    /** The region as it travels, {@code x y width height}; empty for the whole screen. */
    public String region() {
        return full() ? "" : x + " " + y + " " + width + " " + height;
    }

    /** The same region at another z. */
    public HudPlacement withZ(int newZ) {
        return new HudPlacement(x, y, width, height, newZ);
    }

    /**
     * Reads {@code x y width height}, and a fifth value, the z-order, when {@code allowZ}. Blank
     * is the whole screen at z 0. Null when it is not one: a value that is no number, a negative
     * or zero size, a percentage over 100, or the wrong count.
     */
    public static HudPlacement parse(String spec, boolean allowZ) {
        if (spec == null || spec.isBlank()) {
            return FULL;
        }
        String[] parts = spec.trim().split("\\s+");
        if (parts.length == 1 && allowZ) {
            Integer z = integer(parts[0]);
            return z == null ? null : FULL.withZ(z);
        }
        if (parts.length != 4 && !(allowZ && parts.length == 5)) {
            return null;
        }
        Value x = value(parts[0], true);
        Value y = value(parts[1], true);
        Value w = value(parts[2], false);
        Value h = value(parts[3], false);
        if (x == null || y == null || w == null || h == null || w.amount() <= 0 || h.amount() <= 0) {
            return null;
        }
        int z = 0;
        if (parts.length == 5) {
            Integer parsed = integer(parts[4]);
            if (parsed == null) {
                return null;
            }
            z = parsed;
        }
        return new HudPlacement(x, y, w, h, z);
    }

    /** The region a payload carries, at {@code z}; the whole screen when it cannot be read. */
    public static HudPlacement fromWire(String region, int z) {
        HudPlacement parsed = parse(region, false);
        return (parsed == null ? FULL : parsed).withZ(z);
    }

    private static Value value(String text, boolean mayCountFromEnd) {
        if (!NUMBER.matcher(text).matches()) {
            return null;
        }
        boolean fromEnd = text.startsWith("-");
        if (fromEnd && !mayCountFromEnd) {
            return null;
        }
        boolean percent = text.endsWith("%");
        String digits = text.substring(fromEnd ? 1 : 0, text.length() - (percent ? 1 : 0));
        double amount = Double.parseDouble(digits);
        if (percent && amount > 100) {
            return null;
        }
        return new Value(amount, percent, fromEnd);
    }

    private static Integer integer(String text) {
        try {
            int z = Integer.parseInt(text);
            return Math.abs(z) <= 1000 ? z : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The region on a screen {@code screenWidth} by {@code screenHeight}, as {@code {x, y, width,
     * height}} in the same units, kept inside the screen. {@code pixel} is how many of those units
     * one page pixel is.
     */
    public double[] resolve(double screenWidth, double screenHeight, double pixel) {
        double w = Math.min(screenWidth, Math.max(0, width.resolve(screenWidth, pixel)));
        double h = Math.min(screenHeight, Math.max(0, height.resolve(screenHeight, pixel)));
        double left = x.resolve(screenWidth, pixel);
        double top = y.resolve(screenHeight, pixel);
        if (x.fromEnd()) {
            left = screenWidth - left - w;
        }
        if (y.fromEnd()) {
            top = screenHeight - top - h;
        }
        left = Math.max(0, Math.min(screenWidth - w, left));
        top = Math.max(0, Math.min(screenHeight - h, top));
        return new double[] {left, top, w, h};
    }
}
