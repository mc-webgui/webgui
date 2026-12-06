package land.webgui.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RegionNpcTest {

    @Test
    void regionArguments() {
        assertArrayEquals(new String[]{"webgui://market.html", "hud", "leave"},
                RuleCommands.urlAndWords(new String[]{"webgui://market.html", "hud", "  leave"}));
        assertArrayEquals(new String[]{"https://x.example/a b", "gui"},
                RuleCommands.urlAndWords(new String[]{"\"https://x.example/a", "b\"", "gui"}));
        assertArrayEquals(new String[]{"webgui://a.html"}, RuleCommands.urlAndWords(new String[]{"webgui://a.html"}));
        assertNull(RuleCommands.urlAndWords(new String[]{""}));
    }

    @Test
    void regionRulesAreCleaned() {
        RegionBindings.Rule r = new RegionBindings.Rule();
        r.region = " Market ";
        r.world = " ";
        r.urlTemplate = " webgui://m.html?r={region} ";
        r.trigger = "LEAVE";
        r.mode = "Hud";
        RegionBindings.clean(r);
        assertEquals("market", r.region);
        assertNull(r.world);
        assertEquals("leave", r.trigger);
        assertTrue(r.hud());
        r.trigger = "sideways";
        r.mode = null;
        RegionBindings.clean(r);
        assertTrue(r.enter());
        assertEquals("gui", r.mode);
        assertEquals("webgui://m.html?r=market", RegionBindings.fillRegion(r.urlTemplate, "market"));
        assertTrue(RegionBindings.contextJson("market", "world", "enter").contains("\"kind\":\"region\""));
    }

    @Test
    void npcVariablesAndContext() {
        assertEquals("webgui://shop.html?npc=7&n=Bob", NpcBindings.fillNpc("webgui://shop.html?npc={npc_id}&n={npc_name}", 7, "Bob"));
        String json = NpcBindings.contextJson(null, 7, "Bob");
        assertTrue(json.contains("\"npcId\":7") && json.contains("\"npcName\":\"Bob\""), json);
    }
}
