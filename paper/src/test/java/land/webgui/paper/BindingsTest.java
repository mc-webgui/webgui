package land.webgui.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BindingsTest {

    @Test
    void bindingSurvivesStorage() {
        Bindings.Binding binding = new Bindings.Binding("https://example.com/?b={block_pos}&p={player_name}", true);
        assertEquals(Optional.of(binding), Bindings.Binding.decode(binding.encode()));
        Bindings.Binding plain = new Bindings.Binding("webgui://rules.html", false);
        assertEquals(Optional.of(plain), Bindings.Binding.decode(plain.encode()));
    }

    @Test
    void storedBindingsReadAsBefore() {
        // What entity bindings have been stored as since they were added.
        assertEquals(Optional.of(new Bindings.Binding("webgui://shop.html", true)),
                Bindings.Binding.decode("{\"urlTemplate\":\"webgui://shop.html\",\"cancelInteraction\":true}"));
        assertEquals(Optional.of(new Bindings.Binding("webgui://shop.html", false)),
                Bindings.Binding.decode("{\"urlTemplate\":\"webgui://shop.html\"}"));
        assertEquals(Optional.empty(), Bindings.Binding.decode(null));
        assertEquals(Optional.empty(), Bindings.Binding.decode("{\"urlTemplate\":\"  \"}"));
        assertThrows(IllegalArgumentException.class, () -> Bindings.Binding.decode("not json"));
        assertThrows(IllegalArgumentException.class, () -> Bindings.Binding.decode("[1,2]"));
    }

    @Test
    void blockPlaceholders() {
        String url = Bindings.fillBlock("https://x/?pos={block_pos}&id={block_id}&dim={block_dimension}&who={player_name}",
                12, 64, -3, "minecraft:lectern", "minecraft:the_nether");
        assertEquals("https://x/?pos=12,64,-3&id=minecraft:lectern&dim=minecraft:the_nether&who={player_name}", url);
        assertEquals("https://x/?who=Steve&lang=en_us&id=1-2",
                Bindings.fillPlayer("https://x/?who={player_name}&lang={player_language}&id={player_uuid}", "Steve", "1-2", "en_US"));
        assertEquals("?lang=", Bindings.fillPlayer("?lang={player_language}", "Steve", "1-2", null));
    }

    @Test
    void itemPlaceholder() {
        assertEquals("webgui://item.html?id=minecraft:compass", Bindings.fillItem("webgui://item.html?id={item_id}", "minecraft:compass", ""));
    }

    @Test
    void blockContextIsTheModsShape() {
        JsonObject o = JsonParser.parseString(Bindings.blockContextJson("minecraft:lectern", 12, 64, -3, "minecraft:overworld"))
                .getAsJsonObject();
        assertEquals("block", o.get("kind").getAsString());
        assertEquals("minecraft:lectern", o.get("id").getAsString());
        assertEquals("minecraft:overworld", o.get("dimension").getAsString());
        JsonObject pos = o.getAsJsonObject("pos");
        // Whole numbers, not 12.0: a block has no fractional position.
        assertEquals("{\"x\":12,\"y\":64,\"z\":-3}", pos.toString());
        assertEquals(4, o.size());
    }

    @Test
    void itemContextIsTheModsShape() {
        assertEquals("{\"kind\":\"item\",\"id\":\"minecraft:compass\",\"name\":\"Quest log\",\"count\":1}",
                Bindings.itemContextJson("minecraft:compass", "Quest log", 1));
    }

    @Test
    void bindArguments() {
        assertEquals(new Bindings.Binding("webgui://a.html", false), Commands.binding(new String[]{"webgui://a.html"}));
        assertEquals(new Bindings.Binding("webgui://a.html", true), Commands.binding(new String[]{"webgui://a.html", "true"}));
        assertEquals(new Bindings.Binding("https://x/a b", true), Commands.binding(new String[]{"\"https://x/a", "b\"", "TRUE"}));
        assertNull(Commands.binding(new String[]{"webgui://a.html", "maybe"}));
        assertNull(Commands.binding(new String[]{}));
    }

    @Test
    void absoluteAndRelativeCoordinates() {
        assertArrayEquals(new int[]{12, 64, -3}, Commands.blockPos("12", "64", "-3", 0.5, 70, 0.5, 0, 0));
        assertArrayEquals(new int[]{10, 69, -6}, Commands.blockPos("~", "~-1", "~", 10.7, 70.0, -5.2, 0, 0));
        assertArrayEquals(new int[]{12, 70, -3}, Commands.blockPos("~1.5", "70", "-3", 10.7, 0, 0, 0, 0));
        // A command block counts from its middle, so ~ is the command block itself.
        assertArrayEquals(new int[]{4, 60, -9}, Commands.blockPos("~", "~", "~", 4.5, 60.5, -8.5, 0, 0));
    }

    @Test
    void localCoordinates() {
        // Yaw 0 looks south (+z); left of that is east (+x).
        assertArrayEquals(new int[]{0, 64, 3}, Commands.blockPos("^", "^", "^2", 0.5, 64.0, 1.5, 0, 0));
        assertArrayEquals(new int[]{2, 64, 1}, Commands.blockPos("^2", "^", "^", 0.5, 64.0, 1.5, 0, 0));
        // Looking straight down, forward is down.
        assertArrayEquals(new int[]{0, 61, 1}, Commands.blockPos("^", "^", "^3", 0.5, 64.5, 1.5, 0, 90));
        // Yaw 90 looks west (-x).
        assertArrayEquals(new int[]{-2, 64, 1}, Commands.blockPos("^", "^", "^2.5", 0.5, 64.0, 1.5, 90, 0));
    }

    @Test
    void badCoordinates() {
        IllegalArgumentException mixed = assertThrows(IllegalArgumentException.class,
                () -> Commands.blockPos("^", "~", "^", 0, 0, 0, 0, 0));
        assertTrue(mixed.getMessage().contains("mix"));
        assertThrows(IllegalArgumentException.class, () -> Commands.blockPos("1.5", "2", "3", 0, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> Commands.blockPos("~x", "2", "3", 0, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> Commands.blockPos("~NaN", "2", "3", 0, 0, 0, 0, 0));
    }
}
