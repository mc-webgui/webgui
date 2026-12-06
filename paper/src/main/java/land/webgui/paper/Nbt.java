package land.webgui.paper;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Just enough of Minecraft's binary NBT to read an item as Paper serializes it: compounds become
 * maps, strings stay strings, and every other tag is skipped.
 *
 * <p>Written here rather than borrowed from the server so that nothing depends on the server's
 * internal classes, whose names and shapes change from one Minecraft version to the next. The
 * binary format itself has not changed since long before 1.20.1.
 */
final class Nbt {

    private static final int END = 0;
    private static final int BYTE = 1;
    private static final int SHORT = 2;
    private static final int INT = 3;
    private static final int LONG = 4;
    private static final int FLOAT = 5;
    private static final int DOUBLE = 6;
    private static final int BYTE_ARRAY = 7;
    private static final int STRING = 8;
    private static final int LIST = 9;
    private static final int COMPOUND = 10;
    private static final int INT_ARRAY = 11;
    private static final int LONG_ARRAY = 12;
    /** As deep as the game itself reads. */
    private static final int MAX_DEPTH = 512;

    private Nbt() {
    }

    /**
     * The root compound of an NBT document, gzip-compressed or not.
     *
     * @throws IOException when it is not NBT, or not a compound
     */
    static Map<String, Object> read(byte[] bytes) throws IOException {
        InputStream in = new ByteArrayInputStream(bytes);
        if (bytes.length >= 2 && (bytes[0] & 0xff) == 0x1f && (bytes[1] & 0xff) == 0x8b) {
            in = new GZIPInputStream(in);
        }
        try (DataInputStream data = new DataInputStream(in)) {
            if (data.readUnsignedByte() != COMPOUND) {
                throw new IOException("not an NBT compound");
            }
            data.readUTF(); // The root's name, empty in every file the game writes.
            return compound(data, 0);
        }
    }

    /** {@code root.a.b.c}, when every step is a compound and the last one a string; otherwise null. */
    static String string(Map<String, Object> root, String... path) {
        Object at = root;
        for (String step : path) {
            if (!(at instanceof Map<?, ?> map)) {
                return null;
            }
            at = map.get(step);
        }
        return at instanceof String s ? s : null;
    }

    private static Map<String, Object> compound(DataInputStream in, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("NBT nested too deep");
        }
        Map<String, Object> out = new HashMap<>();
        while (true) {
            int type = in.readUnsignedByte();
            if (type == END) {
                return out;
            }
            String name = in.readUTF();
            Object value = value(in, type, depth + 1);
            if (value != null) {
                out.put(name, value);
            }
        }
    }

    /** A tag's value: a map for a compound, the text for a string, null for anything skipped. */
    private static Object value(DataInputStream in, int type, int depth) throws IOException {
        switch (type) {
            case BYTE -> skip(in, 1);
            case SHORT -> skip(in, 2);
            case INT, FLOAT -> skip(in, 4);
            case LONG, DOUBLE -> skip(in, 8);
            case BYTE_ARRAY -> skip(in, length(in));
            case INT_ARRAY -> skip(in, 4L * length(in));
            case LONG_ARRAY -> skip(in, 8L * length(in));
            case STRING -> {
                return in.readUTF();
            }
            case LIST -> {
                int element = in.readUnsignedByte();
                int n = length(in);
                if (depth > MAX_DEPTH) {
                    throw new IOException("NBT nested too deep");
                }
                for (int i = 0; i < n; i++) {
                    value(in, element, depth + 1);
                }
            }
            case COMPOUND -> {
                return compound(in, depth);
            }
            default -> throw new IOException("unknown NBT tag " + type);
        }
        return null;
    }

    private static int length(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0) {
            throw new IOException("negative NBT length");
        }
        return n;
    }

    private static void skip(DataInputStream in, long n) throws IOException {
        while (n > 0) {
            int skipped = in.skipBytes((int) Math.min(n, Integer.MAX_VALUE));
            if (skipped <= 0) {
                // skipBytes may stop early on a gzip stream; a read tells a real end apart.
                if (in.read() < 0) {
                    throw new IOException("NBT ends early");
                }
                skipped = 1;
            }
            n -= skipped;
        }
    }
}
