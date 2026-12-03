package land.webgui.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import land.webgui.protocol.Screens;
import org.junit.jupiter.api.Test;

/** Reading screens back from the world's file, including files written by older versions. */
class WorldScreenStoreTest {

    @Test
    void readsBackWhatItWrites() {
        Screens.Screen banner = new Screens.Screen("ad", "minecraft:overworld", 1.5, 70, -2, 90f, 0f, 4, 2,
                "https://x.test/ad", 64, true, false);
        assertEquals(banner, WorldScreenStore.read(JsonParser.parseString(banner.toJson())));
    }

    @Test
    void aScreenSavedBeforeInteractiveExistedIsInteractive() {
        Screens.Screen old = WorldScreenStore.read(JsonParser.parseString(
                "{\"id\":\"lobby\",\"world\":\"minecraft:overworld\",\"x\":0,\"y\":64,\"z\":0,"
                        + "\"width\":2,\"height\":1,\"url\":\"webgui://board.html\",\"transparent\":true}"));
        assertTrue(old.interactive());
        assertTrue(old.transparent());
    }

    @Test
    void keepsAScreenThatLetsClicksThrough() {
        Screens.Screen read = WorldScreenStore.read(JsonParser.parseString(
                "{\"id\":\"sky\",\"world\":\"minecraft:overworld\",\"x\":0,\"y\":120,\"z\":0,"
                        + "\"width\":16,\"height\":9,\"url\":\"https://x.test/ad\",\"interactive\":false}"));
        assertFalse(read.interactive());
        assertFalse(read.transparent());
    }
}
