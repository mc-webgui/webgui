package land.webgui.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import land.webgui.WebGUIMod;
import land.webgui.api.WebviewApi;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code webgui:permissions} on the mod, from the LuckPerms mod: the same requests and answers as
 * the Paper plugin's, so a page works on either.
 *
 * <ul>
 *   <li>{@code has}: whether the player has each of up to 64 permissions;</li>
 *   <li>{@code info}: primary group, groups, prefix, suffix and the meta keys listed in
 *       {@code pageMetaKeys};</li>
 *   <li>{@code { op: "changed" }} pushed when the player's permissions change.</li>
 * </ul>
 *
 * <p>A mod server has no permission system of its own to fall back on, so without LuckPerms
 * every request is answered with {@code luckperms_unavailable}. LuckPerms' API is the same jar on
 * Fabric and NeoForge and is not remapped, so it is compiled against and only touched once the
 * LuckPerms mod is known to be there.
 */
public final class WebviewPermissions {

    public static final String CHANNEL = "webgui:permissions";
    private static final int MAX_PERMISSIONS = 64;
    private static final long DEBOUNCE_MS = 100;

    private static volatile MinecraftServer server;
    private static volatile boolean subscribed;
    private static final Set<UUID> pending = ConcurrentHashMap.newKeySet();

    private WebviewPermissions() {}

    /** Answers pages' requests. Call once, at startup, on both loaders. */
    public static void register() {
        WebviewApi.onPageEvent(CHANNEL, WebviewPermissions::answer);
    }

    /** Once the server runs, and LuckPerms with it: follows permission changes. */
    public static void serverStarted(MinecraftServer started) {
        server = started;
        if (!subscribed && available()) {
            try {
                Lp.onChange(WebviewPermissions::changed);
                subscribed = true;
            } catch (RuntimeException | LinkageError e) {
                WebGUIMod.LOGGER.warn("webgui: cannot follow LuckPerms changes: {}", e.toString());
            }
        }
    }

    public static void serverStopped() {
        server = null;
        // In singleplayer the next world starts LuckPerms afresh, with a new event bus to follow.
        subscribed = false;
    }

    /** Whether the LuckPerms mod is loaded and has started. */
    static boolean available() {
        try {
            return Lp.present();
        } catch (LinkageError notInstalled) {
            return false;
        }
    }

    private static void changed(UUID id) {
        MinecraftServer s = server;
        if (s == null || !pending.add(id)) {
            return;
        }
        // LuckPerms recalculates in several passes for one change, each on its own thread: wait
        // for the burst to end, so the page hears once and asks once.
        java.util.concurrent.CompletableFuture.delayedExecutor(DEBOUNCE_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
                .execute(() -> s.execute(() -> {
                    pending.remove(id);
                    ServerPlayer player = s.getPlayerList().getPlayer(id);
                    if (player != null) {
                        WebviewApi.emitToPage(player, CHANNEL, "{\"op\":\"changed\"}");
                    }
                }));
    }

    private static void answer(ServerPlayer player, String payload) {
        JsonObject request;
        try {
            JsonElement parsed = JsonParser.parseString(payload);
            request = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException malformed) {
            request = new JsonObject();
        }
        MinecraftServer s = server;
        if (!subscribed && s != null) {
            // LuckPerms came up after the server started: follow its changes from now on.
            serverStarted(s);
        }
        JsonObject reply;
        if (!available()) {
            reply = error("luckperms_unavailable");
        } else {
            try {
                reply = "info".equals(string(request, "op"))
                        ? Lp.info(player.getUUID(), WebviewServerConfig.pageMetaKeys())
                        : Lp.has(player.getUUID(), asked(request));
            } catch (RuntimeException e) {
                WebGUIMod.LOGGER.warn("webgui: answering {} for {}: {}", CHANNEL, player.getName().getString(), e.toString());
                reply = error("internal_error");
            }
        }
        JsonElement id = request.get("id");
        if (id != null && id.isJsonPrimitive()) {
            reply.add("id", id);
        }
        WebviewApi.emitToPage(player, CHANNEL, reply.toString());
    }

    /** The permissions a request asks about: up to 64, blanks left out. */
    static List<String> asked(JsonObject request) {
        List<String> out = new java.util.ArrayList<>();
        JsonElement asked = request.get("permissions");
        if (asked != null && asked.isJsonArray()) {
            for (JsonElement e : asked.getAsJsonArray()) {
                if (out.size() >= MAX_PERMISSIONS) {
                    break;
                }
                if (e.isJsonPrimitive() && !e.getAsString().isBlank()) {
                    out.add(e.getAsString().trim());
                }
            }
        }
        return out;
    }

    private static String string(JsonObject o, String name) {
        JsonElement e = o.get(name);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    private static JsonObject error(String code) {
        JsonObject o = new JsonObject();
        o.addProperty("ok", false);
        o.addProperty("error", code);
        return o;
    }

    /** The only place LuckPerms' classes are named, so nothing loads them unless it is installed. */
    private static final class Lp {
        private Lp() {}

        static boolean present() {
            try {
                net.luckperms.api.LuckPermsProvider.get();
                return true;
            } catch (IllegalStateException notYet) {
                return false;
            }
        }

        private static net.luckperms.api.model.user.User user(UUID id) {
            net.luckperms.api.model.user.User user = net.luckperms.api.LuckPermsProvider.get().getUserManager().getUser(id);
            if (user == null) {
                throw new IllegalStateException("LuckPerms has no user loaded for " + id);
            }
            return user;
        }

        static JsonObject has(UUID id, List<String> permissions) {
            var data = user(id).getCachedData().getPermissionData();
            JsonObject values = new JsonObject();
            for (String permission : permissions) {
                values.addProperty(permission, data.checkPermission(permission).asBoolean());
            }
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            out.add("values", values);
            return out;
        }

        static JsonObject info(UUID id, List<String> metaKeys) {
            net.luckperms.api.model.user.User user = user(id);
            var meta = user.getCachedData().getMetaData();
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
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

        static void onChange(Consumer<UUID> changed) {
            net.luckperms.api.LuckPermsProvider.get().getEventBus().subscribe(
                    net.luckperms.api.event.user.UserDataRecalculateEvent.class,
                    event -> changed.accept(event.getUser().getUniqueId()));
        }
    }
}
