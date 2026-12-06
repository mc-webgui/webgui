package land.webgui.paper;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Requests a page makes of the plugin itself, on channels of WebGUI's own such as
 * {@code webgui:economy}: answered here, on the same channel, with the request's {@code id}, the way
 * {@code webgui:placeholders} always was. Other plugins never see them as page events.
 *
 * <p>A page sends {@code { id, op, ... }} through {@code webgui.postToGame}; the answer arrives as
 * the page event of the same name with the same {@code id}, and {@code error} set when it failed.
 */
final class PageRequests {

    /** Answers one request. Call {@code reply} once, from any thread; it is sent from the main thread. */
    interface Handler {
        void handle(Player player, JsonObject request, Consumer<JsonObject> reply);
    }

    private final WebGUIPaper plugin;
    private final Map<String, Handler> handlers = new ConcurrentHashMap<>();

    PageRequests(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    void register(String channel, Handler handler) {
        handlers.put(channel, handler);
    }

    void unregister(String channel) {
        handlers.remove(channel);
    }

    /** Whether the channel is one of these, answered or not. */
    boolean handles(String channel) {
        return handlers.containsKey(channel);
    }

    /** Answers the request if the channel is one of these; false when it is not. */
    boolean dispatch(Player player, String channel, String json) {
        Handler handler = handlers.get(channel);
        if (handler == null) {
            return false;
        }
        JsonObject request;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            request = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
        } catch (JsonParseException | IllegalStateException malformed) {
            request = new JsonObject();
        }
        JsonElement id = request.get("id");
        JsonObject req = request;
        try {
            handler.handle(player, req, answer -> send(player, channel, id, answer));
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Answering " + channel + " for " + player.getName() + ": " + e);
            send(player, channel, id, error("internal_error"));
        }
        return true;
    }

    private void send(Player player, String channel, JsonElement id, JsonObject answer) {
        JsonObject out = answer == null ? new JsonObject() : answer;
        if (id != null && (id.isJsonPrimitive())) {
            out.add("id", id);
        }
        String text = out.toString();
        if (Bukkit.isPrimaryThread()) {
            if (player.isOnline()) {
                plugin.pages().emit(player, channel, text);
            }
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    plugin.pages().emit(player, channel, text);
                }
            });
        }
    }

    /** An answer that failed, with a short machine-readable reason a page can switch on. */
    static JsonObject error(String code) {
        JsonObject o = new JsonObject();
        o.addProperty("ok", false);
        o.addProperty("error", code);
        return o;
    }

    /** An answer that worked. */
    static JsonObject ok() {
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        return o;
    }

    /** A string field of the request, or null. */
    static String string(JsonObject request, String name) {
        JsonElement e = request.get(name);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }
}
