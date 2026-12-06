package land.webgui.protocol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Pages bound to every block of a type ({@code minecraft:lectern}) or of a tag
 * ({@code #minecraft:signs}), the same on the mod and on Paper.
 *
 * <p>A binding to one position wins over these, and these win over a bound item in the hand:
 * the caller asks this only for a block with no position binding.
 */
public final class BlockTypeRules {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    /** One binding, as the file keeps it. */
    public static final class Rule {
        /** {@code minecraft:lectern}, or {@code #minecraft:signs} for a tag. */
        public String block;
        /** Only in this dimension ({@code minecraft:the_nether}); empty or absent for any. */
        public String dimension;
        public String urlTemplate;
        public boolean cancelInteraction;

        public Rule() {}

        public Rule(String block, String dimension, String urlTemplate, boolean cancelInteraction) {
            this.block = block;
            this.dimension = dimension == null || dimension.isBlank() ? null : dimension;
            this.urlTemplate = urlTemplate;
            this.cancelInteraction = cancelInteraction;
        }

        public boolean isTag() {
            return block.startsWith("#");
        }

        boolean sameKey(String block, String dimension) {
            return this.block.equals(block) && java.util.Objects.equals(this.dimension, dimension);
        }
    }

    private static final class File {
        List<Rule> bindings = new ArrayList<>();
    }

    private final List<Rule> rules = new CopyOnWriteArrayList<>();

    /**
     * {@code lectern} as {@code minecraft:lectern} and {@code #signs} as {@code #minecraft:signs},
     * lowercased; null for what is not a block or tag id.
     */
    public static String normalize(String key) {
        if (key == null) {
            return null;
        }
        String k = key.trim().toLowerCase(Locale.ROOT);
        boolean tag = k.startsWith("#");
        if (tag) {
            k = k.substring(1);
        }
        if (!k.contains(":")) {
            k = "minecraft:" + k;
        }
        return ID.matcher(k).matches() ? (tag ? "#" : "") + k : null;
    }

    /** A dimension as {@code minecraft:the_nether}; null for any, or for what is not an id. */
    public static String normalizeDimension(String dimension) {
        if (dimension == null || dimension.isBlank()) {
            return null;
        }
        String d = normalize(dimension);
        return d == null || d.startsWith("#") ? null : d;
    }

    /**
     * The binding for a block, or null. One naming the block itself wins over one naming a tag
     * it is in, and one for this dimension wins over one for any; among equals, the first.
     *
     * @param blockId   the block's id, {@code minecraft:lectern}
     * @param inTag     whether the block is in a tag, asked with the tag's id without the {@code #}
     * @param dimension the dimension the block is in
     */
    public Rule match(String blockId, Predicate<String> inTag, String dimension) {
        Rule best = null;
        int bestScore = -1;
        for (Rule r : rules) {
            if (r.dimension != null && !r.dimension.equals(dimension)) {
                continue;
            }
            int score = (r.isTag() ? 0 : 2) + (r.dimension != null ? 1 : 0);
            if (score <= bestScore) {
                continue;
            }
            boolean hit = r.isTag() ? inTag.test(r.block.substring(1)) : r.block.equals(blockId);
            if (hit) {
                best = r;
                bestScore = score;
            }
        }
        return best;
    }

    /** Adds a binding, replacing the one for the same block or tag and dimension. */
    public void put(Rule rule) {
        rules.removeIf(r -> r.sameKey(rule.block, rule.dimension));
        rules.add(rule);
    }

    /** Removes the binding for a block or tag in a dimension (null: the one for any dimension); true when there was one. */
    public boolean remove(String block, String dimension) {
        return rules.removeIf(r -> r.sameKey(block, dimension));
    }

    public List<Rule> list() {
        return List.copyOf(rules);
    }

    public boolean isEmpty() {
        return rules.isEmpty();
    }

    /**
     * Replaces the bindings with the file's; none when there is no file.
     *
     * @return how many were read
     * @throws IOException when the file is there but cannot be read; the bindings are left as they were
     */
    public int load(Path path) throws IOException {
        List<Rule> read = new ArrayList<>();
        if (Files.isRegularFile(path)) {
            File file;
            try {
                file = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), File.class);
            } catch (JsonParseException e) {
                throw new IOException(e.getMessage(), e);
            }
            if (file != null && file.bindings != null) {
                for (Rule r : file.bindings) {
                    if (r == null || r.urlTemplate == null || r.urlTemplate.isBlank()) {
                        continue;
                    }
                    String block = normalize(r.block);
                    if (block == null) {
                        continue;
                    }
                    read.add(new Rule(block, normalizeDimension(r.dimension), r.urlTemplate.trim(), r.cancelInteraction));
                }
            }
        }
        rules.clear();
        rules.addAll(read);
        return read.size();
    }

    public void save(Path path) throws IOException {
        File file = new File();
        file.bindings.addAll(rules);
        Files.createDirectories(path.toAbsolutePath().getParent());
        Files.writeString(path, GSON.toJson(file), StandardCharsets.UTF_8);
    }
}
