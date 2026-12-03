package land.webgui.paper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import land.webgui.protocol.Screens;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The screens placed in the server's worlds, and keeping every client in step with them; the
 * plugin's side of what the mod's {@code WorldScreenStore} does, speaking the same messages.
 *
 * <p>Saved in {@code plugins/WebGUI/screens.json}. Each screen names its world by key, as
 * {@code minecraft:overworld}, which is also what the client compares against.
 */
final class WorldScreens {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final WebGUIPaper plugin;
    private final Map<String, Screens.Screen> screens = new ConcurrentHashMap<>();

    WorldScreens(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    private Path path() {
        return plugin.getDataFolder().toPath().resolve("screens.json");
    }

    void load() {
        screens.clear();
        Path path = path();
        if (!Files.isRegularFile(path)) {
            return;
        }
        try {
            JsonElement root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
            JsonArray list = root.isJsonObject() && root.getAsJsonObject().has("screens")
                    ? root.getAsJsonObject().getAsJsonArray("screens") : new JsonArray();
            for (JsonElement element : list) {
                Screens.Screen screen = read(element);
                if (screen != null && screens.size() < Screens.MAX_SCREENS) {
                    screens.put(screen.id(), screen);
                }
            }
            plugin.getLogger().info("Loaded " + screens.size() + " screen(s)");
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().severe("Could not read " + path + ": " + e);
        }
    }

    private void save() {
        Path path = path();
        JsonArray list = new JsonArray();
        for (Screens.Screen screen : all()) {
            list.add(JsonParser.parseString(screen.toJson()));
        }
        JsonObject root = new JsonObject();
        root.add("screens", list);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save " + path + ": " + e);
        }
    }

    private Screens.Screen read(JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return null;
        }
        JsonObject o = element.getAsJsonObject();
        try {
            return new Screens.Screen(o.get("id").getAsString(), o.get("world").getAsString(),
                    o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble(),
                    o.has("yaw") ? o.get("yaw").getAsFloat() : 0f,
                    o.has("pitch") ? o.get("pitch").getAsFloat() : 0f,
                    o.get("width").getAsDouble(), o.get("height").getAsDouble(),
                    o.get("url").getAsString(),
                    o.has("resolution") ? o.get("resolution").getAsInt() : Screens.DEFAULT_RESOLUTION,
                    o.has("transparent") && o.get("transparent").getAsBoolean(),
                    !o.has("interactive") || o.get("interactive").getAsBoolean());
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Skipping a screen in screens.json: " + e.getMessage());
            return null;
        }
    }

    List<Screens.Screen> all() {
        List<Screens.Screen> list = new ArrayList<>(screens.values());
        list.sort((a, b) -> a.id().compareTo(b.id()));
        return list;
    }

    Optional<Screens.Screen> get(String id) {
        return Optional.ofNullable(id == null ? null : screens.get(id));
    }

    /** @throws IllegalStateException when there are already as many screens as there may be */
    void put(Screens.Screen screen) {
        if (!screens.containsKey(screen.id()) && screens.size() >= Screens.MAX_SCREENS) {
            throw new IllegalStateException("there are already " + Screens.MAX_SCREENS + " screens");
        }
        screens.put(screen.id(), screen);
        save();
        for (Player player : Bukkit.getOnlinePlayers()) {
            send(player, screen);
        }
    }

    boolean remove(String id) {
        if (id == null || screens.remove(id) == null) {
            return false;
        }
        save();
        String message = Screens.remove(id);
        for (Player player : Bukkit.getOnlinePlayers()) {
            plugin.pages().emit(player, Screens.EVENT, message);
        }
        return true;
    }

    boolean emit(String id, String event, String json) {
        if (id == null || !screens.containsKey(id) || event == null || event.isBlank()) {
            return false;
        }
        String message = Screens.emit(id, event, json);
        for (Player player : Bukkit.getOnlinePlayers()) {
            plugin.pages().emit(player, Screens.EVENT, message);
        }
        return true;
    }

    /** The whole list, from scratch: on join, and after a reload. */
    void sync(Player player) {
        if (!plugin.pages().emit(player, Screens.EVENT, Screens.clear())) {
            return;
        }
        for (Screens.Screen screen : all()) {
            send(player, screen);
        }
    }

    /** A client asking for a fresh address, its token having run out; see {@link Screens#URL_REQUEST}. */
    void answer(Player player, String json) {
        String id;
        try {
            JsonElement request = JsonParser.parseString(json);
            id = request.isJsonObject() && request.getAsJsonObject().has("id")
                    ? request.getAsJsonObject().get("id").getAsString() : null;
        } catch (RuntimeException e) {
            return;
        }
        Screens.Screen screen = id == null ? null : screens.get(id);
        if (screen == null) {
            return;
        }
        String url = plugin.pages().withToken(player, screen.url());
        if (!url.isBlank()) {
            plugin.pages().emit(player, Screens.EVENT, Screens.url(id, url));
        }
    }

    private void send(Player player, Screens.Screen screen) {
        String url = plugin.pages().withToken(player, screen.url());
        if (url.isBlank()) {
            return;
        }
        try {
            plugin.pages().emit(player, Screens.EVENT, Screens.put(screen, url));
        } catch (IllegalArgumentException tooLong) {
            plugin.getLogger().warning("Screen " + screen.id() + " not sent to " + player.getName() + ": " + tooLong.getMessage());
        }
    }
}
