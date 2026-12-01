package land.webgui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import land.webgui.font.TtfWriter;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
//? if >=1.21.5 {
import net.minecraft.resources.Identifier;
//? } else {
/*import net.minecraft.resources.ResourceLocation;
*///? }

/**
 * The game's own font, as a TrueType file a page can use.
 *
 * <p>The game draws text from bitmap sheets: a PNG per script, cut into a grid, described by
 * {@code font/*.json}. A browser takes vector fonts only, so this reads the same sheets and
 * turns every lit pixel into a square — merged into runs along each row — in a font built on
 * the spot. A pixel is an eighth of an em, so at a font size that is a multiple of eight every
 * square lands on whole device pixels and the text is as crisp as the game's.
 *
 * <p>Built from whatever the resource manager has, so a resource pack that changes the font
 * changes this one too. Cached until the enabled packs change.
 *
 * <p>The unifont provider, the game's fallback for the rest of Unicode, is left out: it is a
 * hex dump of tens of thousands of glyphs, and a browser falls back to a font of its own for a
 * character a font lacks anyway.
 */
public final class WebGUIGameFont {

    /** The family name the stylesheet declares. */
    public static final String FAMILY = "Minecraft";
    /** Font units per pixel of an 8-pixel-tall glyph; eight of them make the em. */
    private static final int UNIT = 128;
    private static final int EM = 8 * UNIT;
    /** The game's line is 9 pixels: 7 above the baseline, 2 below. */
    private static final int ASCENDER = 7 * UNIT;
    private static final int DESCENDER = -2 * UNIT;
    /** A provider chain that refers to itself must not hang the page server. */
    private static final int MAX_DEPTH = 8;

    private static String cachedKey;
    private static byte[] cachedFont;

    private WebGUIGameFont() {}

    /** The stylesheet that declares the font, pointing at {@code minecraft.ttf} beside it. */
    public static byte[] stylesheet() {
        String css = "@font-face {\n"
                + "  font-family: \"" + FAMILY + "\";\n"
                + "  src: url(\"minecraft.ttf\") format(\"truetype\");\n"
                + "  font-weight: 400;\n"
                + "  font-style: normal;\n"
                + "  font-display: block;\n"
                + "}\n";
        return css.getBytes(StandardCharsets.UTF_8);
    }

    /** The font, built on first use and again whenever the enabled resource packs change. */
    public static synchronized byte[] font() throws Exception {
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        String key = resources.listPacks().map(PackResources::packId).collect(Collectors.joining("|"));
        if (cachedFont != null && key.equals(cachedKey)) {
            return cachedFont;
        }
        TtfWriter writer = new TtfWriter(FAMILY, EM, ASCENDER, DESCENDER);
        readFont(resources, "minecraft", "default", writer, new HashSet<>(), 0);
        cachedFont = writer.write();
        cachedKey = key;
        WebGUIMod.LOGGER.info("webgui: built the game font for pages, {} characters", writer.size());
        return cachedFont;
    }

    /**
     * Adds every glyph of one font definition, the highest-priority pack's providers first:
     * a pack that redraws a character wins, and characters it leaves alone keep the game's.
     */
    private static void readFont(ResourceManager resources, String namespace, String name,
                                 TtfWriter writer, Set<String> seen, int depth) throws Exception {
        if (depth > MAX_DEPTH || !seen.add(namespace + ":" + name)) {
            return;
        }
        List<Resource> stack = new ArrayList<>(resources.getResourceStack(id(namespace, "font/" + name + ".json")));
        java.util.Collections.reverse(stack);
        for (Resource resource : stack) {
            JsonObject json;
            try (InputStream in = resource.open()) {
                json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            }
            JsonArray providers = json.has("providers") ? json.getAsJsonArray("providers") : new JsonArray();
            for (JsonElement element : providers) {
                JsonObject provider = element.getAsJsonObject();
                if (onlyForUniform(provider)) {
                    continue;
                }
                String type = provider.has("type") ? provider.get("type").getAsString() : "";
                switch (type) {
                    case "reference" -> {
                        String[] ref = split(provider.get("id").getAsString());
                        readFont(resources, ref[0], ref[1], writer, seen, depth + 1);
                    }
                    case "space" -> readSpace(provider, writer);
                    case "bitmap" -> readBitmap(resources, provider, writer);
                    default -> { } // unihex, ttf: see the class comment
                }
            }
        }
    }

    /** Providers for the "Force Unicode Font" option, which is off unless the player turns it on. */
    private static boolean onlyForUniform(JsonObject provider) {
        if (!provider.has("filter") || !provider.get("filter").isJsonObject()) {
            return false;
        }
        JsonElement uniform = provider.getAsJsonObject("filter").get("uniform");
        return uniform != null && uniform.getAsBoolean();
    }

    private static void readSpace(JsonObject provider, TtfWriter writer) {
        JsonObject advances = provider.getAsJsonObject("advances");
        for (var entry : advances.entrySet()) {
            int codepoint = entry.getKey().codePointAt(0);
            int advance = Math.round(entry.getValue().getAsFloat() * UNIT);
            writer.add(codepoint, new TtfWriter.Glyph(advance, List.of()));
        }
    }

    /**
     * One sheet. The game's arithmetic, so the widths match: a glyph is as wide as its
     * rightmost column with any pixel in it, scaled from the sheet to the provider's height,
     * plus one pixel of spacing.
     */
    private static void readBitmap(ResourceManager resources, JsonObject provider, TtfWriter writer) throws Exception {
        String[] file = split(provider.get("file").getAsString());
        var resource = resources.getResource(id(file[0], "textures/" + file[1]));
        if (resource.isEmpty()) {
            return;
        }
        BufferedImage sheet;
        try (InputStream in = resource.get().open()) {
            sheet = ImageIO.read(in);
        }
        if (sheet == null) {
            return;
        }
        JsonArray rows = provider.getAsJsonArray("chars");
        int height = provider.has("height") ? provider.get("height").getAsInt() : 8;
        int ascent = provider.get("ascent").getAsInt();
        int columns = rows.size() == 0 ? 0 : rows.get(0).getAsString().codePointCount(0, rows.get(0).getAsString().length());
        if (columns == 0) {
            return;
        }
        int cellWidth = sheet.getWidth() / columns;
        int cellHeight = sheet.getHeight() / rows.size();
        double scale = (double) height / cellHeight;

        for (int row = 0; row < rows.size(); row++) {
            int[] codepoints = rows.get(row).getAsString().codePoints().toArray();
            for (int col = 0; col < codepoints.length && col < columns; col++) {
                int codepoint = codepoints[col];
                if (codepoint == 0 || codepoint == ' ') {
                    continue; // an empty cell, or a space the space provider already sized
                }
                int left = col * cellWidth;
                int top = row * cellHeight;
                int width = litWidth(sheet, left, top, cellWidth, cellHeight);
                int advance = (int) (0.5 + width * scale) + 1;
                List<TtfWriter.Rect> rects = new ArrayList<>();
                for (int y = 0; y < cellHeight; y++) {
                    int runStart = -1;
                    for (int x = 0; x <= width; x++) {
                        boolean lit = x < width && lit(sheet.getRGB(left + x, top + y));
                        if (lit && runStart < 0) {
                            runStart = x;
                        } else if (!lit && runStart >= 0) {
                            rects.add(new TtfWriter.Rect(
                                    units(runStart * scale), units(ascent - (y + 1) * scale),
                                    units(x * scale), units(ascent - y * scale)));
                            runStart = -1;
                        }
                    }
                }
                writer.add(codepoint, new TtfWriter.Glyph(units(advance), rects));
            }
        }
    }

    private static int litWidth(BufferedImage sheet, int left, int top, int w, int h) {
        for (int x = w - 1; x >= 0; x--) {
            for (int y = 0; y < h; y++) {
                if ((sheet.getRGB(left + x, top + y) >>> 24) != 0) {
                    return x + 1;
                }
            }
        }
        return 0;
    }

    /** Half-transparent counts as lit: a pack that antialiases its sheet keeps its shapes. */
    private static boolean lit(int argb) {
        return (argb >>> 24) >= 0x80;
    }

    private static int units(double pixels) {
        return (int) Math.round(pixels * UNIT);
    }

    private static String[] split(String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? new String[] {"minecraft", id} : new String[] {id.substring(0, colon), id.substring(colon + 1)};
    }

    //? if >=1.21.5 {
    private static Identifier id(String namespace, String path) {
        return Identifier.fromNamespaceAndPath(namespace, path);
    }
    //? } else if >=1.21 {
    /*private static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }
    *///? } else {
    /*private static ResourceLocation id(String namespace, String path) {
        return new ResourceLocation(namespace, path);
    }
    *///? }
}
