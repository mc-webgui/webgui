package land.webgui.paper;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import land.webgui.protocol.BlockTypeRules;
import land.webgui.protocol.ItemRules;
import land.webgui.protocol.Protocol;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Event.Result;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * GUIs bound to entities, blocks and items: right-clicking a bound villager, a bound lectern or
 * with a bound compass opens its page, with what was clicked sent along, as on the mod.
 *
 * <p>Entity and block bindings are kept the same way, as a small JSON string in persistent data.
 * An entity's lives on the entity, so it survives restarts and chunk unloads and goes away with
 * the entity. A block has no data of its own unless it is a chest or the like, so its binding
 * lives in the chunk's data under its coordinates: it belongs to the place, not to the block
 * standing there, as on the mod, and is saved with the world it is in. There is no file to fall
 * out of date with the world, and nothing for {@code /webgui reload} to re-read.
 *
 * <p>Items need no binding at all: the URL is in the item's own custom data (see {@link BoundItems}).
 */
final class Bindings implements Listener {

    /** A binding: the URL, with {@code {entity_id}} and the like in it, and whether to stop the vanilla interaction. */
    public record Binding(String urlTemplate, boolean cancelInteraction) {

        String encode() {
            JsonObject o = new JsonObject();
            o.addProperty("urlTemplate", urlTemplate);
            o.addProperty("cancelInteraction", cancelInteraction);
            return o.toString();
        }

        /**
         * The binding stored as {@code raw}; empty when there is none.
         *
         * @throws IllegalArgumentException when what is stored is not a binding
         */
        static Optional<Binding> decode(String raw) {
            if (raw == null) {
                return Optional.empty();
            }
            try {
                JsonObject o = GSON.fromJson(raw, JsonObject.class);
                String url = o.has("urlTemplate") ? o.get("urlTemplate").getAsString() : null;
                if (url == null || url.isBlank()) {
                    return Optional.empty();
                }
                boolean cancel = o.has("cancelInteraction") && o.get("cancelInteraction").getAsBoolean();
                return Optional.of(new Binding(url, cancel));
            } catch (JsonParseException | IllegalStateException | ClassCastException | UnsupportedOperationException
                     | NullPointerException broken) {
                throw new IllegalArgumentException("not a binding: " + raw, broken);
            }
        }
    }

    private static final Gson GSON = new Gson();
    /**
     * One right click can reach the server more than once: an armor stand gets an interaction
     * "at" a point and a plain one, a click on a block can come again as a use of the item in the
     * air, and the off hand follows the main hand. Bukkit fires an event for each. One page per
     * click, whichever of entity, block and item it came from.
     */
    private static final long SAME_CLICK_MILLIS = 250;

    private final WebGUIPaper plugin;
    private final NamespacedKey key;
    private final BoundItems items;
    private final Map<UUID, Long> lastOpen = new HashMap<>();

    Bindings(WebGUIPaper plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "binding");
        this.items = new BoundItems(plugin.getLogger());
    }

    BoundItems items() {
        return items;
    }

    // --- storage --------------------------------------------------------------------------

    void bind(Entity entity, Binding binding) {
        entity.getPersistentDataContainer().set(key, PersistentDataType.STRING, binding.encode());
    }

    boolean unbind(Entity entity) {
        return remove(entity.getPersistentDataContainer(), key);
    }

    Optional<Binding> get(Entity entity) {
        return read(entity.getPersistentDataContainer(), key, entity.getUniqueId().toString());
    }

    void bind(Block block, Binding binding) {
        block.getChunk().getPersistentDataContainer().set(blockKey(block), PersistentDataType.STRING, binding.encode());
    }

    boolean unbind(Block block) {
        return remove(block.getChunk().getPersistentDataContainer(), blockKey(block));
    }

    Optional<Binding> get(Block block) {
        return read(block.getChunk().getPersistentDataContainer(), blockKey(block), describe(block));
    }

    /** A block's entry in its chunk's data: {@code webgui:block/12/64/-3}. */
    private NamespacedKey blockKey(Block block) {
        return new NamespacedKey(plugin, "block/" + block.getX() + "/" + block.getY() + "/" + block.getZ());
    }

    private static boolean remove(PersistentDataContainer data, NamespacedKey at) {
        if (!data.has(at, PersistentDataType.STRING)) {
            return false;
        }
        data.remove(at);
        return true;
    }

    private Optional<Binding> read(PersistentDataContainer data, NamespacedKey at, String what) {
        String raw = data.get(at, PersistentDataType.STRING);
        try {
            return Binding.decode(raw);
        } catch (IllegalArgumentException broken) {
            plugin.getLogger().warning("Ignoring a broken WebGUI binding on " + what + ": " + raw);
            return Optional.empty();
        }
    }

    // --- clicks ---------------------------------------------------------------------------

    // High, so a protection plugin that cancels the interaction at a lower priority gets its say
    // first; a click it refused opens nothing.
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Entity entity = event.getRightClicked();
        Optional<Binding> found = get(entity);
        if (found.isEmpty()) {
            return;
        }
        Binding binding = found.get();
        if (binding.cancelInteraction()) {
            event.setCancelled(true);
        }
        Player player = event.getPlayer();
        if (!firstOpen(player)) {
            return;
        }
        String url = resolveEntity(binding.urlTemplate(), player, entity);
        open(player, url, entityContextJson(entity), entity.getUniqueId().toString());
    }

    /**
     * Right clicks on blocks and with items. Not {@code ignoreCancelled}: Bukkit reports every
     * click in the air as cancelled, since there is no block to use, so what a protection plugin
     * refused is read from {@link PlayerInteractEvent#useInteractedBlock()} and
     * {@link PlayerInteractEvent#useItemInHand()} instead.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if ((action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR) || event.getHand() == null) {
            return;
        }
        Player player = event.getPlayer();
        Block block = action == Action.RIGHT_CLICK_BLOCK ? event.getClickedBlock() : null;
        if (block != null) {
            // This position first, then every block of its type or tag.
            Optional<Binding> found = get(block);
            if (found.isEmpty()) {
                BlockTypeRules.Rule rule = plugin.rules().blockType(block);
                if (rule != null) {
                    found = Optional.of(new Binding(rule.urlTemplate, rule.cancelInteraction));
                }
            }
            if (found.isPresent()) {
                // A bound block wins over a bound item in either hand: it is what the player aimed
                // at. It answers the main hand only, as an entity does; the off hand follows it.
                if (event.getHand() == EquipmentSlot.HAND && event.useInteractedBlock() != Result.DENY) {
                    onBlock(event, player, block, found.get());
                }
                return;
            }
        }
        if (event.useItemInHand() != Result.DENY) {
            onItem(event, player, event.getItem());
        }
    }

    private void onBlock(PlayerInteractEvent event, Player player, Block block, Binding binding) {
        if (binding.cancelInteraction()) {
            event.setCancelled(true);
        }
        if (!firstOpen(player)) {
            return;
        }
        String id = block.getType().getKey().toString();
        String dimension = block.getWorld().getKey().toString();
        String url = fillPlayer(fillBlock(binding.urlTemplate(), block.getX(), block.getY(), block.getZ(), id, dimension), player);
        open(player, url, blockContextJson(id, block.getX(), block.getY(), block.getZ(), dimension), describe(block));
    }

    private void onItem(PlayerInteractEvent event, Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        Map<String, Object> nbt = items.read(item);
        String template = nbt == null ? null : BoundItems.url(nbt);
        String id = item.getType().getKey().toString();
        if (template == null) {
            onRuleItem(event, player, item, nbt, id);
            return;
        }
        // Placeholders first, PlaceholderAPI's included: the origin that counts is the one the
        // page would really open at, which a placeholder in the host could change.
        String url = plugin.placeholders().expandUrl(player, fillPlayer(fillItem(template, id, ""), player).trim());
        if (!items.allowed(template, url, plugin.config().itemUrlOrigins())) {
            return;
        }
        // The item's own use is never wanted as well: no compass pointing, no book opening, no
        // block placed where the player clicked.
        event.setCancelled(true);
        if (!firstOpen(player)) {
            return;
        }
        open(player, url, itemContextJson(id, itemName(item), item.getAmount()), template);
    }

    /**
     * An item without a URL of its own, matched by the server's item rules. Those are the
     * server's own config, trusted like the rest of it, so itemUrlOrigins does not apply.
     */
    private void onRuleItem(PlayerInteractEvent event, Player player, ItemStack item, Map<String, Object> nbt, String id) {
        ItemRules.Match match = plugin.rules().item(item, nbt);
        if (match == null) {
            return;
        }
        if (match.rule().cancel()) {
            event.setCancelled(true);
        }
        if (!firstOpen(player)) {
            return;
        }
        String template = match.rule().urlTemplate;
        String url = plugin.placeholders().expandUrl(player, fillPlayer(fillItem(template, id, match.tagValue()), player).trim());
        open(player, url, itemContextJson(id, itemName(item), item.getAmount()), template);
    }

    void open(Player player, String url, String contextJson, String what) {
        try {
            if (plugin.pages().open(player, Protocol.MODE_GUI, url, contextJson)) {
                return;
            }
        } catch (IllegalArgumentException tooLong) {
            plugin.getLogger().warning("The page bound to " + what + " has a URL too long to send: " + url);
            return;
        }
        // No WebGUI on this client: say so once per click, rather than nothing happening.
        player.sendActionBar(Component.text("This needs the WebGUI mod."));
    }

    /** False when a page from a binding opened for this player a moment ago, from this same click. */
    boolean firstOpen(Player player) {
        long now = System.currentTimeMillis();
        Long last = lastOpen.put(player.getUniqueId(), now);
        return last == null || now - last >= SAME_CLICK_MILLIS;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastOpen.remove(event.getPlayer().getUniqueId());
    }

    // --- what the page gets ---------------------------------------------------------------

    /** The mod's URL variables, filled in for this player and entity. */
    static String resolveEntity(String template, Player player, Entity entity) {
        String id = entity.getUniqueId().toString();
        return fillPlayer(template
                .replace("{entity_id}", id)
                .replace("{entity_uuid}", id)
                .replace("{entity_type}", entity.getType().getKey().toString()), player);
    }

    /** {@code {block_pos}} as {@code 12,64,-3}, {@code {block_id}} and {@code {block_dimension}}, as on the mod. */
    static String fillBlock(String template, int x, int y, int z, String id, String dimension) {
        return template
                .replace("{block_pos}", x + "," + y + "," + z)
                .replace("{block_id}", id)
                .replace("{block_dimension}", dimension);
    }

    /** {@code {item_id}}, and {@code {item_tag}}: the id an item rule matched the item by, or empty. */
    static String fillItem(String template, String id, String tag) {
        return template.replace("{item_id}", id).replace("{item_tag}", tag);
    }

    // getLocale is the client's own string, en_us as on the mod; locale() would rebuild it.
    @SuppressWarnings("deprecation")
    static String fillPlayer(String template, Player player) {
        return fillPlayer(template, player.getName(), player.getUniqueId().toString(), player.getLocale());
    }

    static String fillPlayer(String template, String name, String uuid, String locale) {
        return template
                .replace("{player_name}", name)
                .replace("{player_uuid}", uuid)
                .replace("{player_language}", locale == null ? "" : locale.toLowerCase(Locale.ROOT));
    }

    /** What the page gets as {@code webgui.entity}: the same fields as on the mod. */
    static String entityContextJson(Entity entity) {
        JsonObject o = new JsonObject();
        o.addProperty("uuid", entity.getUniqueId().toString());
        o.addProperty("type", entity.getType().getKey().toString());
        Component custom = entity.customName();
        o.addProperty("name", custom != null ? PlainTextComponentSerializer.plainText().serialize(custom) : entity.getName());
        JsonObject pos = new JsonObject();
        pos.addProperty("x", entity.getLocation().getX());
        pos.addProperty("y", entity.getLocation().getY());
        pos.addProperty("z", entity.getLocation().getZ());
        o.add("pos", pos);
        return o.toString();
    }

    /**
     * What the page gets for a block, over the same channel as an entity. {@code kind} tells the
     * client which it is; the fields are the mod's.
     */
    static String blockContextJson(String id, int x, int y, int z, String dimension) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", "block");
        o.addProperty("id", id);
        JsonObject pos = new JsonObject();
        pos.addProperty("x", x);
        pos.addProperty("y", y);
        pos.addProperty("z", z);
        o.add("pos", pos);
        o.addProperty("dimension", dimension);
        return o.toString();
    }

    /** What the page gets for an item, marked with its kind like a block. */
    static String itemContextJson(String id, String name, int count) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", "item");
        o.addProperty("id", id);
        o.addProperty("name", name);
        o.addProperty("count", count);
        return o.toString();
    }

    /**
     * The name the item shows, as plain text: its custom name when it has one, otherwise its own
     * name in the server's language, as the mod reports it. {@code getI18NDisplayName} is
     * deprecated on newer Paper but present on every version this jar runs on, and on 1.20.5 and
     * later it honours an {@code item_name} component as well.
     */
    @SuppressWarnings("deprecation")
    static String itemName(ItemStack item) {
        try {
            ItemMeta meta = item.getItemMeta();
            if (meta != null && meta.hasDisplayName()) {
                Component custom = meta.displayName();
                if (custom != null) {
                    return PlainTextComponentSerializer.plainText().serialize(custom);
                }
            }
            String name = item.getI18NDisplayName();
            if (name != null && !name.isBlank()) {
                return name;
            }
        } catch (RuntimeException | LinkageError ignored) {
            // A name is a nicety; the id below still says what the item is.
        }
        return item.getType().getKey().toString();
    }

    private static String describe(Block block) {
        return "block " + block.getX() + "," + block.getY() + "," + block.getZ() + " in " + block.getWorld().getKey();
    }
}
