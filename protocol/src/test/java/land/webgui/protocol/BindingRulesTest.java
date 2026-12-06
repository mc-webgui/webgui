package land.webgui.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BindingRulesTest {

    // --- block types -------------------------------------------------------------------------

    @Test
    void blockIdsAreNormalized() {
        assertEquals("minecraft:lectern", BlockTypeRules.normalize("LECTERN"));
        assertEquals("#minecraft:signs", BlockTypeRules.normalize("#signs"));
        assertEquals("mymod:fancy_block", BlockTypeRules.normalize("mymod:fancy_block"));
        assertNull(BlockTypeRules.normalize("not a block"));
        assertNull(BlockTypeRules.normalize(""));
        assertNull(BlockTypeRules.normalizeDimension("#minecraft:overworld"));
        assertNull(BlockTypeRules.normalizeDimension(" "));
    }

    @Test
    void theBlockItselfWinsOverItsTag() {
        BlockTypeRules rules = new BlockTypeRules();
        rules.put(new BlockTypeRules.Rule("#minecraft:signs", null, "webgui://signs.html", false));
        rules.put(new BlockTypeRules.Rule("minecraft:oak_sign", null, "webgui://oak.html", false));
        Set<String> signTags = Set.of("minecraft:signs", "minecraft:standing_signs");
        assertEquals("webgui://oak.html", rules.match("minecraft:oak_sign", signTags::contains, "minecraft:overworld").urlTemplate);
        assertEquals("webgui://signs.html", rules.match("minecraft:birch_sign", signTags::contains, "minecraft:overworld").urlTemplate);
        assertNull(rules.match("minecraft:stone", t -> false, "minecraft:overworld"));
    }

    @Test
    void dimensionsFilterAndWin() {
        BlockTypeRules rules = new BlockTypeRules();
        rules.put(new BlockTypeRules.Rule("minecraft:lectern", null, "any", false));
        rules.put(new BlockTypeRules.Rule("minecraft:lectern", "minecraft:the_nether", "nether", true));
        rules.put(new BlockTypeRules.Rule("minecraft:crafting_table", "minecraft:the_end", "end", true));
        assertEquals("nether", rules.match("minecraft:lectern", t -> false, "minecraft:the_nether").urlTemplate);
        assertEquals("any", rules.match("minecraft:lectern", t -> false, "minecraft:overworld").urlTemplate);
        assertNull(rules.match("minecraft:crafting_table", t -> false, "minecraft:overworld"));
        // Same block and dimension: replaced, not added.
        rules.put(new BlockTypeRules.Rule("minecraft:lectern", null, "any2", false));
        assertEquals(3, rules.list().size());
        assertEquals(true, rules.remove("minecraft:lectern", "minecraft:the_nether"));
        assertEquals("any2", rules.match("minecraft:lectern", t -> false, "minecraft:the_nether").urlTemplate);
    }

    @Test
    void blockTypesSurviveTheFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("block_type_bindings.json");
        BlockTypeRules rules = new BlockTypeRules();
        rules.put(new BlockTypeRules.Rule("#minecraft:signs", "minecraft:overworld", "webgui://s.html", true));
        rules.save(file);
        BlockTypeRules read = new BlockTypeRules();
        assertEquals(1, read.load(file));
        BlockTypeRules.Rule r = read.list().get(0);
        assertEquals("#minecraft:signs", r.block);
        assertEquals("minecraft:overworld", r.dimension);
        assertEquals(true, r.cancelInteraction);
        // Hand-written: short ids are filled out, broken entries skipped.
        Files.writeString(file, "{\"bindings\":[{\"block\":\"LECTERN\",\"urlTemplate\":\"x\"},"
                + "{\"block\":\"bad id\",\"urlTemplate\":\"x\"},{\"block\":\"stone\"}]}", StandardCharsets.UTF_8);
        assertEquals(1, read.load(file));
        assertEquals("minecraft:lectern", read.list().get(0).block);
    }

    // --- item rules --------------------------------------------------------------------------

    private record TestItem(String material, String name, List<String> lore, Integer customModelData,
                            String itemModel, Map<String, Object> customData) implements ItemRules.Item {
        @Override
        public String data(String... path) {
            Object at = customData;
            for (String step : path) {
                if (!(at instanceof Map<?, ?> m)) {
                    return null;
                }
                at = m.get(step);
            }
            return at instanceof String s ? s : null;
        }
    }

    private static TestItem item(String material, String name, Map<String, Object> data, String... lore) {
        return new TestItem(material, name, Arrays.asList(lore), null, null, data);
    }

    private static ItemRules.Rule rule(String url) {
        ItemRules.Rule r = new ItemRules.Rule();
        r.urlTemplate = url;
        return r;
    }

    @Test
    void tagsAreFoundAtTheRootUnderPathsAndInThePersistentDataContainer() {
        TestItem ei = item("minecraft:book", null, Map.of(ItemRules.PDC, Map.of("executableitems:ei-id", "quest_book")));
        TestItem ia = item("minecraft:paper", null, Map.of("itemsadder", Map.of("namespace", "srv", "id", "magic_map")));
        TestItem mmo = item("minecraft:iron_sword", null, Map.of("MMOITEMS_ITEM_ID", "CUTLASS"));
        assertEquals("quest_book", ItemRules.tagValue(ei, "executableitems:ei-id"));
        assertEquals("magic_map", ItemRules.tagValue(ia, "itemsadder.id"));
        assertEquals("CUTLASS", ItemRules.tagValue(mmo, "MMOITEMS_ITEM_ID"));
        assertNull(ItemRules.tagValue(mmo, "oraxen:id"));
        // Only a namespaced key is looked for in the PDC.
        assertNull(ItemRules.tagValue(item("minecraft:stone", null, Map.of(ItemRules.PDC, Map.of("plain", "x"))), "plain"));
    }

    @Test
    void everyGivenFieldMustMatch() {
        ItemRules rules = new ItemRules();
        ItemRules.Rule byTag = rule("webgui://quests.html");
        byTag.tag = "executableitems:ei-id";
        byTag.equals = "quest_book";
        ItemRules.Rule byLook = rule("webgui://menu.html");
        byLook.material = "minecraft:compass";
        byLook.name = "Menu";
        byLook.lore = "right click";
        rules.put(byTag);
        rules.put(byLook);

        TestItem quest = item("minecraft:book", null, Map.of(ItemRules.PDC, Map.of("executableitems:ei-id", "quest_book")));
        ItemRules.Match m = rules.match(quest);
        assertEquals("webgui://quests.html", m.rule().urlTemplate);
        assertEquals("quest_book", m.tagValue());
        assertNull(rules.match(item("minecraft:book", null, Map.of(ItemRules.PDC, Map.of("executableitems:ei-id", "other")))));

        TestItem menu = item("minecraft:compass", "§6§lMENU", Map.of(), "§7Right click to open");
        assertEquals("webgui://menu.html", rules.match(menu).rule().urlTemplate);
        assertEquals("", rules.match(menu).tagValue());
        assertNull(rules.match(item("minecraft:compass", "Menu", Map.of())));
        assertNull(rules.match(item("minecraft:compass", null, Map.of(), "Right click")));
        assertNull(rules.match(item("minecraft:clock", "Menu", Map.of(), "Right click")));
    }

    @Test
    void modelDataAndItemModel() {
        ItemRules rules = new ItemRules();
        ItemRules.Rule r = rule("u");
        r.customModelData = 1001;
        r.itemModel = "srv:menu";
        rules.put(r);
        assertEquals("u", rules.match(new TestItem("minecraft:paper", null, List.of(), 1001, "srv:menu", Map.of())).rule().urlTemplate);
        assertNull(rules.match(new TestItem("minecraft:paper", null, List.of(), 1001, null, Map.of())));
        assertNull(rules.match(new TestItem("minecraft:paper", null, List.of(), 7, "srv:menu", Map.of())));
    }

    @Test
    void suggestPrefersAnotherPluginsId() {
        TestItem oraxen = item("minecraft:paper", "Ruby", Map.of(ItemRules.PDC, Map.of("oraxen:id", "ruby")));
        ItemRules.Rule r = ItemRules.suggest(oraxen, "webgui://ruby.html", true);
        assertEquals("oraxen:id", r.tag);
        assertEquals("ruby", r.equals);
        assertNull(r.material);

        ItemRules.Rule look = ItemRules.suggest(item("minecraft:compass", "§aMenu", Map.of()), "webgui://m.html", false);
        assertNull(look.tag);
        assertEquals("minecraft:compass", look.material);
        assertEquals("Menu", look.name);
        assertEquals(false, look.cancel());
    }

    @Test
    void putReplacesTheSameMatcherAndRemoveFindsTheHeldItem() {
        ItemRules rules = new ItemRules();
        TestItem compass = item("minecraft:compass", "Menu", Map.of());
        rules.put(ItemRules.suggest(compass, "a", true));
        rules.put(ItemRules.suggest(compass, "b", true));
        assertEquals(1, rules.list().size());
        assertEquals("b", rules.match(compass).rule().urlTemplate);
        assertEquals("b", rules.removeMatching(compass).urlTemplate);
        assertNull(rules.removeMatching(compass));
        rules.put(ItemRules.suggest(compass, "c", true));
        assertNull(rules.remove(2));
        assertEquals("c", rules.remove(1).urlTemplate);
    }

    @Test
    void itemRulesSurviveTheFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("item_bindings.json");
        Files.writeString(file, "{\"bindings\":["
                + "{\"tag\":\"executableitems:ei-id\",\"equals\":\"quest_book\",\"urlTemplate\":\"webgui://q.html\"},"
                + "{\"material\":\"COMPASS\",\"nameContains\":\"menu\",\"urlTemplate\":\" webgui://m.html \",\"cancelInteraction\":false},"
                + "{\"urlTemplate\":\"webgui://everything.html\"},"
                + "{\"material\":\"stone\"}]}", StandardCharsets.UTF_8);
        ItemRules rules = new ItemRules();
        assertEquals(2, rules.load(file));
        ItemRules.Rule look = rules.list().get(1);
        assertEquals("minecraft:compass", look.material);
        assertEquals("webgui://m.html", look.urlTemplate);
        assertEquals(false, look.cancel());
        assertEquals(true, rules.list().get(0).cancel());
        rules.save(file);
        ItemRules again = new ItemRules();
        assertEquals(2, again.load(file));
        assertEquals("quest_book", again.list().get(0).equals);
    }
}
