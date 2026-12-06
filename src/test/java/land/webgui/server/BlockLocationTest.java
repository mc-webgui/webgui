package land.webgui.server;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** A block binding's key: dimension and position, and the {block_pos} it fills in. */
class BlockLocationTest {

    @Test
    void coordinatesAsThePlaceholderGivesThem() {
        assertEquals("12,64,-3", new BlockLocation("minecraft:overworld", 12, 64, -3).coordinates());
    }

    @Test
    void theSamePlaceInAnotherDimensionIsAnotherBlock() {
        assertEquals(new BlockLocation("minecraft:overworld", 1, 2, 3), new BlockLocation("minecraft:overworld", 1, 2, 3));
        assertNotEquals(new BlockLocation("minecraft:overworld", 1, 2, 3), new BlockLocation("minecraft:the_nether", 1, 2, 3));
    }
}
