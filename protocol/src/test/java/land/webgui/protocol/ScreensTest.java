package land.webgui.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a server sends a client about screens, and what it refuses to put in the world. */
class ScreensTest {

    private static Screens.Screen screen(String url) {
        return new Screens.Screen("lobby", "minecraft:overworld", 10.5, 64, -3.25, 90f, 0f, 3.2, 1.8, url, 128, false);
    }

    @Test
    void writesEveryFieldAsJson() {
        assertEquals("{\"id\":\"lobby\",\"world\":\"minecraft:overworld\",\"x\":10.5,\"y\":64,\"z\":-3.25,"
                        + "\"yaw\":90,\"pitch\":0,\"width\":3.2,\"height\":1.8,\"url\":\"webgui://board.html\","
                        + "\"resolution\":128,\"transparent\":false,\"interactive\":true}",
                screen("webgui://board.html").toJson());
    }

    @Test
    void aScreenIsInteractiveUnlessToldOtherwise() {
        Screens.Screen s = screen("https://x.test/board");
        assertTrue(s.interactive());
        Screens.Screen banner = s.withInteractive(false);
        assertFalse(banner.interactive());
        assertTrue(banner.toJson().endsWith(",\"transparent\":false,\"interactive\":false}"), banner.toJson());
        assertEquals(s, banner.withInteractive(true));
    }

    @Test
    void aFreshAddressKeepsEveryOtherField() {
        Screens.Screen banner = new Screens.Screen("ad", "minecraft:overworld", 1, 2, 3, 0f, 0f, 4, 2,
                "https://x.test/ad", 64, true, false);
        Screens.Screen signed = banner.withUrl("https://x.test/ad?token=a");
        assertEquals("https://x.test/ad?token=a", signed.url());
        assertEquals(64, signed.resolution());
        assertTrue(signed.transparent());
        assertFalse(signed.interactive());
        assertTrue(Screens.put(banner, signed.url()).contains("\"interactive\":false"));
    }

    @Test
    void escapesWhatWouldBreakTheJsonOrTheScriptAroundIt() {
        String json = screen("https://x.test/?q=\"a\"\\b\u2028").toJson();
        assertTrue(json.contains("\"url\":\"https://x.test/?q=\\\"a\\\"\\\\b\\u2028\""), json);
    }

    @Test
    void refusesWhatCannotBeAScreen() {
        assertThrows(IllegalArgumentException.class, () ->
                new Screens.Screen("Has Spaces", "minecraft:overworld", 0, 0, 0, 0, 0, 1, 1, "https://x", 128, false));
        assertThrows(IllegalArgumentException.class, () ->
                new Screens.Screen("ok", "minecraft:overworld", 0, 0, 0, 0, 0, 100, 1, "https://x", 128, false));
        assertThrows(IllegalArgumentException.class, () ->
                new Screens.Screen("ok", "minecraft:overworld", Double.NaN, 0, 0, 0, 0, 1, 1, "https://x", 128, false));
        assertThrows(IllegalArgumentException.class, () ->
                new Screens.Screen("ok", "minecraft:overworld", 0, 0, 0, 0, 0, 1, 1, " ", 128, false));
    }

    @Test
    void bringsAnglesAndResolutionIntoRange() {
        Screens.Screen s = new Screens.Screen("ok", "w", 0, 0, 0, 270f, 120f, 1, 1, "https://x", 9999, false);
        assertEquals(-90f, s.yaw());
        assertEquals(90f, s.pitch());
        assertEquals(Screens.MAX_RESOLUTION, s.resolution());
    }

    @Test
    void namesTheSixFacings() {
        assertArrayEquals(new float[] {0f, 0f}, Screens.facing("south"));
        assertArrayEquals(new float[] {90f, 0f}, Screens.facing("WEST"));
        assertArrayEquals(new float[] {0f, -90f}, Screens.facing("up"));
        assertNull(Screens.facing("sideways"));
    }

    @Test
    void sameKeyForTheSamePageWhateverTheToken() {
        Screens.Screen s = screen("https://x.test/board");
        String first = Screens.put(s, "https://x.test/board?token=a");
        String second = Screens.put(s, "https://x.test/board?token=b");
        assertEquals(page(first), page(second));
        assertTrue(second.contains("\"url\":\"https://x.test/board?token=b\""));
        assertNotEquals(page(first), page(Screens.put(screen("https://x.test/other"), "https://x.test/other")));
    }

    @Test
    void emitCarriesDataAsIs() {
        assertEquals("{\"op\":\"emit\",\"id\":\"lobby\",\"event\":\"ping\",\"data\":{\"n\":1}}",
                Screens.emit("lobby", "ping", "{\"n\":1}"));
        assertEquals("{\"op\":\"emit\",\"id\":\"lobby\",\"event\":\"ping\",\"data\":null}",
                Screens.emit("lobby", "ping", null));
    }

    private static String page(String put) {
        int start = put.indexOf("\"page\":\"") + 8;
        return put.substring(start, put.indexOf('"', start));
    }
}
