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
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

/**
 * Pages bound to items by rule, the same on the mod and on Paper: by another plugin's item id in
 * the item's custom data, or by how the item looks. For items that are already out there, made by
 * other plugins, which cannot be given {@code webgui:url} one by one.
 *
 * <p>An item's own {@code webgui:url} comes first; these are asked only for an item without one.
 * The rules are checked in order and the first that matches wins. Every field a rule gives must
 * match.
 */
public final class ItemRules {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Pattern FORMATTING = Pattern.compile("(?i)§[0-9A-FK-ORX]");
    /** Where Bukkit's PersistentDataContainer lives in an item's custom data. */
    public static final String PDC = "PublicBukkitValues";

    /**
     * Item ids other plugins keep in custom data, in the order {@code /webgui bind item hand}
     * looks for them. A {@code namespace:key} is also looked up under {@link #PDC}.
     */
    public static final List<String> KNOWN_IDS = List.of(
            "executableitems:ei-id", // ExecutableItems
            "oraxen:id",             // Oraxen
            "nexo:id",               // Nexo
            "slimefun:slimefun_item", // Slimefun
            "zmenu:item-id",         // zMenu
            "itemsadder.id",         // ItemsAdder
            "MMOITEMS_ITEM_ID",      // MMOItems
            "ItemJoin Name");        // ItemJoin

    /** One rule, as the file keeps it. Absent fields match anything. */
    public static final class Rule {
        /** A path into the item's custom data, dots between steps: {@code executableitems:ei-id}, {@code itemsadder.id}. */
        public String tag;
        /** What the tag must be; absent: any value at all. */
        public String equals;
        /** {@code minecraft:compass}. */
        public String material;
        /** The item's custom name, colours left out, case ignored. */
        public String name;
        /** Text the custom name contains, case ignored. */
        public String nameContains;
        /** Text one line of the lore contains, case ignored. */
        public String lore;
        public Integer customModelData;
        /** The item model, 1.21.2 and later: {@code myserver:menu_book}. */
        public String itemModel;
        public String urlTemplate;
        /** Whether the item's own use (placing, eating, a compass pointing) is stopped. Default true. */
        public Boolean cancelInteraction;

        public boolean cancel() {
            return cancelInteraction == null || cancelInteraction;
        }

        /** Whether the rule matches on anything at all; one that does not would match every item. */
        boolean hasMatcher() {
            return tag != null || material != null || name != null || nameContains != null || lore != null
                    || customModelData != null || itemModel != null;
        }

        boolean sameMatcher(Rule o) {
            return Objects.equals(tag, o.tag) && Objects.equals(equals, o.equals)
                    && Objects.equals(material, o.material) && Objects.equals(name, o.name)
                    && Objects.equals(nameContains, o.nameContains) && Objects.equals(lore, o.lore)
                    && Objects.equals(customModelData, o.customModelData) && Objects.equals(itemModel, o.itemModel);
        }

        /** What the rule matches on, for a command's reply. */
        public String describe() {
            List<String> parts = new ArrayList<>();
            if (tag != null) parts.add(equals != null ? tag + "=" + equals : tag);
            if (material != null) parts.add(material);
            if (name != null) parts.add("name \"" + name + "\"");
            if (nameContains != null) parts.add("name contains \"" + nameContains + "\"");
            if (lore != null) parts.add("lore contains \"" + lore + "\"");
            if (customModelData != null) parts.add("model data " + customModelData);
            if (itemModel != null) parts.add("model " + itemModel);
            return String.join(", ", parts);
        }
    }

    /** What a rule needs to know of an item. */
    public interface Item {
        /** {@code minecraft:compass}. */
        String material();

        /** The custom name as plain text, or null for an item without one. */
        String name();

        /** The lore as plain text, one entry a line; empty for none. */
        List<String> lore();

        Integer customModelData();

        /** The item model, or null where there is none or the version has no such thing. */
        String itemModel();

        /** The string at this path in the item's custom data, or null. */
        String data(String... path);
    }

    /** A rule that matched, and the tag value it matched on (empty for a rule without a tag). */
    public record Match(Rule rule, String tagValue) {}

    private final List<Rule> rules = new CopyOnWriteArrayList<>();

    /** The first rule the item matches, or null. */
    public Match match(Item item) {
        if (rules.isEmpty()) {
            return null;
        }
        for (Rule r : rules) {
            String value = matches(r, item);
            if (value != null) {
                return new Match(r, value);
            }
        }
        return null;
    }

    /** The tag value when the rule matches the item ("" for a rule without a tag); null when it does not. */
    static String matches(Rule r, Item item) {
        String value = "";
        if (r.tag != null) {
            value = tagValue(item, r.tag);
            if (value == null || (r.equals != null && !r.equals.equals(value))) {
                return null;
            }
        }
        if (r.material != null && !r.material.equals(item.material())) {
            return null;
        }
        if (r.name != null || r.nameContains != null) {
            String name = item.name();
            if (name == null) {
                return null;
            }
            String plain = plain(name).toLowerCase(Locale.ROOT);
            if (r.name != null && !plain.equals(plain(r.name).toLowerCase(Locale.ROOT))) {
                return null;
            }
            if (r.nameContains != null && !plain.contains(plain(r.nameContains).toLowerCase(Locale.ROOT))) {
                return null;
            }
        }
        if (r.lore != null) {
            String wanted = plain(r.lore).toLowerCase(Locale.ROOT);
            boolean found = false;
            for (String line : item.lore()) {
                if (plain(line).toLowerCase(Locale.ROOT).contains(wanted)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return null;
            }
        }
        if (r.customModelData != null && !r.customModelData.equals(item.customModelData())) {
            return null;
        }
        if (r.itemModel != null && !r.itemModel.equals(item.itemModel())) {
            return null;
        }
        return value;
    }

    /**
     * The value at a tag path, or null: {@code a.b} is {@code a} then {@code b}; a single
     * {@code namespace:key} is also looked for under {@link #PDC}, where a plugin's
     * PersistentDataContainer keeps it. Blank counts as absent.
     */
    public static String tagValue(Item item, String tag) {
        String[] path = tag.split("\\.");
        String v = item.data(path);
        if ((v == null || v.isBlank()) && path.length == 1 && tag.indexOf(':') > 0) {
            v = item.data(PDC, tag);
        }
        return v == null || v.isBlank() ? null : v;
    }

    /** Text without its § colour and format codes, trimmed. */
    public static String plain(String text) {
        return text == null ? "" : FORMATTING.matcher(text).replaceAll("").trim();
    }

    /** {@code COMPASS} or {@code compass} as {@code minecraft:compass}. */
    public static String normalizeMaterial(String material) {
        String m = material.trim().toLowerCase(Locale.ROOT);
        return m.contains(":") ? m : "minecraft:" + m;
    }

    /**
     * A rule for the item in a player's hand: another plugin's id when the item has one, which
     * nobody can fake on an anvil; otherwise its material and custom name.
     */
    public static Rule suggest(Item item, String urlTemplate, boolean cancelInteraction) {
        Rule r = new Rule();
        for (String known : KNOWN_IDS) {
            String v = tagValue(item, known);
            if (v != null) {
                r.tag = known;
                r.equals = v;
                break;
            }
        }
        if (r.tag == null) {
            r.material = item.material();
            String name = item.name();
            if (name != null && !plain(name).isEmpty()) {
                r.name = plain(name);
            }
        }
        r.urlTemplate = urlTemplate;
        r.cancelInteraction = cancelInteraction;
        return r;
    }

    /** Adds a rule at the end, or in place of one that matches on exactly the same. */
    public void put(Rule rule) {
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).sameMatcher(rule)) {
                rules.set(i, rule);
                return;
            }
        }
        rules.add(rule);
    }

    /** Removes the first rule the item matches; returns it, or null. */
    public Rule removeMatching(Item item) {
        for (Rule r : rules) {
            if (matches(r, item) != null) {
                rules.remove(r);
                return r;
            }
        }
        return null;
    }

    /** Removes the rule at a position counted from 1, as {@code bind item list} numbers them; null for none. */
    public Rule remove(int number) {
        if (number < 1 || number > rules.size()) {
            return null;
        }
        return rules.remove(number - 1);
    }

    public List<Rule> list() {
        return List.copyOf(rules);
    }

    public boolean isEmpty() {
        return rules.isEmpty();
    }

    /**
     * Replaces the rules with the file's; none when there is no file. A rule without a URL, or
     * one that would match every item, is skipped.
     *
     * @return how many were read
     * @throws IOException when the file is there but cannot be read; the rules are left as they were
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
                    clean(r);
                    if (r.hasMatcher()) {
                        read.add(r);
                    }
                }
            }
        }
        rules.clear();
        rules.addAll(read);
        return read.size();
    }

    private static void clean(Rule r) {
        r.urlTemplate = r.urlTemplate.trim();
        r.tag = blankToNull(r.tag);
        r.material = blankToNull(r.material);
        if (r.material != null) {
            r.material = normalizeMaterial(r.material);
        }
        r.name = blankToNull(r.name);
        r.nameContains = blankToNull(r.nameContains);
        r.lore = blankToNull(r.lore);
        r.itemModel = blankToNull(r.itemModel);
        if (r.itemModel != null) {
            r.itemModel = normalizeMaterial(r.itemModel);
        }
        if (r.tag == null) {
            r.equals = null;
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    public void save(Path path) throws IOException {
        File file = new File();
        file.bindings.addAll(rules);
        Files.createDirectories(path.toAbsolutePath().getParent());
        Files.writeString(path, GSON.toJson(file), StandardCharsets.UTF_8);
    }

    private static final class File {
        List<Rule> bindings = new ArrayList<>();
    }
}
