package land.webgui.protocol;

import static land.webgui.protocol.Protocol.ASSET_CHUNK_BYTES;
import static land.webgui.protocol.Protocol.MAX_ASSET_PATH_LENGTH;
import static land.webgui.protocol.Protocol.MAX_EVENT_DATA_LENGTH;
import static land.webgui.protocol.Protocol.MAX_EVENT_NAME_LENGTH;
import static land.webgui.protocol.Protocol.MAX_HUD_LAYER_LENGTH;
import static land.webgui.protocol.Protocol.MAX_HUD_REGION_LENGTH;
import static land.webgui.protocol.Protocol.MAX_MANIFEST_LENGTH;
import static land.webgui.protocol.Protocol.MAX_URL_LENGTH;
import static land.webgui.protocol.Protocol.MAX_VERSION_LENGTH;

/**
 * Every payload of the protocol, with the exact byte layout it travels in.
 *
 * <p>The layouts are the ones the mod has always sent, so a client of any 2.x version reads what
 * either server side writes. Each record encodes itself and decodes from the bytes of one
 * plugin message; decoding refuses anything malformed or with bytes left over.
 */
public final class Payloads {

    private Payloads() {
    }

    /** S2C on {@link Protocol.Channel#HELLO}: what the server runs. */
    public record Hello(int protocolVersion, String modVersion) {
        public byte[] encode() {
            return new Wire.Writer().varInt(protocolVersion).string(modVersion, MAX_VERSION_LENGTH).bytes();
        }

        public static Hello decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            Hello p = new Hello(r.varInt(), r.string(MAX_VERSION_LENGTH));
            r.end();
            return p;
        }
    }

    /** S2C on {@link Protocol.Channel#OPEN_WEB}: open {@code url} as {@link Protocol#MODE_GUI} or {@link Protocol#MODE_HUD}. */
    public record OpenWeb(int protocolVersion, int mode, String url) {
        public byte[] encode() {
            return new Wire.Writer().varInt(protocolVersion).varInt(mode).string(url, MAX_URL_LENGTH).bytes();
        }

        public static OpenWeb decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            OpenWeb p = new OpenWeb(r.varInt(), r.varInt(), r.string(MAX_URL_LENGTH));
            r.end();
            return p;
        }
    }

    /** S2C on {@link Protocol.Channel#MAIN_MENU}: the page the main-menu key opens; empty clears it. */
    public record MainMenu(String url) {
        public byte[] encode() {
            return new Wire.Writer().string(url, MAX_URL_LENGTH).bytes();
        }

        public static MainMenu decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            MainMenu p = new MainMenu(r.string(MAX_URL_LENGTH));
            r.end();
            return p;
        }
    }

    /** S2C on {@link Protocol.Channel#EMIT_TO_PAGE}: a named event, with JSON data, for the open page. */
    public record EmitToPage(String eventName, String json) {
        public byte[] encode() {
            return new Wire.Writer().string(eventName, MAX_EVENT_NAME_LENGTH).string(json, MAX_EVENT_DATA_LENGTH).bytes();
        }

        public static EmitToPage decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            EmitToPage p = new EmitToPage(r.string(MAX_EVENT_NAME_LENGTH), r.string(MAX_EVENT_DATA_LENGTH));
            r.end();
            return p;
        }
    }

    /** C2S on {@link Protocol.Channel#PAGE_EVENT}: a page's {@code postToGame}, by channel, with JSON data. */
    public record PageEvent(String channel, String json) {
        public byte[] encode() {
            return new Wire.Writer().string(channel, MAX_EVENT_NAME_LENGTH).string(json, MAX_EVENT_DATA_LENGTH).bytes();
        }

        public static PageEvent decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            PageEvent p = new PageEvent(r.string(MAX_EVENT_NAME_LENGTH), r.string(MAX_EVENT_DATA_LENGTH));
            r.end();
            return p;
        }
    }

    /** S2C on {@link Protocol.Channel#ENTITY_CONTEXT}: the entity a bound GUI was opened from, as JSON. */
    public record EntityContext(String json) {
        public byte[] encode() {
            return new Wire.Writer().string(json, MAX_EVENT_DATA_LENGTH).bytes();
        }

        public static EntityContext decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            EntityContext p = new EntityContext(r.string(MAX_EVENT_DATA_LENGTH));
            r.end();
            return p;
        }
    }

    /** S2C on {@link Protocol.Channel#TRUSTED_ORIGINS}: newline-joined origins. */
    public record TrustedOrigins(String origins) {
        public byte[] encode() {
            return new Wire.Writer().string(origins, MAX_EVENT_DATA_LENGTH).bytes();
        }

        public static TrustedOrigins decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            TrustedOrigins p = new TrustedOrigins(r.string(MAX_EVENT_DATA_LENGTH));
            r.end();
            return p;
        }
    }

    /**
     * S2C on {@link Protocol.Channel#DEATH_SCREEN}: the page that replaces the death screen, and
     * what killed the player as JSON. Sent on join with empty info, so the client knows before
     * anyone dies whether to hold back the vanilla screen.
     */
    public record DeathScreen(String url, String infoJson) {
        public byte[] encode() {
            return new Wire.Writer().string(url, MAX_URL_LENGTH).string(infoJson, MAX_EVENT_DATA_LENGTH).bytes();
        }

        public static DeathScreen decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            DeathScreen p = new DeathScreen(r.string(MAX_URL_LENGTH), r.string(MAX_EVENT_DATA_LENGTH));
            r.end();
            return p;
        }
    }

    /** S2C on {@link Protocol.Channel#ASSET_MANIFEST}: the hosted pages, by path and hash. */
    public record AssetManifest(String revision, String manifest) {
        public byte[] encode() {
            return new Wire.Writer().string(revision, MAX_VERSION_LENGTH).string(manifest, MAX_MANIFEST_LENGTH).bytes();
        }

        public static AssetManifest decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            AssetManifest p = new AssetManifest(r.string(MAX_VERSION_LENGTH), r.string(MAX_MANIFEST_LENGTH));
            r.end();
            return p;
        }
    }

    /** C2S on {@link Protocol.Channel#ASSET_REQUEST}: one file from the manifest. */
    public record AssetRequest(String path) {
        public byte[] encode() {
            return new Wire.Writer().string(path, MAX_ASSET_PATH_LENGTH).bytes();
        }

        public static AssetRequest decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            AssetRequest p = new AssetRequest(r.string(MAX_ASSET_PATH_LENGTH));
            r.end();
            return p;
        }
    }

    /**
     * S2C on {@link Protocol.Channel#ASSET_CHUNK}: one slice of a requested file. A
     * {@code chunkCount} of zero means there is no such file; the client still needs an answer,
     * or the page waiting on it hangs.
     */
    public record AssetChunk(String path, int chunkIndex, int chunkCount, byte[] bytes) {
        public byte[] encode() {
            return new Wire.Writer().string(path, MAX_ASSET_PATH_LENGTH).varInt(chunkIndex).varInt(chunkCount)
                    .byteArray(bytes, ASSET_CHUNK_BYTES).bytes();
        }

        public static AssetChunk decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            AssetChunk p = new AssetChunk(r.string(MAX_ASSET_PATH_LENGTH), r.varInt(), r.varInt(),
                    r.byteArray(ASSET_CHUNK_BYTES));
            r.end();
            return p;
        }
    }

    /**
     * S2C on {@link Protocol.Channel#HUD_LAYER}: open {@code url} in the HUD layer {@code layer},
     * drawn over the layers with a lower {@code z}, in {@code region} ({@link HudPlacement}'s
     * {@code x y width height}, empty for the whole screen). An empty {@code url} closes the layer.
     */
    public record HudLayer(String layer, String url, int z, String region) {
        public byte[] encode() {
            return new Wire.Writer().string(layer, MAX_HUD_LAYER_LENGTH).string(url, MAX_URL_LENGTH).varInt(z)
                    .string(region, MAX_HUD_REGION_LENGTH).bytes();
        }

        public static HudLayer decode(byte[] data) {
            Wire.Reader r = new Wire.Reader(data);
            HudLayer p = new HudLayer(r.string(MAX_HUD_LAYER_LENGTH), r.string(MAX_URL_LENGTH), r.varInt(),
                    r.string(MAX_HUD_REGION_LENGTH));
            r.end();
            return p;
        }
    }
}
