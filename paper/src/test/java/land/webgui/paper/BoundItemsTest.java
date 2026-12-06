package land.webgui.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.logging.Logger;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

class BoundItemsTest {

    // --- reading the URL from an item as Paper serializes it --------------------------------

    @Test
    void readsCustomDataComponent() throws IOException {
        // 1.20.5 and later: {id, count, components: {"minecraft:custom_data": {...}}, DataVersion}
        byte[] item = gzip(root(out -> {
            string(out, "id", "minecraft:compass");
            out.writeByte(3);
            out.writeUTF("count");
            out.writeInt(1);
            compound(out, "components", c -> {
                compound(c, "minecraft:custom_name", n -> string(n, "text", "Quest log"));
                list(c, "minecraft:lore");
                compound(c, "minecraft:custom_data", d -> {
                    longArray(d, "other");
                    string(d, "webgui:url", "  webgui://quests.html  ");
                });
            });
            out.writeByte(3);
            out.writeUTF("DataVersion");
            out.writeInt(4189);
        }));
        assertEquals("webgui://quests.html", BoundItems.url(item));
    }

    @Test
    void readsPersistentDataContainer() throws IOException {
        // What a plugin's meta.getPersistentDataContainer().set(webgui:url, ...) leaves in the item.
        byte[] item = gzip(root(out -> {
            string(out, "id", "minecraft:compass");
            compound(out, "components", c -> compound(c, "minecraft:custom_data",
                    d -> compound(d, "PublicBukkitValues", p -> string(p, "webgui:url", "webgui://quests.html"))));
        }));
        assertEquals("webgui://quests.html", BoundItems.url(item));
        byte[] legacy = gzip(root(out -> compound(out, "tag",
                t -> compound(t, "PublicBukkitValues", p -> string(p, "webgui:url", "webgui://old.html")))));
        assertEquals("webgui://old.html", BoundItems.url(legacy));
    }

    @Test
    void theRootWinsOverThePersistentDataContainer() throws IOException {
        byte[] item = gzip(root(out -> compound(out, "components", c -> compound(c, "minecraft:custom_data", d -> {
            compound(d, "PublicBukkitValues", p -> string(p, "webgui:url", "webgui://pdc.html"));
            string(d, "webgui:url", "webgui://root.html");
        }))));
        assertEquals("webgui://root.html", BoundItems.url(item));
    }

    @Test
    void readsLegacyTag() throws IOException {
        // 1.20.1 to 1.20.4: {id, Count, tag: {...}, DataVersion}
        byte[] item = gzip(root(out -> {
            string(out, "id", "minecraft:book");
            out.writeByte(1);
            out.writeUTF("Count");
            out.writeByte(1);
            compound(out, "tag", t -> {
                compound(t, "display", d -> string(d, "Name", "{\"text\":\"Rules\"}"));
                string(t, "webgui:url", "https://example.com/rules");
            });
        }));
        assertEquals("https://example.com/rules", BoundItems.url(item));
    }

    @Test
    void ignoresItemsWithoutTheKey() throws IOException {
        byte[] other = gzip(root(out -> compound(out, "components", c ->
                compound(c, "minecraft:custom_data", d -> string(d, "something", "else")))));
        assertNull(BoundItems.url(other));
        byte[] blank = gzip(root(out -> compound(out, "tag", t -> string(t, "webgui:url", "   "))));
        assertNull(BoundItems.url(blank));
        // Not under custom data: some other component that happens to have the same field.
        byte[] elsewhere = gzip(root(out -> compound(out, "components", c ->
                compound(c, "minecraft:custom_model_data", d -> string(d, "webgui:url", "webgui://x.html")))));
        assertNull(BoundItems.url(elsewhere));
    }

    @Test
    void readsUncompressedToo() throws IOException {
        byte[] item = root(out -> compound(out, "tag", t -> string(t, "webgui:url", "webgui://a.html")));
        assertEquals("webgui://a.html", BoundItems.url(item));
    }

    @Test
    void rejectsWhatIsNotNbt() {
        assertThrows(IOException.class, () -> BoundItems.url(new byte[]{8, 0, 0}));
        assertThrows(IOException.class, () -> BoundItems.url(new byte[]{10, 0, 0, 8, 0}));
    }

    // --- which URLs an item may open --------------------------------------------------------

    @Test
    void bundledPagesAreAlwaysAllowed() {
        assertTrue(BoundItems.allowed("webgui://quests.html", List.of()));
        assertTrue(BoundItems.allowed("WEBGUI://quests.html?x={player_name}", List.of()));
    }

    @Test
    void otherSitesOnlyWhenListed() {
        List<String> origins = List.of("https://shop.example.com", "http://localhost:8080/");
        assertTrue(BoundItems.allowed("https://shop.example.com/menu?p=%player_name%", origins));
        assertTrue(BoundItems.allowed("HTTPS://Shop.Example.com:443/", origins));
        assertTrue(BoundItems.allowed("http://localhost:8080", origins));
        assertFalse(BoundItems.allowed("https://evil.example.com/", origins));
        assertFalse(BoundItems.allowed("http://shop.example.com/", origins));
        assertFalse(BoundItems.allowed("https://shop.example.com:8443/", origins));
        assertFalse(BoundItems.allowed("http://localhost/", origins));
        assertFalse(BoundItems.allowed("https://example.com/", List.of()));
    }

    @Test
    void trickyAddressesAreRefused() {
        List<String> origins = List.of("https://shop.example.com");
        // The user-info trick: the host is what follows the @.
        assertFalse(BoundItems.allowed("https://shop.example.com@evil.com/", origins));
        assertTrue(BoundItems.allowed("https://evil.com@shop.example.com/", origins));
        // What a browser would read its own way is refused rather than guessed at.
        assertFalse(BoundItems.allowed("https://shop.example.com\\@evil.com/", origins));
        assertFalse(BoundItems.allowed("https:shop.example.com", origins));
        assertFalse(BoundItems.allowed("https:///shop.example.com", origins));
        assertFalse(BoundItems.allowed("https://shop.exa\tmple.com", origins));
        assertFalse(BoundItems.allowed("javascript:alert(1)", origins));
        assertFalse(BoundItems.allowed("data:text/html,hi", origins));
        assertFalse(BoundItems.allowed("", origins));
        assertFalse(BoundItems.allowed(null, origins));
    }

    @Test
    void placeholdersMayNotMoveThePageElsewhere() {
        BoundItems items = new BoundItems(Logger.getAnonymousLogger());
        List<String> origins = List.of("https://shop.example.com");
        assertTrue(items.allowed("https://shop.example.com/{player_name}", "https://shop.example.com/Steve", origins));
        // The template looked fine, but what it filled in to does not.
        assertFalse(items.allowed("https://shop.example.com%player_host%", "https://shop.example.com.evil.com", origins));
        assertFalse(items.allowed("https://{player_name}.example.com/", "https://shop.example.com/", origins));
    }

    @Test
    void origins() {
        assertEquals("https://example.com", BoundItems.origin("https://Example.com:443/a?b#c"));
        assertEquals("http://example.com:8080", BoundItems.origin("http://example.com:8080"));
        assertEquals("https://example.com", BoundItems.origin("https://example.com?q=1"));
        assertNull(BoundItems.origin("https://"));
        assertNull(BoundItems.origin("not a url"));
    }

    // --- writing NBT by hand ---------------------------------------------------------------

    private interface Body {
        void write(DataOutputStream out) throws IOException;
    }

    /** A root compound with an empty name, as the game writes one. */
    private static byte[] root(Body body) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(10);
        out.writeUTF("");
        body.write(out);
        out.writeByte(0);
        out.flush();
        return bytes.toByteArray();
    }

    private static byte[] gzip(byte[] raw) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
            out.write(raw);
        }
        return bytes.toByteArray();
    }

    private static void string(DataOutputStream out, String name, String value) throws IOException {
        out.writeByte(8);
        out.writeUTF(name);
        out.writeUTF(value);
    }

    private static void compound(DataOutputStream out, String name, Body body) throws IOException {
        out.writeByte(10);
        out.writeUTF(name);
        body.write(out);
        out.writeByte(0);
    }

    /** A list of two compounds, each with a string in it. */
    private static void list(DataOutputStream out, String name) throws IOException {
        out.writeByte(9);
        out.writeUTF(name);
        out.writeByte(10);
        out.writeInt(2);
        for (int i = 0; i < 2; i++) {
            string(out, "text", "line " + i);
            out.writeByte(0);
        }
    }

    private static void longArray(DataOutputStream out, String name) throws IOException {
        out.writeByte(12);
        out.writeUTF(name);
        out.writeInt(3);
        for (int i = 0; i < 3; i++) {
            out.writeLong(i);
        }
    }
}
