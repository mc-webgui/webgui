package land.webgui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.netty.buffer.Unpooled;
import land.webgui.protocol.Payloads;
import land.webgui.protocol.Protocol;
import org.junit.jupiter.api.Test;

//? if >=1.20.5 {
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
//? } else {
/*import net.minecraft.network.FriendlyByteBuf;
*///? }

/**
 * The mod and the Paper plugin must put the same bytes on the wire, or a client reads garbage
 * from one of them. The plugin writes every payload with {@link Payloads}; the mod writes them
 * with the game's codecs. This checks, on every target, that the two agree in both directions,
 * with strings that need more than one byte per character and numbers that need more than one
 * VarInt byte.
 */
class ProtocolCompatTest {

    private static final String TEXT = "Привет, мир — 🌍 \"quoted\" \\ end";
    private static final String URL = "https://shop.example/ru/магазин?item=%D0%B0#top";

    //? if >=1.20.5 {
    private static <T> byte[] encode(StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        codec.encode(buf, value);
        byte[] out = new byte[buf.readableBytes()];
        buf.readBytes(out);
        return out;
    }

    private static <T> T decode(StreamCodec<RegistryFriendlyByteBuf, T> codec, byte[] bytes) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes), RegistryAccess.EMPTY);
        T value = codec.decode(buf);
        assertEquals(0, buf.readableBytes(), "the mod's codec left bytes unread");
        return value;
    }

    @Test
    void hello() {
        var mod = new WebviewPayloads.WebviewHelloS2CPayload(Protocol.VERSION, "2.3.0-beta.1+mc26.3");
        var shared = new Payloads.Hello(mod.protocolVersion(), mod.modVersion());
        assertArrayEquals(encode(WebviewPayloads.WebviewHelloS2CPayload.STREAM_CODEC, mod), shared.encode());
        assertEquals(mod, decode(WebviewPayloads.WebviewHelloS2CPayload.STREAM_CODEC, shared.encode()));
        assertEquals(shared, Payloads.Hello.decode(encode(WebviewPayloads.WebviewHelloS2CPayload.STREAM_CODEC, mod)));
    }

    @Test
    void openWeb() {
        var mod = new WebviewPayloads.OpenWebS2CPayload(Protocol.VERSION, Protocol.MODE_HUD, URL);
        var shared = new Payloads.OpenWeb(mod.protocolVersion(), mod.displayMode(), mod.url());
        assertArrayEquals(encode(WebviewPayloads.OpenWebS2CPayload.STREAM_CODEC, mod), shared.encode());
        assertEquals(mod, decode(WebviewPayloads.OpenWebS2CPayload.STREAM_CODEC, shared.encode()));
        assertEquals(shared, Payloads.OpenWeb.decode(encode(WebviewPayloads.OpenWebS2CPayload.STREAM_CODEC, mod)));
    }

    @Test
    void mainMenu() {
        var mod = new WebviewPayloads.WebUIMainMenuPayload(URL);
        var shared = new Payloads.MainMenu(mod.url());
        assertArrayEquals(encode(WebviewPayloads.WebUIMainMenuPayload.STREAM_CODEC, mod), shared.encode());
        assertEquals(mod, decode(WebviewPayloads.WebUIMainMenuPayload.STREAM_CODEC, shared.encode()));
        assertEquals(shared, Payloads.MainMenu.decode(encode(WebviewPayloads.WebUIMainMenuPayload.STREAM_CODEC, mod)));
    }

    @Test
    void emitToPage() {
        var mod = new WebviewPayloads.WebviewEmitS2CPayload("shop:update", "{\"text\":\"" + TEXT + "\"}");
        var shared = new Payloads.EmitToPage(mod.eventName(), mod.jsonPayload());
        assertArrayEquals(encode(WebviewPayloads.WebviewEmitS2CPayload.STREAM_CODEC, mod), shared.encode());
        assertEquals(mod, decode(WebviewPayloads.WebviewEmitS2CPayload.STREAM_CODEC, shared.encode()));
        assertEquals(shared, Payloads.EmitToPage.decode(encode(WebviewPayloads.WebviewEmitS2CPayload.STREAM_CODEC, mod)));
    }

    @Test
    void pageEvent() {
        var mod = new WebviewPayloads.WebviewPageEventC2SPayload("shop:buy", "{\"item\":\"" + TEXT + "\"}");
        var shared = new Payloads.PageEvent(mod.channel(), mod.jsonPayload());
        assertArrayEquals(encode(WebviewPayloads.WebviewPageEventC2SPayload.STREAM_CODEC, mod), shared.encode());
        assertEquals(mod, decode(WebviewPayloads.WebviewPageEventC2SPayload.STREAM_CODEC, shared.encode()));
        assertEquals(shared, Payloads.PageEvent.decode(encode(WebviewPayloads.WebviewPageEventC2SPayload.STREAM_CODEC, mod)));
    }

    @Test
    void entityContext() {
        var mod = new WebviewPayloads.WebviewEntityContextS2CPayload("{\"name\":\"" + TEXT + "\"}");
        var shared = new Payloads.EntityContext(mod.entityJson());
        assertArrayEquals(encode(WebviewPayloads.WebviewEntityContextS2CPayload.STREAM_CODEC, mod), shared.encode());
        assertEquals(mod, decode(WebviewPayloads.WebviewEntityContextS2CPayload.STREAM_CODEC, shared.encode()));
        assertEquals(shared, Payloads.EntityContext.decode(encode(WebviewPayloads.WebviewEntityContextS2CPayload.STREAM_CODEC, mod)));
    }

    @Test
    void trustedOrigins() {
        var mod = new WebviewPayloads.WebviewTrustedOriginsS2CPayload("https://a.example\nhttp://127.0.0.1:8765");
        var shared = new Payloads.TrustedOrigins(mod.origins());
        assertArrayEquals(encode(WebviewPayloads.WebviewTrustedOriginsS2CPayload.STREAM_CODEC, mod), shared.encode());
        assertEquals(mod, decode(WebviewPayloads.WebviewTrustedOriginsS2CPayload.STREAM_CODEC, shared.encode()));
        assertEquals(shared, Payloads.TrustedOrigins.decode(encode(WebviewPayloads.WebviewTrustedOriginsS2CPayload.STREAM_CODEC, mod)));
    }

    @Test
    void deathScreen() {
        var mod = new WebviewPayloads.WebviewDeathS2CPayload(URL, "{\"killer\":\"" + TEXT + "\"}");
        var shared = new Payloads.DeathScreen(mod.url(), mod.infoJson());
        assertArrayEquals(encode(WebviewPayloads.WebviewDeathS2CPayload.STREAM_CODEC, mod), shared.encode());
        assertEquals(mod, decode(WebviewPayloads.WebviewDeathS2CPayload.STREAM_CODEC, shared.encode()));
        assertEquals(shared, Payloads.DeathScreen.decode(encode(WebviewPayloads.WebviewDeathS2CPayload.STREAM_CODEC, mod)));
    }

    @Test
    void assetManifest() {
        var mod = new WebviewPayloads.WebviewAssetManifestS2CPayload("3339eaf0a4a53d1d", "index.html\tabc\nрусский.css\tdef");
        var shared = new Payloads.AssetManifest(mod.revision(), mod.manifest());
        assertArrayEquals(encode(WebviewPayloads.WebviewAssetManifestS2CPayload.STREAM_CODEC, mod), shared.encode());
        assertEquals(mod, decode(WebviewPayloads.WebviewAssetManifestS2CPayload.STREAM_CODEC, shared.encode()));
        assertEquals(shared, Payloads.AssetManifest.decode(encode(WebviewPayloads.WebviewAssetManifestS2CPayload.STREAM_CODEC, mod)));
    }

    @Test
    void assetRequest() {
        var mod = new WebviewPayloads.WebviewAssetRequestC2SPayload("img/русский.png");
        var shared = new Payloads.AssetRequest(mod.path());
        assertArrayEquals(encode(WebviewPayloads.WebviewAssetRequestC2SPayload.STREAM_CODEC, mod), shared.encode());
        assertEquals(mod, decode(WebviewPayloads.WebviewAssetRequestC2SPayload.STREAM_CODEC, shared.encode()));
        assertEquals(shared, Payloads.AssetRequest.decode(encode(WebviewPayloads.WebviewAssetRequestC2SPayload.STREAM_CODEC, mod)));
    }

    @Test
    void assetChunk() {
        byte[] bytes = new byte[1000];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (i * 31);
        }
        var mod = new WebviewPayloads.WebviewAssetChunkS2CPayload("app.js", 300, 70_000, bytes);
        var shared = new Payloads.AssetChunk(mod.path(), mod.chunkIndex(), mod.chunkCount(), mod.bytes());
        assertArrayEquals(encode(WebviewPayloads.WebviewAssetChunkS2CPayload.STREAM_CODEC, mod), shared.encode());
        var back = decode(WebviewPayloads.WebviewAssetChunkS2CPayload.STREAM_CODEC, shared.encode());
        assertEquals(mod.path(), back.path());
        assertEquals(mod.chunkIndex(), back.chunkIndex());
        assertEquals(mod.chunkCount(), back.chunkCount());
        assertArrayEquals(mod.bytes(), back.bytes());
        var other = Payloads.AssetChunk.decode(encode(WebviewPayloads.WebviewAssetChunkS2CPayload.STREAM_CODEC, mod));
        assertArrayEquals(bytes, other.bytes());
        assertEquals(300, other.chunkIndex());
    }
    //? } else {
    /*// 1.20.1 has no payload codecs: the mod writes each payload field by field in
    // WebviewNetworking. These write the same fields the same way and compare.
    private static FriendlyByteBuf buf() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    private static byte[] bytes(FriendlyByteBuf buf) {
        byte[] out = new byte[buf.readableBytes()];
        buf.readBytes(out);
        return out;
    }

    @Test
    void openWeb() {
        FriendlyByteBuf b = buf();
        b.writeVarInt(Protocol.VERSION);
        b.writeVarInt(Protocol.MODE_HUD);
        b.writeUtf(URL, WebviewNetworking.MAX_URL_LENGTH);
        assertArrayEquals(bytes(b), new Payloads.OpenWeb(Protocol.VERSION, Protocol.MODE_HUD, URL).encode());
    }

    @Test
    void emitAndPageEvent() {
        FriendlyByteBuf b = buf();
        b.writeUtf("shop:buy", WebviewPayloads.MAX_EVENT_NAME_LENGTH);
        b.writeUtf(TEXT, WebviewPayloads.MAX_EVENT_DATA_LENGTH);
        byte[] mod = bytes(b);
        assertArrayEquals(mod, new Payloads.EmitToPage("shop:buy", TEXT).encode());
        assertArrayEquals(mod, new Payloads.PageEvent("shop:buy", TEXT).encode());
        FriendlyByteBuf r = new FriendlyByteBuf(Unpooled.wrappedBuffer(new Payloads.PageEvent("shop:buy", TEXT).encode()));
        assertEquals("shop:buy", r.readUtf(WebviewPayloads.MAX_EVENT_NAME_LENGTH));
        assertEquals(TEXT, r.readUtf(WebviewPayloads.MAX_EVENT_DATA_LENGTH));
    }

    @Test
    void hello() {
        FriendlyByteBuf b = buf();
        b.writeVarInt(Protocol.VERSION);
        b.writeUtf("2.3.0+mc1.20.1", WebviewPayloads.MAX_VERSION_LENGTH);
        assertArrayEquals(bytes(b), new Payloads.Hello(Protocol.VERSION, "2.3.0+mc1.20.1").encode());
    }

    @Test
    void assetChunk() {
        byte[] data = new byte[1000];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (i * 31);
        }
        FriendlyByteBuf b = buf();
        b.writeUtf("app.js", WebviewPayloads.MAX_ASSET_PATH_LENGTH);
        b.writeVarInt(300);
        b.writeVarInt(70_000);
        b.writeByteArray(data);
        assertArrayEquals(bytes(b), new Payloads.AssetChunk("app.js", 300, 70_000, data).encode());
    }
    *///? }

    @Test
    void channelIdsMatch() {
        assertEquals(Protocol.Channel.OPEN_WEB.path(), WebviewPayloads.OPEN_WEB_CHANNEL.getPath());
        assertEquals(Protocol.Channel.MAIN_MENU.path(), WebviewPayloads.MAIN_MENU_CHANNEL.getPath());
        assertEquals(Protocol.Channel.PAGE_EVENT.id(), WebviewPayloads.PAGE_EVENT_CHANNEL.toString());
        assertEquals(Protocol.Channel.ASSET_CHUNK.id(), WebviewPayloads.ASSET_CHUNK_CHANNEL.toString());
    }
}
