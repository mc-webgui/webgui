package land.webgui.font;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The structure a browser checks before it will use a font. Chromium's sanitiser drops a font
 * that gets any of this wrong, and the page silently shows the fallback instead, so these are
 * the properties worth pinning rather than the bytes.
 */
class TtfWriterTest {

    private static final int UNIT = 128;

    private static byte[] sample() {
        TtfWriter w = new TtfWriter("Minecraft", 8 * UNIT, 7 * UNIT, -2 * UNIT);
        w.add(' ', new TtfWriter.Glyph(4 * UNIT, List.of()));
        // An "L": a column and a foot.
        w.add('L', new TtfWriter.Glyph(5 * UNIT, List.of(
                new TtfWriter.Rect(0, UNIT, UNIT, 7 * UNIT),
                new TtfWriter.Rect(0, 0, 4 * UNIT, UNIT))));
        w.add('M', new TtfWriter.Glyph(6 * UNIT, List.of(new TtfWriter.Rect(0, 0, 5 * UNIT, 7 * UNIT))));
        w.add('Я', new TtfWriter.Glyph(6 * UNIT, List.of(new TtfWriter.Rect(0, 0, 5 * UNIT, 7 * UNIT))));
        w.add(0x1F600, new TtfWriter.Glyph(UNIT, List.of())); // outside the BMP: left out
        return w.write();
    }

    private static Map<String, int[]> directory(byte[] font) {
        ByteBuffer b = ByteBuffer.wrap(font);
        int numTables = b.getShort(4) & 0xFFFF;
        Map<String, int[]> tables = new LinkedHashMap<>();
        for (int i = 0; i < numTables; i++) {
            int at = 12 + 16 * i;
            String tag = new String(font, at, 4, StandardCharsets.US_ASCII);
            tables.put(tag, new int[] {b.getInt(at + 4), b.getInt(at + 8), b.getInt(at + 12)});
        }
        return tables;
    }

    private static long checksum(byte[] data, int offset, int length) {
        long sum = 0;
        for (int i = 0; i < length; i += 4) {
            long word = 0;
            for (int j = 0; j < 4; j++) {
                int k = offset + i + j;
                word = (word << 8) | (i + j < length && k < data.length ? data[k] & 0xFF : 0);
            }
            sum = (sum + word) & 0xFFFFFFFFL;
        }
        return sum;
    }

    @Test
    void hasTheRequiredTablesInSortedOrder() {
        Map<String, int[]> tables = directory(sample());
        assertEquals(List.of("OS/2", "cmap", "glyf", "head", "hhea", "hmtx", "loca", "maxp", "name", "post"),
                List.copyOf(tables.keySet()));
    }

    @Test
    void checksumsAreRight() {
        byte[] font = sample();
        for (Map.Entry<String, int[]> e : directory(font).entrySet()) {
            int[] t = e.getValue();
            long expected = checksum(font, t[1], t[2]);
            if (e.getKey().equals("head")) {
                // Computed with checkSumAdjustment counted as zero.
                expected = (expected - (ByteBuffer.wrap(font).getInt(t[1] + 8) & 0xFFFFFFFFL)) & 0xFFFFFFFFL;
            }
            assertEquals(expected, t[0] & 0xFFFFFFFFL, e.getKey());
            assertEquals(0, t[1] % 4, e.getKey() + " offset is 4-byte aligned");
        }
        assertEquals(0xB1B0AFBAL, checksum(font, 0, font.length), "whole-file checksum");
    }

    @Test
    void countsAgreeAcrossTables() {
        byte[] font = sample();
        Map<String, int[]> t = directory(font);
        ByteBuffer b = ByteBuffer.wrap(font);
        int numGlyphs = b.getShort(t.get("maxp")[1] + 4) & 0xFFFF;
        assertEquals(5, numGlyphs, ".notdef, space, L, M, Я");
        assertEquals(numGlyphs, b.getShort(t.get("hhea")[1] + 34) & 0xFFFF, "numberOfHMetrics");
        assertEquals(numGlyphs * 4, t.get("hmtx")[2]);
        assertEquals((numGlyphs + 1) * 4, t.get("loca")[2], "long loca");
        assertEquals(b.getInt(t.get("loca")[1] + numGlyphs * 4), t.get("glyf")[2], "last loca entry ends glyf");
        assertEquals(2, b.getShort(t.get("maxp")[1] + 8) & 0xFFFF, "maxContours: the L");
    }

    @Test
    void cmapMapsCharactersToTheirGlyphs() {
        byte[] font = sample();
        ByteBuffer b = ByteBuffer.wrap(font);
        int sub = directory(font).get("cmap")[1] + 12;
        assertEquals(4, b.getShort(sub) & 0xFFFF, "format 4");
        int segCount = (b.getShort(sub + 6) & 0xFFFF) / 2;
        int ends = sub + 14;
        int starts = ends + segCount * 2 + 2;
        int deltas = starts + segCount * 2;
        Map<Integer, Integer> map = new LinkedHashMap<>();
        for (int s = 0; s < segCount; s++) {
            int end = b.getShort(ends + s * 2) & 0xFFFF;
            int start = b.getShort(starts + s * 2) & 0xFFFF;
            int delta = b.getShort(deltas + s * 2);
            for (int c = start; c <= end; c++) {
                map.put(c, (c + delta) & 0xFFFF);
            }
        }
        // Glyphs follow code point order after .notdef.
        assertEquals(1, map.get((int) ' '));
        assertEquals(2, map.get((int) 'L'));
        assertEquals(3, map.get((int) 'M'));
        assertEquals(4, map.get((int) 'Я'));
        assertEquals(0, map.get(0xFFFF), "the closing segment maps to .notdef");
        assertTrue(map.keySet().stream().noneMatch(c -> c > 0xFFFF));
    }
}
