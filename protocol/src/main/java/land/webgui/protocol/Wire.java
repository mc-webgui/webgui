package land.webgui.protocol;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * The primitives every payload is made of, exactly as Minecraft writes them: a VarInt, a string
 * as a VarInt byte length followed by UTF-8, and a byte array as a VarInt length followed by the
 * bytes.
 *
 * <p>The mod gets these from the game's buffers; a plugin has no such thing in its API, and
 * reaching into the server's internals for it would tie a jar to one server version. The mod's
 * tests check that both produce the same bytes.
 */
public final class Wire {

    private Wire() {
    }

    /** Builds one payload. */
    public static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        public Writer varInt(int value) {
            while ((value & ~0x7F) != 0) {
                out.write((value & 0x7F) | 0x80);
                value >>>= 7;
            }
            out.write(value);
            return this;
        }

        /**
         * A string, refused rather than cut when it is longer than the reader on the other side
         * accepts: a client drops the whole connection on a string over its limit.
         */
        public Writer string(String value, int maxChars) {
            if (value.length() > maxChars) {
                throw new IllegalArgumentException("string of " + value.length() + " chars, limit " + maxChars);
            }
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > maxChars * 3) {
                throw new IllegalArgumentException("string of " + bytes.length + " bytes, limit " + maxChars * 3);
            }
            varInt(bytes.length);
            out.write(bytes, 0, bytes.length);
            return this;
        }

        /** A length-prefixed byte array, refused when longer than {@code maxBytes}. */
        public Writer byteArray(byte[] value, int maxBytes) {
            if (value.length > maxBytes) {
                throw new IllegalArgumentException("byte array of " + value.length + ", limit " + maxBytes);
            }
            varInt(value.length);
            out.write(value, 0, value.length);
            return this;
        }

        public byte[] bytes() {
            return out.toByteArray();
        }
    }

    /** Reads one payload. Throws on anything malformed: the other side is not trusted. */
    public static final class Reader {
        private final byte[] data;
        private int at;

        public Reader(byte[] data) {
            this.data = data;
        }

        public int varInt() {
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

        public String string(int maxChars) {
            int length = varInt();
            // UTF-8 spends at most three bytes on a char, the bound the game uses too.
            if (length < 0 || length > maxChars * 3 || length > data.length - at) {
                throw new IllegalArgumentException("bad string length " + length);
            }
            String value = new String(data, at, length, StandardCharsets.UTF_8);
            at += length;
            if (value.length() > maxChars) {
                throw new IllegalArgumentException("string of " + value.length() + " chars, limit " + maxChars);
            }
            return value;
        }

        public byte[] byteArray(int maxBytes) {
            int length = varInt();
            if (length < 0 || length > maxBytes || length > data.length - at) {
                throw new IllegalArgumentException("bad byte array length " + length);
            }
            byte[] value = new byte[length];
            System.arraycopy(data, at, value, 0, length);
            at += length;
            return value;
        }

        /** Throws when bytes are left over: a payload longer than its layout is not one we sent. */
        public void end() {
            if (at != data.length) {
                throw new IllegalArgumentException((data.length - at) + " bytes left over");
            }
        }
    }
}
