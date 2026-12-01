package land.webgui.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class WireTest {

    @Test
    void varIntMatchesMinecraft() {
        // Reference encodings from the protocol's VarInt definition.
        assertArrayEquals(new byte[] {0x00}, new Wire.Writer().varInt(0).bytes());
        assertArrayEquals(new byte[] {0x01}, new Wire.Writer().varInt(1).bytes());
        assertArrayEquals(new byte[] {0x7F}, new Wire.Writer().varInt(127).bytes());
        assertArrayEquals(new byte[] {(byte) 0x80, 0x01}, new Wire.Writer().varInt(128).bytes());
        assertArrayEquals(new byte[] {(byte) 0xFF, (byte) 0xFF, 0x7F}, new Wire.Writer().varInt(2_097_151).bytes());
        assertArrayEquals(new byte[] {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x0F},
                new Wire.Writer().varInt(-1).bytes());
    }

    @Test
    void varIntRoundTrips() {
        for (int value : new int[] {0, 1, 127, 128, 300, 70_000, Integer.MAX_VALUE, -1, Integer.MIN_VALUE}) {
            assertEquals(value, new Wire.Reader(new Wire.Writer().varInt(value).bytes()).varInt());
        }
    }

    @Test
    void stringIsByteLengthThenUtf8() {
        // "Привет" is 6 chars and 12 bytes: the prefix counts bytes, not chars.
        byte[] bytes = new Wire.Writer().string("Привет", 16).bytes();
        assertEquals(12, bytes[0]);
        assertEquals(13, bytes.length);
        assertEquals("Привет", new Wire.Reader(bytes).string(16));
    }

    @Test
    void refusesWhatTheOtherSideWouldReject() {
        assertThrows(IllegalArgumentException.class, () -> new Wire.Writer().string("x".repeat(65), 64));
        assertThrows(IllegalArgumentException.class, () -> new Wire.Writer().byteArray(new byte[11], 10));
        assertThrows(IllegalArgumentException.class, () -> new Wire.Reader(new byte[] {0x05, 'a'}).string(64));
        assertThrows(IllegalArgumentException.class, () -> new Wire.Reader(new byte[] {0x7F}).string(10));
        assertThrows(IllegalArgumentException.class, () -> new Wire.Reader(new byte[] {0x0B}).byteArray(10));
        assertThrows(IllegalArgumentException.class,
                () -> new Wire.Reader(new byte[] {(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80}).varInt());
        assertThrows(IllegalArgumentException.class, () -> new Wire.Reader(new byte[] {(byte) 0x80}).varInt());
    }

    @Test
    void stringCharLimitIsCheckedAfterDecoding() {
        // Within the byte bound (3 per char) but over the char limit.
        byte[] bytes = new Wire.Writer().string("abcdef", 6).bytes();
        assertThrows(IllegalArgumentException.class, () -> new Wire.Reader(bytes).string(5));
    }
}
