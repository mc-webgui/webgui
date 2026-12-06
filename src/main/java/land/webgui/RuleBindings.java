package land.webgui;

import java.io.IOException;
import land.webgui.protocol.BlockTypeRules;
import land.webgui.protocol.ItemRules;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Pages bound by rule rather than to one thing: to every block of a type or tag
 * ({@code block_type_bindings.json}) and to items by another plugin's id or by their look
 * ({@code item_bindings.json}). The matching itself is shared with the Paper plugin.
 */
public final class RuleBindings {
    static final String BLOCK_TYPES_FILE = "block_type_bindings.json";
    static final String ITEMS_FILE = "item_bindings.json";

    private static final BlockTypeRules BLOCK_TYPES = new BlockTypeRules();
    private static final ItemRules ITEMS = new ItemRules();

    private RuleBindings() {}

    public static BlockTypeRules blockTypes() {
        return BLOCK_TYPES;
    }

    public static ItemRules items() {
        return ITEMS;
    }

    /** The type binding for a block, or null. */
    static BlockTypeRules.Rule blockType(BlockState state, String blockId, String dimension) {
        if (BLOCK_TYPES.isEmpty()) return null;
        //? if >=26.1 {
        /*return BLOCK_TYPES.match(blockId, tag -> state.tags().anyMatch(t -> t.location().toString().equals(tag)), dimension);
        *///? } else {
        return BLOCK_TYPES.match(blockId, tag -> state.getTags().anyMatch(t -> t.location().toString().equals(tag)), dimension);
        //? }
    }

    /** The item rule an item matches, or null. */
    static ItemRules.Match item(ItemStack stack) {
        if (ITEMS.isEmpty() || stack.isEmpty()) return null;
        return ITEMS.match(new ModItemView(stack));
    }

    public static void load() {
        try {
            int n = BLOCK_TYPES.load(BindingFiles.path(BLOCK_TYPES_FILE));
            if (n > 0) WebGUIMod.LOGGER.info("webgui: loaded {} block type binding(s) from {}", n, BLOCK_TYPES_FILE);
        } catch (IOException e) {
            WebGUIMod.LOGGER.error("webgui: failed to load {}, keeping the previous bindings: {}", BLOCK_TYPES_FILE, e.getMessage());
        }
        try {
            int n = ITEMS.load(BindingFiles.path(ITEMS_FILE));
            if (n > 0) WebGUIMod.LOGGER.info("webgui: loaded {} item binding(s) from {}", n, ITEMS_FILE);
        } catch (IOException e) {
            WebGUIMod.LOGGER.error("webgui: failed to load {}, keeping the previous bindings: {}", ITEMS_FILE, e.getMessage());
        }
    }

    public static void saveBlockTypes() {
        try {
            BLOCK_TYPES.save(BindingFiles.path(BLOCK_TYPES_FILE));
        } catch (IOException e) {
            WebGUIMod.LOGGER.error("webgui: failed to save {}", BLOCK_TYPES_FILE, e);
        }
    }

    public static void saveItems() {
        try {
            ITEMS.save(BindingFiles.path(ITEMS_FILE));
        } catch (IOException e) {
            WebGUIMod.LOGGER.error("webgui: failed to save {}", ITEMS_FILE, e);
        }
    }
}
