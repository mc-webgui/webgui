package land.webgui.paper;

/** Compares WebGUI version numbers: {@code major.minor.patch}, with a pre-release below its release. */
final class Versions {

    private Versions() {
    }

    /** {@code v2.3.0+paper} to {@code 2.3.0}. */
    static String strip(String version) {
        String v = version == null ? "" : version.trim().replaceFirst("^[vV]", "");
        int plus = v.indexOf('+');
        return plus >= 0 ? v.substring(0, plus) : v;
    }

    /** Negative, zero or positive as {@code a} is older than, the same as, or newer than {@code b}. Unparseable sorts lowest. */
    static int compare(String a, String b) {
        int[] x = numbers(a);
        int[] y = numbers(b);
        if (x == null || y == null) {
            return x == null ? (y == null ? 0 : -1) : 1;
        }
        for (int i = 0; i < 3; i++) {
            if (x[i] != y[i]) {
                return Integer.compare(x[i], y[i]);
            }
        }
        boolean preA = strip(a).contains("-");
        boolean preB = strip(b).contains("-");
        if (preA != preB) {
            return preA ? -1 : 1;
        }
        return preA ? strip(a).compareTo(strip(b)) : 0;
    }

    private static int[] numbers(String version) {
        String core = strip(version);
        int dash = core.indexOf('-');
        if (dash >= 0) {
            core = core.substring(0, dash);
        }
        String[] parts = core.split("\\.");
        if (parts.length == 0 || parts.length > 3) {
            return null;
        }
        int[] out = new int[3];
        try {
            for (int i = 0; i < parts.length; i++) {
                out[i] = Integer.parseInt(parts[i]);
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return out;
    }
}
