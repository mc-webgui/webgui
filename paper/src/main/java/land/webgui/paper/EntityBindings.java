package land.webgui.paper;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

/**
 * GUIs bound to entities: right-clicking a bound villager, armor stand or anything else opens its
 * page, with the entity's details sent along, as on the mod.
 *
 * <p>The binding lives on the entity itself, in its persistent data, so it survives restarts and
 * chunk unloads and goes away with the entity; there is no file of UUIDs to fall out of date.
 */
final class EntityBindings implements Listener {

    /** A binding: the URL, with {@code {entity_id}} and the like in it, and whether to stop the vanilla interaction. */
    public record Binding(String urlTemplate, boolean cancelInteraction) {
    }

    private static final Gson GSON = new Gson();
    /**
     * A client sends two interactions for one right click on some entities (an armor stand gets
     * one "at" a point and one plain), and Bukkit fires an event for each. One page per click.
     */
    private static final long SAME_CLICK_MILLIS = 250;

    private final WebGUIPaper plugin;
    private final NamespacedKey key;
    private final Map<UUID, Long> lastOpen = new HashMap<>();

    EntityBindings(WebGUIPaper plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "binding");
    }

    void bind(Entity entity, Binding binding) {
        JsonObject o = new JsonObject();
        o.addProperty("urlTemplate", binding.urlTemplate());
        o.addProperty("cancelInteraction", binding.cancelInteraction());
        entity.getPersistentDataContainer().set(key, PersistentDataType.STRING, o.toString());
    }

    boolean unbind(Entity entity) {
        if (!entity.getPersistentDataContainer().has(key, PersistentDataType.STRING)) {
            return false;
        }
        entity.getPersistentDataContainer().remove(key);
        return true;
    }

    Optional<Binding> get(Entity entity) {
        String raw = entity.getPersistentDataContainer().get(key, PersistentDataType.STRING);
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
        } catch (JsonParseException | IllegalStateException | ClassCastException | UnsupportedOperationException broken) {
            plugin.getLogger().warning("Ignoring a broken WebGUI binding on " + entity.getUniqueId() + ": " + raw);
            return Optional.empty();
        }
    }

    // High, so a protection plugin that cancels the interaction at a lower priority gets its say
    // first; a click it refused opens nothing.
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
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
        long now = System.currentTimeMillis();
        Long last = lastOpen.put(player.getUniqueId(), now);
        if (last != null && now - last < SAME_CLICK_MILLIS) {
            return;
        }
        String url = resolve(binding.urlTemplate(), player, entity);
        try {
            if (plugin.pages().open(player, land.webgui.protocol.Protocol.MODE_GUI, url, contextJson(entity))) {
                return;
            }
        } catch (IllegalArgumentException tooLong) {
            plugin.getLogger().warning("The page bound to " + entity.getUniqueId() + " has a URL too long to send: " + url);
            return;
        }
        // No WebGUI on this client: say so once per click, rather than nothing happening.
        player.sendActionBar(Component.text("This needs the WebGUI mod."));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastOpen.remove(event.getPlayer().getUniqueId());
    }

    /** The mod's URL variables, filled in for this player and entity. */
    static String resolve(String template, Player player, Entity entity) {
        String id = entity.getUniqueId().toString();
        String locale = player.getLocale();
        return template
                .replace("{entity_id}", id)
                .replace("{entity_uuid}", id)
                .replace("{entity_type}", entity.getType().getKey().toString())
                .replace("{player_name}", player.getName())
                .replace("{player_uuid}", player.getUniqueId().toString())
                .replace("{player_language}", locale == null ? "" : locale.toLowerCase(java.util.Locale.ROOT));
    }

    /** What the page gets as {@code webgui.entity}: the same fields as on the mod. */
    static String contextJson(Entity entity) {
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
}
