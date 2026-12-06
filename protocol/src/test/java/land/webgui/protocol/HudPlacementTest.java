package land.webgui.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HudPlacementTest {

    @Test
    void layerNames() {
        assertEquals("minimap", HudPlacement.layer(" MiniMap "));
        assertEquals("quest-log_2.v1", HudPlacement.layer("quest-log_2.v1"));
        assertNull(HudPlacement.layer("two words"));
        assertNull(HudPlacement.layer(""));
        assertNull(HudPlacement.layer("x".repeat(33)));
        assertTrue(HudPlacement.validLayer(Protocol.MAIN_HUD_LAYER));
    }

    @Test
    void blankIsTheWholeScreen() {
        assertSame(HudPlacement.FULL, HudPlacement.parse("  ", true));
        assertEquals("", HudPlacement.FULL.region());
        assertTrue(HudPlacement.parse("0 0 100% 100%", false).full());
        assertEquals(5, HudPlacement.parse("5", true).z());
        assertNull(HudPlacement.parse("5", false));
    }

    @Test
    void regionsAndZ() {
        HudPlacement p = HudPlacement.parse("-8 8 200 25%", true);
        assertEquals("-8 8 200 25%", p.region());
        assertEquals(0, p.z());
        assertEquals(-3, HudPlacement.parse("1 2 3 4 -3", true).z());
        assertNull(HudPlacement.parse("1 2 3 4 5", false));
        assertNull(HudPlacement.parse("1 2 3", true));
        assertNull(HudPlacement.parse("1 2 0 4", true));
        assertNull(HudPlacement.parse("1 2 -3 4", true));
        assertNull(HudPlacement.parse("1 2 101% 4", true));
        assertNull(HudPlacement.parse("1 2 3 4 high", true));
        assertNull(HudPlacement.parse("a b c d", true));
        assertEquals("1.5 2 3 4", HudPlacement.parse("1.5 2 3 4", false).region());
    }

    @Test
    void resolvesInsideTheScreen() {
        // 1000 x 500 physical pixels, two of them to a page pixel.
        assertArrayEquals(new double[] {584, 16, 400, 125},
                HudPlacement.parse("-8 8 200 25%", false).resolve(1000, 500, 2), 1e-9);
        assertArrayEquals(new double[] {0, 0, 1000, 500}, HudPlacement.FULL.resolve(1000, 500, 2), 1e-9);
        // Too wide is cut to the screen, and too far right is pulled back onto it.
        assertArrayEquals(new double[] {0, 0, 1000, 100},
                HudPlacement.parse("10 0 900 50", false).resolve(1000, 500, 2), 1e-9);
        assertArrayEquals(new double[] {900, 0, 100, 100},
                HudPlacement.parse("900 0 50 50", false).resolve(1000, 500, 2), 1e-9);
    }

    @Test
    void wireRoundTrip() {
        Payloads.HudLayer layer = new Payloads.HudLayer("minimap", "webgui://map.html", -2, "-8 8 200 25%");
        assertEquals(layer, Payloads.HudLayer.decode(layer.encode()));
        HudPlacement p = HudPlacement.fromWire(layer.region(), layer.z());
        assertEquals("-8 8 200 25%", p.region());
        assertEquals(-2, p.z());
        assertTrue(HudPlacement.fromWire("nonsense", 3).full());
        assertFalse(HudPlacement.fromWire("1 1 2 2", 0).full());
    }

    @Test
    void commandArguments() {
        HudCommand plain = HudCommand.parse(" webgui://hud.html ");
        assertEquals("webgui://hud.html", plain.url());
        assertEquals(Protocol.MAIN_HUD_LAYER, plain.layer());
        assertSame(HudPlacement.FULL, plain.placement());

        HudCommand map = HudCommand.parse("\"webgui://map.html?a=1 2\" MiniMap -8 8 200 120 5");
        assertEquals("webgui://map.html?a=1 2", map.url());
        assertEquals("minimap", map.layer());
        assertEquals("-8 8 200 120", map.placement().region());
        assertEquals(5, map.placement().z());

        assertEquals(3, HudCommand.parse("webgui://a.html quests 3").placement().z());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> HudCommand.parse(""));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> HudCommand.parse("webgui://a.html bad/name"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> HudCommand.parse("webgui://a.html map 1 2"));

        assertEquals(Protocol.MAIN_HUD_LAYER, HudCommand.closeLayer(" "));
        assertEquals("minimap", HudCommand.closeLayer("MiniMap"));
        assertNull(HudCommand.closeLayer("no such layer"));
    }
}
