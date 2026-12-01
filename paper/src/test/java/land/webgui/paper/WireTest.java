package land.webgui.paper;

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
    void stringIsByteLengthThenUtf8() {
        // "Привет" is 6 chars and 12 bytes: the prefix counts bytes, not chars.
        byte[] bytes = new Wire.Writer().string("Привет", 16).bytes();
        assertEquals(12, bytes[0]);
        assertEquals(13, bytes.length);
    }

    @Test
    void openWebRoundTrips() {
        byte[] payload = new Wire.Writer()
                .varInt(WebGUIPaper.PROTOCOL_VERSION)
                .varInt(WebGUIPaper.MODE_HUD)
                .string("https://example.com/?q=ü", WebGUIPaper.MAX_URL_LENGTH)
                .bytes();
        var reader = new Wire.Reader(payload);
        assertEquals(WebGUIPaper.PROTOCOL_VERSION, reader.varInt());
        assertEquals(WebGUIPaper.MODE_HUD, reader.varInt());
        assertEquals("https://example.com/?q=ü", reader.string(WebGUIPaper.MAX_URL_LENGTH));
    }

    @Test
    void refusesWhatTheClientWouldReject() {
        assertThrows(IllegalArgumentException.class, () -> new Wire.Writer().string("x".repeat(65), 64));
        assertThrows(IllegalArgumentException.class, () -> new Wire.Reader(new byte[] {0x05, 'a'}).string(64));
        assertThrows(IllegalArgumentException.class,
                () -> new Wire.Reader(new byte[] {(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80}).varInt());
    }
}
