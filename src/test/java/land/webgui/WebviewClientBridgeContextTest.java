package land.webgui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Which of entity, block or item the context a page was opened with is. */
class WebviewClientBridgeContextTest {

    @Test
    void anEntityHasNoKind() {
        assertEquals("entity", WebviewClientBridge.contextKind(
                "{\"uuid\":\"0-0-0-0-1\",\"type\":\"minecraft:villager\",\"name\":\"Bob\",\"pos\":{\"x\":1,\"y\":2,\"z\":3}}"));
    }

    @Test
    void blocksAndItemsSaySo() {
        assertEquals("block", WebviewClientBridge.contextKind(
                "{\"kind\":\"block\",\"id\":\"minecraft:lectern\",\"pos\":{\"x\":1,\"y\":2,\"z\":3},\"dimension\":\"minecraft:overworld\"}"));
        assertEquals("item", WebviewClientBridge.contextKind(
                "{\"kind\":\"item\",\"id\":\"minecraft:compass\",\"name\":\"Quests\",\"count\":1}"));
    }

    @Test
    void anUnknownKindIsTakenForAnEntity() {
        assertEquals("entity", WebviewClientBridge.contextKind("{\"kind\":\"spaceship\"}"));
    }

    @Test
    void nothingOrNotAnObjectIsNone() {
        assertEquals("none", WebviewClientBridge.contextKind(null));
        assertEquals("none", WebviewClientBridge.contextKind("null"));
        assertEquals("none", WebviewClientBridge.contextKind("[1,2]"));
        assertEquals("none", WebviewClientBridge.contextKind("1);alert(1"));
    }
}
