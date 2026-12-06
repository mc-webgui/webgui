package land.webgui.paper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import land.webgui.protocol.BlockTypeRules;
import land.webgui.protocol.ItemRules;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Pages bound by rule rather than to one thing, as on the mod: to every block of a type or tag
 * ({@code plugins/WebGUI/block_type_bindings.json}) and to items by another plugin's id or by
 * their look ({@code plugins/WebGUI/item_bindings.json}). The matching is shared with the mod.
 */
final class RuleBindings {

    static final String BLOCK_TYPES_FILE = "block_type_bindings.json";
    static final String ITEMS_FILE = "item_bindings.json";

    private final WebGUIPaper plugin;
    private final BlockTypeRules blockTypes = new BlockTypeRules();
    private final ItemRules items = new ItemRules();

    RuleBindings(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    BlockTypeRules blockTypes() {
        return blockTypes;
    }

    ItemRules items() {
        return items;
    }

    private Path file(String name) {
        return plugin.getDataFolder().toPath().resolve(name);
    }

    void load() {
        try {
            int n = blockTypes.load(file(BLOCK_TYPES_FILE));
            if (n > 0) {
                plugin.getLogger().info("Loaded " + n + " block type binding(s) from " + BLOCK_TYPES_FILE);
            }
        } catch (IOException e) {
            plugin.getLogger().severe("Could not read " + BLOCK_TYPES_FILE + ", keeping the previous bindings: " + e.getMessage());
        }
        try {
            int n = items.load(file(ITEMS_FILE));
            if (n > 0) {
                plugin.getLogger().info("Loaded " + n + " item binding(s) from " + ITEMS_FILE);
            }
        } catch (IOException e) {
            plugin.getLogger().severe("Could not read " + ITEMS_FILE + ", keeping the previous bindings: " + e.getMessage());
        }
    }

    void saveBlockTypes() {
        try {
            blockTypes.save(file(BLOCK_TYPES_FILE));
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save " + BLOCK_TYPES_FILE + ": " + e.getMessage());
        }
    }

    void saveItems() {
        try {
            items.save(file(ITEMS_FILE));
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save " + ITEMS_FILE + ": " + e.getMessage());
        }
    }

    /** The type binding for a block, or null. */
    BlockTypeRules.Rule blockType(Block block) {
        if (blockTypes.isEmpty()) {
            return null;
        }
        Material type = block.getType();
        return blockTypes.match(type.getKey().toString(), tag -> {
            NamespacedKey key = NamespacedKey.fromString(tag);
            Tag<Material> t = key == null ? null : Bukkit.getTag(Tag.REGISTRY_BLOCKS, key, Material.class);
            return t != null && t.isTagged(type);
        }, block.getWorld().getKey().toString());
    }

    /** The rule an item matches, or null. */
    ItemRules.Match item(ItemStack item, Map<String, Object> nbt) {
        if (items.isEmpty() || item == null || item.getType().isAir()) {
            return null;
        }
        return items.match(new View(item, nbt));
    }

    /** The item in a form {@link ItemRules} reads, with the NBT already read from it, or null for none. */
    static ItemRules.Item view(ItemStack item, Map<String, Object> nbt) {
        return new View(item, nbt);
    }

    /**
     * An item as the rules see it. Name, lore and model data come from the Bukkit API, which has
     * them on every version; custom data and the item model from the item's NBT, which is where
     * they are on every version and the API is not.
     */
    private static final class View implements ItemRules.Item {
        private final ItemStack item;
        private final Map<String, Object> nbt;
        private final ItemMeta meta;

        View(ItemStack item, Map<String, Object> nbt) {
            this.item = item;
            this.nbt = nbt;
            this.meta = item.hasItemMeta() ? item.getItemMeta() : null;
        }

        @Override
        public String material() {
            return item.getType().getKey().toString();
        }

        @Override
        public String name() {
            if (meta == null || !meta.hasDisplayName()) {
                return null;
            }
            Component name = meta.displayName();
            return name == null ? null : PlainTextComponentSerializer.plainText().serialize(name);
        }

        @Override
        public List<String> lore() {
            List<String> out = new ArrayList<>();
            List<Component> lore = meta == null ? null : meta.lore();
            if (lore != null) {
                for (Component line : lore) {
                    out.add(PlainTextComponentSerializer.plainText().serialize(line));
                }
            }
            return out;
        }

        @Override
        @SuppressWarnings("deprecation")
        public Integer customModelData() {
            try {
                return meta != null && meta.hasCustomModelData() ? meta.getCustomModelData() : null;
            } catch (RuntimeException e) {
                // 1.21.4 and later keep a list of floats; one the old API cannot express reads as none.
                return null;
            }
        }

        @Override
        public String itemModel() {
            return nbt == null ? null : Nbt.string(nbt, "components", "minecraft:item_model");
        }

        @Override
        public String data(String... path) {
            if (nbt == null) {
                return null;
            }
            String v = Nbt.string(nbt, BoundItems.path(new String[]{"components", "minecraft:custom_data"}, path));
            return v != null ? v : Nbt.string(nbt, BoundItems.path(new String[]{"tag"}, path));
        }
    }
}
