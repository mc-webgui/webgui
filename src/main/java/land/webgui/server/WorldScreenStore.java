package land.webgui.server;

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
import land.webgui.WebGUIMod;
import land.webgui.WebviewNetworking;
import land.webgui.protocol.Screens;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The screens placed in this world, and keeping every player's client in step with them.
 *
 * <p>Saved with the world, in {@code webgui-screens.json} next to its level data: a screen is
 * part of a map, like a sign, and should travel with it when the world is copied or reset.
 *
 * <p>Every player with WebGUI gets the whole list when they join and every change after that.
 * Each of them gets their own copy of each address, with their own token in it, exactly as a
 * page opened for them would be.
 */
public final class WorldScreenStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String FILE = "webgui-screens.json";

    private static final Map<String, Screens.Screen> SCREENS = new ConcurrentHashMap<>();
    private static volatile MinecraftServer server;

    private WorldScreenStore() {
    }

    /** Answers clients asking for a fresh address; once, at startup. */
    public static void register() {
        land.webgui.api.WebviewApi.onPageEvent(Screens.URL_REQUEST, (player, json) -> {
            String id;
            try {
                JsonElement request = JsonParser.parseString(json);
                id = request.isJsonObject() && request.getAsJsonObject().has("id")
                        ? request.getAsJsonObject().get("id").getAsString() : null;
            } catch (RuntimeException e) {
                return;
            }
            Screens.Screen screen = id == null ? null : SCREENS.get(id);
            if (screen == null) {
                return;
            }
            String url = WebviewNetworking.withPlayerToken(player, screen.url());
            if (!url.isBlank()) {
                WebviewNetworking.emitToPage(player, Screens.EVENT, Screens.url(id, url));
            }
        });
    }

    // --- the file -----------------------------------------------------------------------------

    /** Reads this world's screens; called as the server starts. */
    public static void load(MinecraftServer s) {
        server = s;
        SCREENS.clear();
        Path path = path();
        if (path == null || !Files.isRegularFile(path)) {
            return;
        }
        try {
            JsonElement root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
            JsonArray list = root.isJsonObject() && root.getAsJsonObject().has("screens")
                    ? root.getAsJsonObject().getAsJsonArray("screens") : new JsonArray();
            for (JsonElement element : list) {
                Screens.Screen screen = read(element);
                if (screen != null && SCREENS.size() < Screens.MAX_SCREENS) {
                    SCREENS.put(screen.id(), screen);
                }
            }
            WebGUIMod.LOGGER.info("webgui: loaded {} screen(s) from {}", SCREENS.size(), FILE);
        } catch (IOException | RuntimeException e) {
            WebGUIMod.LOGGER.error("webgui: could not read {}: {}", path, e.toString());
        }
    }

    private static void save() {
        Path path = path();
        if (path == null) {
            return;
        }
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
            WebGUIMod.LOGGER.error("webgui: could not save {}: {}", path, e.toString());
        }
    }

    private static Path path() {
        MinecraftServer s = server;
        return s == null ? null : s.getWorldPath(LevelResource.ROOT).resolve(FILE);
    }

    /** A screen as the file or a client writes it, or null for one that does not make sense. */
    public static Screens.Screen read(JsonElement element) {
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
            WebGUIMod.LOGGER.warn("webgui: skipping a screen in {}: {}", FILE, e.getMessage());
            return null;
        }
    }

    // --- the screens --------------------------------------------------------------------------

    public static List<Screens.Screen> all() {
        List<Screens.Screen> list = new ArrayList<>(SCREENS.values());
        list.sort((a, b) -> a.id().compareTo(b.id()));
        return list;
    }

    public static Optional<Screens.Screen> get(String id) {
        return Optional.ofNullable(id == null ? null : SCREENS.get(id));
    }

    /**
     * Adds a screen, or replaces the one with the same id, and shows it to everyone.
     *
     * @throws IllegalStateException when the world already has as many screens as it may
     */
    public static void put(Screens.Screen screen) {
        if (!SCREENS.containsKey(screen.id()) && SCREENS.size() >= Screens.MAX_SCREENS) {
            throw new IllegalStateException("this world already has " + Screens.MAX_SCREENS + " screens");
        }
        SCREENS.put(screen.id(), screen);
        save();
        for (ServerPlayer player : players()) {
            send(player, screen);
        }
    }

    public static boolean remove(String id) {
        if (id == null || SCREENS.remove(id) == null) {
            return false;
        }
        save();
        for (ServerPlayer player : players()) {
            WebviewNetworking.emitToPage(player, Screens.EVENT, Screens.remove(id));
        }
        return true;
    }

    /**
     * An event for the page on one screen, for every player whose client has it loaded.
     *
     * @return whether there is such a screen
     */
    public static boolean emit(String id, String event, String json) {
        if (id == null || !SCREENS.containsKey(id) || event == null || event.isBlank()) {
            return false;
        }
        String message = Screens.emit(id, event, json);
        for (ServerPlayer player : players()) {
            WebviewNetworking.emitToPage(player, Screens.EVENT, message);
        }
        return true;
    }

    // --- players ------------------------------------------------------------------------------

    /** The whole list, from scratch: on join, and after a reload. */
    public static void sync(ServerPlayer player) {
        if (WebviewNetworking.clientKind(player) != WebviewNetworking.ClientKind.CURRENT) {
            return;
        }
        WebviewNetworking.emitToPage(player, Screens.EVENT, Screens.clear());
        for (Screens.Screen screen : all()) {
            send(player, screen);
        }
    }

    private static void send(ServerPlayer player, Screens.Screen screen) {
        String url = WebviewNetworking.withPlayerToken(player, screen.url());
        if (url.isBlank()) {
            return;
        }
        WebviewNetworking.emitToPage(player, Screens.EVENT, Screens.put(screen, url));
    }

    private static List<ServerPlayer> players() {
        MinecraftServer s = server;
        if (s == null) {
            return List.of();
        }
        List<ServerPlayer> list = new ArrayList<>();
        for (ServerPlayer player : s.getPlayerList().getPlayers()) {
            if (WebviewNetworking.clientKind(player) == WebviewNetworking.ClientKind.CURRENT) {
                list.add(player);
            }
        }
        return list;
    }
}
