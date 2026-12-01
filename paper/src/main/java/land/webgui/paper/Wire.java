package land.webgui.paper;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * The two primitives the WebGUI protocol is made of, as Minecraft writes them: a VarInt, and a
 * string as a VarInt byte length followed by UTF-8.
 *
 * <p>The mod gets these from {@code FriendlyByteBuf}. A plugin has no such thing in its API, and
 * reaching into the server's internals for it would tie the jar to one server version, so they
 * are written out here. Each payload is a fixed sequence of them; see {@code WebviewPayloads} in
 * the mod for the source of truth.
 */
final class Wire {

    private Wire() {
    }

    /** Builds one payload. */
    static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Writer varInt(int value) {
            while ((value & ~0x7F) != 0) {
                out.write((value & 0x7F) | 0x80);
                value >>>= 7;
            }
            out.write(value);
            return this;
        }

        /**
         * A string, refused rather than cut when it is longer than the reader on the other side
         * accepts: the client would drop the whole connection on a string over its limit.
         */
        Writer string(String value, int maxChars) {
            if (value.length() > maxChars) {
                throw new IllegalArgumentException("string of " + value.length() + " chars, limit " + maxChars);
            }
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            varInt(bytes.length);
            out.write(bytes, 0, bytes.length);
            return this;
        }

        byte[] bytes() {
            return out.toByteArray();
        }
    }

    /** Reads one payload. Throws on anything malformed; a client is not trusted to be well-formed. */
    static final class Reader {
        private final byte[] data;
        private int at;

        Reader(byte[] data) {
            this.data = data;
        }

        int varInt() {
            int value = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                if (at >= data.length) {
                    throw new IllegalArgumentException("VarInt runs past the end");
                }
                byte b = data[at++];
                value |= (b & 0x7F) << shift;
                if ((b & 0x80) == 0) {
                    return value;
                }
            }
            throw new IllegalArgumentException("VarInt too long");
        }

        String string(int maxChars) {
            int length = varInt();
            // UTF-8 spends at most three bytes on a char, which is the bound FriendlyByteBuf uses.
            if (length < 0 || length > maxChars * 3 || at + length > data.length) {
                throw new IllegalArgumentException("bad string length " + length);
            }
            String value = new String(data, at, length, StandardCharsets.UTF_8);
            at += length;
            if (value.length() > maxChars) {
                throw new IllegalArgumentException("string of " + value.length() + " chars, limit " + maxChars);
            }
            return value;
        }
    }
}
