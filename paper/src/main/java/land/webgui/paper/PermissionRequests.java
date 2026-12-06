package land.webgui.paper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * {@code webgui:permissions}: what the player may do, so a page can show what applies to them.
 *
 * <ul>
 *   <li>{@code has}: whether the player has each of up to 64 permissions. Asked of Bukkit, so it
 *       works with any permissions plugin.</li>
 *   <li>{@code info}: primary group, groups, prefix, suffix and the meta keys the server lists in
 *       {@code pageMetaKeys}, from LuckPerms.</li>
 * </ul>
 *
 * <p>With LuckPerms, the page also hears {@code { op: "changed" }} on this channel when the
 * player's permissions or groups change, to ask again.
 *
 * <p>Nothing here grants anything: it is the player's own standing, read only. A page that hides a
 * button from a player without a permission still needs the server to check it on the action.
 */
final class PermissionRequests implements PageRequests.Handler {

    static final String CHANNEL = "webgui:permissions";
    private static final int MAX_PERMISSIONS = 64;

    private final WebGUIPaper plugin;
    /** Players with a change push already queued for the next tick, so a burst sends one. */
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    private AutoCloseable subscription;

    PermissionRequests(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    /** Starts listening for LuckPerms changes, when LuckPerms is there. */
    void enable() {
        if (luckPerms()) {
            try {
                subscription = LuckPerms.onChange(plugin, this::changed);
            } catch (RuntimeException | LinkageError e) {
                plugin.getLogger().warning("Cannot follow LuckPerms changes: " + e);
            }
        }
    }

    void disable() {
        if (subscription != null) {
            try {
                subscription.close();
            } catch (Exception ignored) {
                // Going away anyway.
            }
            subscription = null;
        }
    }

    private void changed(UUID id) {
        if (!pending.add(id)) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            pending.remove(id);
            Player player = Bukkit.getPlayer(id);
            if (player != null && player.isOnline()) {
                plugin.pages().emit(player, CHANNEL, "{\"op\":\"changed\"}");
            }
        });
    }

    @Override
    public void handle(Player player, JsonObject request, Consumer<JsonObject> reply) {
        String op = PageRequests.string(request, "op");
        if ("info".equals(op)) {
            if (!luckPerms()) {
                reply.accept(PageRequests.error("luckperms_unavailable"));
                return;
            }
            JsonObject out = LuckPerms.info(player, plugin.config().pageMetaKeys());
            out.addProperty("ok", true);
            reply.accept(out);
            return;
        }
        JsonObject values = new JsonObject();
        JsonElement asked = request.get("permissions");
        if (asked != null && asked.isJsonArray()) {
            int n = 0;
            for (JsonElement e : asked.getAsJsonArray()) {
                if (++n > MAX_PERMISSIONS) {
                    break;
                }
                if (e.isJsonPrimitive()) {
                    String permission = e.getAsString().trim();
                    if (!permission.isEmpty()) {
                        values.addProperty(permission, player.hasPermission(permission));
                    }
                }
            }
        }
        JsonObject out = PageRequests.ok();
        out.add("values", values);
        reply.accept(out);
    }

    private static boolean luckPerms() {
        return Bukkit.getPluginManager().isPluginEnabled("LuckPerms");
    }

    /** The only place LuckPerms' classes are named, so nothing loads them unless it is installed. */
    private static final class LuckPerms {
        private LuckPerms() {
        }

        static JsonObject info(Player player, java.util.List<String> metaKeys) {
            net.luckperms.api.LuckPerms api = net.luckperms.api.LuckPermsProvider.get();
            var adapter = api.getPlayerAdapter(Player.class);
            net.luckperms.api.model.user.User user = adapter.getUser(player);
            var meta = adapter.getMetaData(player);
            JsonObject out = new JsonObject();
            out.addProperty("primaryGroup", user.getPrimaryGroup());
            JsonArray groups = new JsonArray();
            for (net.luckperms.api.model.group.Group group : user.getInheritedGroups(user.getQueryOptions())) {
                JsonObject g = new JsonObject();
                g.addProperty("name", group.getName());
                String display = group.getDisplayName();
                g.addProperty("displayName", display == null ? group.getName() : display);
                g.addProperty("weight", group.getWeight().orElse(0));
                groups.add(g);
            }
            out.add("groups", groups);
            out.addProperty("prefix", meta.getPrefix());
            out.addProperty("suffix", meta.getSuffix());
            JsonObject values = new JsonObject();
            for (String key : metaKeys) {
                values.addProperty(key, meta.getMetaValue(key));
            }
            out.add("meta", values);
            return out;
        }

        static AutoCloseable onChange(WebGUIPaper plugin, Consumer<UUID> changed) {
            net.luckperms.api.LuckPerms api = net.luckperms.api.LuckPermsProvider.get();
            var sub = api.getEventBus().subscribe(plugin, net.luckperms.api.event.user.UserDataRecalculateEvent.class,
                    event -> changed.accept(event.getUser().getUniqueId()));
            return sub::close;
        }
    }
}
