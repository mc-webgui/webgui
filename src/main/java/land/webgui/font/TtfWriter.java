package land.webgui.font;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Writes a TrueType font whose glyphs are made of rectangles.
 *
 * <p>That is all a pixel font needs, and it keeps the format to its simplest corner: every
 * point is on the curve, there are no hints, no composites and no kerning. What is left is the
 * ten tables a browser insists on, laid out the way Chromium's font sanitiser expects — it
 * rejects a font over a wrong count or an unsorted table directory, and a rejected font is
 * silently replaced by the fallback, which is the failure this class exists to avoid.
 *
 * <p>Coordinates are font units, y up, baseline at 0.
 */
public final class TtfWriter {

    /** One filled rectangle of a glyph, in font units: x0 &lt; x1, y0 &lt; y1. */
    public record Rect(int x0, int y0, int x1, int y1) {}

    /** One glyph: how far it advances, and what it is made of (nothing, for a space). */
    public record Glyph(int advance, List<Rect> rects) {}

    /** 2026-01-01, in the format's seconds since 1904. */
    private static final long CREATED = 2_082_844_800L + 1_767_225_600L;

    private final String family;
    private final int unitsPerEm;
    private final int ascender;
    private final int descender;
    private final Map<Integer, Glyph> glyphs = new TreeMap<>();

    /**
     * @param ascender  above the baseline, positive
     * @param descender below the baseline, negative
     */
    public TtfWriter(String family, int unitsPerEm, int ascender, int descender) {
        this.family = family;
        this.unitsPerEm = unitsPerEm;
        this.ascender = ascender;
        this.descender = descender;
    }

    /** Adds a character. Only the Basic Multilingual Plane is written; others are ignored. */
    public void add(int codepoint, Glyph glyph) {
        if (codepoint > 0 && codepoint <= 0xFFFF && (codepoint < 0xD800 || codepoint > 0xDFFF)) {
            glyphs.putIfAbsent(codepoint, glyph);
        }
    }

    public int size() {
        return glyphs.size();
    }

    public byte[] write() {
        // Glyph 0 is .notdef, an empty box with an advance; the rest follow in code point
        // order, which is what lets the cmap describe them as runs.
        List<Integer> codes = new ArrayList<>(glyphs.keySet());
        List<Glyph> ordered = new ArrayList<>();
        int notdefAdvance = unitsPerEm / 2;
        ordered.add(new Glyph(notdefAdvance, List.of()));
        for (int code : codes) {
            ordered.add(glyphs.get(code));
        }
        int numGlyphs = ordered.size();

        // glyf, loca, hmtx, and the totals other tables report.
        ByteArrayOutputStream glyf = new ByteArrayOutputStream();
        int[] loca = new int[numGlyphs + 1];
        ByteBuffer hmtx = ByteBuffer.allocate(numGlyphs * 4);
        int xMin = Integer.MAX_VALUE, yMin = Integer.MAX_VALUE, xMax = Integer.MIN_VALUE, yMax = Integer.MIN_VALUE;
        int maxPoints = 0, maxContours = 0, advanceMax = 0;
        int minLsb = Integer.MAX_VALUE, minRsb = Integer.MAX_VALUE, maxExtent = Integer.MIN_VALUE;
        long advanceSum = 0;
        for (int i = 0; i < numGlyphs; i++) {
            Glyph g = ordered.get(i);
            loca[i] = glyf.size();
            int gx0 = 0, gy0 = 0, gx1 = 0, gy1 = 0;
            if (!g.rects().isEmpty()) {
                gx0 = Integer.MAX_VALUE; gy0 = Integer.MAX_VALUE; gx1 = Integer.MIN_VALUE; gy1 = Integer.MIN_VALUE;
                for (Rect r : g.rects()) {
                    gx0 = Math.min(gx0, r.x0()); gy0 = Math.min(gy0, r.y0());
                    gx1 = Math.max(gx1, r.x1()); gy1 = Math.max(gy1, r.y1());
                }
                writeGlyph(glyf, g.rects(), gx0, gy0, gx1, gy1);
                xMin = Math.min(xMin, gx0); yMin = Math.min(yMin, gy0);
                xMax = Math.max(xMax, gx1); yMax = Math.max(yMax, gy1);
                maxPoints = Math.max(maxPoints, g.rects().size() * 4);
                maxContours = Math.max(maxContours, g.rects().size());
                minLsb = Math.min(minLsb, gx0);
                minRsb = Math.min(minRsb, g.advance() - gx1);
                maxExtent = Math.max(maxExtent, gx1);
            }
            hmtx.putShort((short) g.advance());
            hmtx.putShort((short) gx0);
            advanceMax = Math.max(advanceMax, g.advance());
            advanceSum += g.advance();
        }
        loca[numGlyphs] = glyf.size();
        if (xMin == Integer.MAX_VALUE) {
            xMin = yMin = xMax = yMax = 0;
            minLsb = minRsb = maxExtent = 0;
        }

        Map<String, byte[]> tables = new TreeMap<>();
        tables.put("glyf", glyf.toByteArray());
        tables.put("loca", loca(loca));
        tables.put("hmtx", hmtx.array());
        tables.put("head", head(xMin, yMin, xMax, yMax));
        tables.put("hhea", hhea(advanceMax, minLsb, minRsb, maxExtent, numGlyphs));
        tables.put("maxp", maxp(numGlyphs, maxPoints, maxContours));
        tables.put("OS/2", os2((int) (advanceSum / numGlyphs), codes));
        tables.put("name", name());
        tables.put("post", post());
        tables.put("cmap", cmap(codes));
        return assemble(tables);
    }

    // --- glyf ------------------------------------------------------------------------------

    private static void writeGlyph(ByteArrayOutputStream out, List<Rect> rects, int x0, int y0, int x1, int y1) {
        int n = rects.size();
        ByteBuffer b = ByteBuffer.allocate(10 + 2 * n + 2 + 4 * n + 8 * n * 2);
        b.putShort((short) n);
        b.putShort((short) x0).putShort((short) y0).putShort((short) x1).putShort((short) y1);
        for (int i = 0; i < n; i++) {
            b.putShort((short) (i * 4 + 3)); // endPtsOfContours
        }
        b.putShort((short) 0); // no instructions
        for (int i = 0; i < n * 4; i++) {
            b.put((byte) 0x01); // on curve, coordinates as signed 16-bit deltas
        }
        // Clockwise, which is outside in TrueType: up the left edge, across the top, down the right.
        int px = 0;
        for (Rect r : rects) {
            for (int x : new int[] {r.x0(), r.x0(), r.x1(), r.x1()}) {
                b.putShort((short) (x - px));
                px = x;
            }
        }
        int py = 0;
        for (Rect r : rects) {
            for (int y : new int[] {r.y0(), r.y1(), r.y1(), r.y0()}) {
                b.putShort((short) (y - py));
                py = y;
            }
        }
        out.write(b.array(), 0, b.position());
        while (out.size() % 4 != 0) {
            out.write(0);
        }
    }

    private static byte[] loca(int[] offsets) {
        ByteBuffer b = ByteBuffer.allocate(offsets.length * 4);
        for (int o : offsets) {
            b.putInt(o);
        }
        return b.array();
    }

    // --- the small fixed tables ------------------------------------------------------------

    private byte[] head(int xMin, int yMin, int xMax, int yMax) {
        ByteBuffer b = ByteBuffer.allocate(54);
        b.putInt(0x00010000);            // version
        b.putInt(0x00010000);            // fontRevision
        b.putInt(0);                     // checkSumAdjustment, filled in by assemble
        b.putInt(0x5F0F3CF5);            // magic
        b.putShort((short) 0x000B);      // baseline at 0, lsb at 0, integer scaling
        b.putShort((short) unitsPerEm);
        // created, modified: seconds since 1904. Fixed, so the same sheets give the same bytes.
        b.putLong(CREATED).putLong(CREATED);
        b.putShort((short) xMin).putShort((short) yMin).putShort((short) xMax).putShort((short) yMax);
        b.putShort((short) 0);           // macStyle
        b.putShort((short) 8);           // lowestRecPPEM
        b.putShort((short) 2);           // fontDirectionHint
        b.putShort((short) 1);           // indexToLocFormat: long
        b.putShort((short) 0);           // glyphDataFormat
        return b.array();
    }

    private byte[] hhea(int advanceMax, int minLsb, int minRsb, int maxExtent, int numGlyphs) {
        ByteBuffer b = ByteBuffer.allocate(36);
        b.putInt(0x00010000);
        b.putShort((short) ascender).putShort((short) descender).putShort((short) 0);
        b.putShort((short) advanceMax);
        b.putShort((short) minLsb).putShort((short) minRsb).putShort((short) maxExtent);
        b.putShort((short) 1).putShort((short) 0).putShort((short) 0); // caret: vertical
        b.putLong(0);                                                    // reserved
        b.putShort((short) 0);                                           // metricDataFormat
        b.putShort((short) numGlyphs);                                   // every glyph has its own metric
        return b.array();
    }

    private static byte[] maxp(int numGlyphs, int maxPoints, int maxContours) {
        ByteBuffer b = ByteBuffer.allocate(32);
        b.putInt(0x00010000);
        b.putShort((short) numGlyphs);
        b.putShort((short) maxPoints).putShort((short) maxContours);
        b.putShort((short) 0).putShort((short) 0); // composites
        b.putShort((short) 2);                     // maxZones
        // twilight points, storage, function defs, instruction defs, stack, instruction
        // size, component elements, component depth: none of it, no hints and no composites.
        for (int i = 0; i < 8; i++) {
            b.putShort((short) 0);
        }
        return b.array();
    }

    private byte[] os2(int avgWidth, List<Integer> codes) {
        ByteBuffer b = ByteBuffer.allocate(96);
        int em = unitsPerEm;
        b.putShort((short) 4);                         // version
        b.putShort((short) avgWidth);
        b.putShort((short) 400).putShort((short) 5);   // regular, normal width
        b.putShort((short) 0);                         // fsType: installable
        b.putShort((short) (em / 2)).putShort((short) (em / 2)).putShort((short) 0).putShort((short) (em / 8)); // subscript
        b.putShort((short) (em / 2)).putShort((short) (em / 2)).putShort((short) 0).putShort((short) (em / 2)); // superscript
        b.putShort((short) (em / 8)).putShort((short) (ascender / 2)); // strikeout
        b.putShort((short) 0);                         // sFamilyClass
        b.put(new byte[10]);                           // panose
        b.putInt(0x00000003).putInt(0).putInt(0).putInt(0); // Basic Latin, Latin-1
        b.put("WGUI".getBytes(StandardCharsets.US_ASCII));
        b.putShort((short) 0x0040);                    // fsSelection: REGULAR
        b.putShort((short) (codes.isEmpty() ? 0x20 : codes.get(0)));
        b.putShort((short) (codes.isEmpty() ? 0x20 : codes.get(codes.size() - 1)));
        b.putShort((short) ascender).putShort((short) descender).putShort((short) 0); // typo
        b.putShort((short) ascender).putShort((short) -descender);                    // win
        b.putInt(1).putInt(0);                         // code page: Latin 1
        b.putShort((short) (ascender * 5 / 7)).putShort((short) ascender);            // x-height, cap height
        b.putShort((short) 0).putShort((short) 0x20).putShort((short) 0);
        return b.array();
    }

    private byte[] name() {
        String[] values = {
                null, family, "Regular", family + " Regular (WebGUI)", family + " Regular",
                "Version 1.0", family.replaceAll("[^A-Za-z0-9]", "") + "-Regular"};
        List<byte[]> strings = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();
        for (int id = 1; id < values.length; id++) {
            ids.add(id);
            strings.add(values[id].getBytes(StandardCharsets.UTF_16BE));
        }
        int count = ids.size();
        int storageOffset = 6 + 12 * count;
        ByteBuffer b = ByteBuffer.allocate(storageOffset + strings.stream().mapToInt(s -> s.length).sum());
        b.putShort((short) 0).putShort((short) count).putShort((short) storageOffset);
        int offset = 0;
        for (int i = 0; i < count; i++) {
            // Windows, Unicode BMP, US English: sorted by platform, encoding, language, name id.
            b.putShort((short) 3).putShort((short) 1).putShort((short) 0x0409).putShort((short) (int) ids.get(i));
            b.putShort((short) strings.get(i).length).putShort((short) offset);
            offset += strings.get(i).length;
        }
        for (byte[] s : strings) {
            b.put(s);
        }
        return b.array();
    }

    private byte[] post() {
        ByteBuffer b = ByteBuffer.allocate(32);
        b.putInt(0x00030000);              // no glyph names
        b.putInt(0);                       // italicAngle
        b.putShort((short) (descender / 2)).putShort((short) (unitsPerEm / 8)); // underline
        b.putInt(0);                       // isFixedPitch
        b.putInt(0).putInt(0).putInt(0).putInt(0);
        return b.array();
    }

    // --- cmap ------------------------------------------------------------------------------

    /** Format 4: runs of consecutive code points map to consecutive glyphs, one segment each. */
    private static byte[] cmap(List<Integer> codes) {
        List<int[]> segments = new ArrayList<>(); // start, end, firstGlyph
        for (int i = 0; i < codes.size(); i++) {
            int code = codes.get(i);
            int glyph = i + 1;
            int[] last = segments.isEmpty() ? null : segments.get(segments.size() - 1);
            if (last != null && last[1] == code - 1) {
                last[1] = code;
            } else {
                segments.add(new int[] {code, code, glyph});
            }
        }
        segments.add(new int[] {0xFFFF, 0xFFFF, -1});
        int segCount = segments.size();
        int searchRange = 2 * Integer.highestOneBit(segCount);
        int entrySelector = Integer.numberOfTrailingZeros(Integer.highestOneBit(segCount));
        int length = 16 + segCount * 8;
        ByteBuffer b = ByteBuffer.allocate(4 + 8 + length);
        b.putShort((short) 0).putShort((short) 1);                    // version, one subtable
        b.putShort((short) 3).putShort((short) 1).putInt(12);         // Windows Unicode BMP
        b.putShort((short) 4).putShort((short) length).putShort((short) 0);
        b.putShort((short) (segCount * 2)).putShort((short) searchRange)
                .putShort((short) entrySelector).putShort((short) (segCount * 2 - searchRange));
        for (int[] s : segments) {
            b.putShort((short) s[1]);
        }
        b.putShort((short) 0);
        for (int[] s : segments) {
            b.putShort((short) s[0]);
        }
        for (int[] s : segments) {
            // The final segment maps 0xFFFF to glyph 0, as the format requires.
            b.putShort((short) (s[2] < 0 ? 1 : (s[2] - s[0]) & 0xFFFF));
        }
        for (int i = 0; i < segCount; i++) {
            b.putShort((short) 0); // idRangeOffset: deltas only
        }
        return b.array();
    }

    // --- the file --------------------------------------------------------------------------

    private static byte[] assemble(Map<String, byte[]> tables) {
        int numTables = tables.size();
        int searchRange = 16 * Integer.highestOneBit(numTables);
        int entrySelector = Integer.numberOfTrailingZeros(Integer.highestOneBit(numTables));
        int offset = 12 + 16 * numTables;
        int total = offset;
        for (byte[] t : tables.values()) {
            total += (t.length + 3) & ~3;
        }
        ByteBuffer out = ByteBuffer.allocate(total);
        out.putInt(0x00010000).putShort((short) numTables).putShort((short) searchRange)
                .putShort((short) entrySelector).putShort((short) (numTables * 16 - searchRange));
        int headOffset = 0;
        // TreeMap order is the byte order the directory has to be sorted in: "OS/2" before "cmap".
        for (Map.Entry<String, byte[]> e : tables.entrySet()) {
            byte[] t = e.getValue();
            out.put(e.getKey().getBytes(StandardCharsets.US_ASCII));
            out.putInt((int) checksum(t));
            out.putInt(offset).putInt(t.length);
            if (e.getKey().equals("head")) {
                headOffset = offset;
            }
            offset += (t.length + 3) & ~3;
        }
        for (byte[] t : tables.values()) {
            out.put(t);
            while (out.position() % 4 != 0) {
                out.put((byte) 0);
            }
        }
        byte[] font = out.array();
        long adjustment = (0xB1B0AFBAL - checksum(font)) & 0xFFFFFFFFL;
        ByteBuffer.wrap(font).putInt(headOffset + 8, (int) adjustment);
        return font;
    }

    private static long checksum(byte[] data) {
        long sum = 0;
        for (int i = 0; i < data.length; i += 4) {
            long word = 0;
            for (int j = 0; j < 4; j++) {
                word = (word << 8) | (i + j < data.length ? data[i + j] & 0xFF : 0);
            }
            sum = (sum + word) & 0xFFFFFFFFL;
        }
        return sum;
    }
}
