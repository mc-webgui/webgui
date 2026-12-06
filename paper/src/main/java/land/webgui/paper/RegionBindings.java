package land.webgui.paper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import land.webgui.protocol.Protocol;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Pages opened when a player walks into or out of a WorldGuard region. Kept in
 * {@code plugins/WebGUI/region_bindings.json}; heard only while WorldGuard is there.
 *
 * <p>WorldGuard has no event for this; a session handler registered with its session manager is
 * told of every boundary a player crosses, by walking, teleporting or respawning.
 */
final class RegionBindings implements Listener {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    static final String FILE = "region_bindings.json";
    /** Walking along a border must not open the page over and over. */
    static final long COOLDOWN_MILLIS = 3000;

    /** One binding, as the file keeps it. */
    static final class Rule {
        String region;
        /** Only in this world; absent for any. */
        String world;
        String urlTemplate;
        /** {@code enter} or {@code leave}. */
        String trigger = "enter";
        /** {@code gui} or {@code hud}. */
        String mode = "gui";

        boolean enter() {
            return !"leave".equals(trigger);
        }

        boolean hud() {
            return "hud".equals(mode);
        }

        boolean sameKey(Rule o) {
            return region.equals(o.region) && Objects.equals(world, o.world) && enter() == o.enter();
        }
    }

    private static final class FileData {
        List<Rule> bindings = new ArrayList<>();
    }

    private final WebGUIPaper plugin;
    private final List<Rule> rules = new CopyOnWriteArrayList<>();
    private final Map<String, Long> lastOpened = new ConcurrentHashMap<>();
    /** The region whose page each player's HUD shows, to put the HUD back when they leave it. */
    private final Map<UUID, String> hudFrom = new ConcurrentHashMap<>();
    private boolean worldGuard;

    RegionBindings(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    /** Starts listening when WorldGuard is there. */
    void enable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) {
            return;
        }
        try {
            Hook.register(this);
            worldGuard = true;
            Bukkit.getPluginManager().registerEvents(this, plugin);
            plugin.getLogger().info("WorldGuard found: pages can open on entering and leaving regions");
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().warning("Could not hook into WorldGuard: " + e);
        }
    }

    boolean worldGuard() {
        return worldGuard;
    }

    private Path file() {
        return plugin.getDataFolder().toPath().resolve(FILE);
    }

    void load() {
        List<Rule> read = new ArrayList<>();
        Path path = file();
        if (Files.isRegularFile(path)) {
            try {
                FileData data = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), FileData.class);
                if (data != null && data.bindings != null) {
                    for (Rule r : data.bindings) {
                        if (r != null && r.region != null && !r.region.isBlank() && r.urlTemplate != null && !r.urlTemplate.isBlank()) {
                            read.add(clean(r));
                        }
                    }
                }
            } catch (IOException | JsonParseException e) {
                plugin.getLogger().severe("Could not read " + FILE + ", keeping the previous bindings: " + e.getMessage());
                return;
            }
        }
        rules.clear();
        rules.addAll(read);
    }

    /** Region ids are lowercase in WorldGuard; trigger and mode fall back to enter and gui. */
    static Rule clean(Rule r) {
        r.region = r.region.trim().toLowerCase(Locale.ROOT);
        r.world = r.world == null || r.world.isBlank() ? null : r.world.trim();
        r.urlTemplate = r.urlTemplate.trim();
        r.trigger = "leave".equalsIgnoreCase(r.trigger == null ? "" : r.trigger.trim()) ? "leave" : "enter";
        r.mode = "hud".equalsIgnoreCase(r.mode == null ? "" : r.mode.trim()) ? "hud" : "gui";
        return r;
    }

    private void save() {
        FileData data = new FileData();
        data.bindings.addAll(rules);
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save " + FILE + ": " + e.getMessage());
        }
    }

    /** Adds a binding, replacing the one for the same region, world and trigger. */
    void bind(String region, String world, String urlTemplate, boolean enter, boolean hud) {
        Rule r = new Rule();
        r.region = region;
        r.world = world;
        r.urlTemplate = urlTemplate;
        r.trigger = enter ? "enter" : "leave";
        r.mode = hud ? "hud" : "gui";
        Rule rule = clean(r);
        rules.removeIf(o -> o.sameKey(rule));
        rules.add(rule);
        save();
    }

    /** Removes every binding of a region; how many there were. */
    int unbind(String region) {
        String id = region.trim().toLowerCase(Locale.ROOT);
        int before = rules.size();
        rules.removeIf(r -> r.region.equals(id));
        int removed = before - rules.size();
        if (removed > 0) {
            save();
        }
        return removed;
    }

    /** A player crossed into or out of regions; called by WorldGuard on the main thread. */
    void crossed(Player player, String world, Iterable<String> entered, Iterable<String> exited) {
        if (rules.isEmpty()) {
            return;
        }
        for (String region : exited) {
            left(player, world, region);
        }
        for (String region : entered) {
            for (Rule r : rules) {
                if (r.enter() && matches(r, region, world)) {
                    open(player, r, region, world);
                }
            }
        }
    }

    private void left(Player player, String world, String region) {
        String id = region.toLowerCase(Locale.ROOT);
        if (id.equals(hudFrom.get(player.getUniqueId()))) {
            hudFrom.remove(player.getUniqueId());
            restoreHud(player);
        }
        for (Rule r : rules) {
            if (!r.enter() && matches(r, id, world)) {
                open(player, r, id, world);
            }
        }
    }

    private static boolean matches(Rule r, String region, String world) {
        return r.region.equals(region.toLowerCase(Locale.ROOT)) && (r.world == null || r.world.equals(world));
    }

    private void open(Player player, Rule r, String region, String world) {
        String key = player.getUniqueId() + "/" + r.region + "/" + r.trigger;
        long now = System.currentTimeMillis();
        Long last = lastOpened.get(key);
        if (last != null && now - last < COOLDOWN_MILLIS) {
            return;
        }
        lastOpened.put(key, now);
        String url = plugin.placeholders().expandUrl(player,
                Bindings.fillPlayer(fillRegion(r.urlTemplate, region), player));
        try {
            if (plugin.pages().open(player, r.hud() ? Protocol.MODE_HUD : Protocol.MODE_GUI, url,
                    contextJson(region, world, r.trigger)) && r.hud() && r.enter()) {
                hudFrom.put(player.getUniqueId(), region.toLowerCase(Locale.ROOT));
            }
        } catch (IllegalArgumentException tooLong) {
            plugin.getLogger().warning("The page bound to region " + region + " has a URL too long to send: " + url);
        }
    }

    /**
     * The HUD the player had before the region's: the auto HUD, or none when there is none. A
     * client without HUD layers cannot be told to close it, so it gets an empty one.
     */
    private void restoreHud(Player player) {
        PaperConfig config = plugin.config();
        if (config.autoHudOnJoin() && !config.autoHudUrl().isEmpty()) {
            plugin.pages().open(player, Protocol.MODE_HUD, config.autoHudUrl());
        } else {
            plugin.pages().closeHud(player, Protocol.MAIN_HUD_LAYER);
        }
    }

    static String fillRegion(String template, String region) {
        return template.replace("{region}", region);
    }

    /** What the page gets as {@code webgui.entity}: {@code kind} {@code region}, with the region and world. */
    static String contextJson(String region, String world, String trigger) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", "region");
        o.addProperty("region", region);
        o.addProperty("world", world);
        o.addProperty("trigger", trigger);
        return o.toString();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        hudFrom.remove(id);
        lastOpened.keySet().removeIf(k -> k.startsWith(id + "/"));
    }

    /** Everything that names a WorldGuard class, loaded only when WorldGuard is there. */
    private static final class Hook extends com.sk89q.worldguard.session.handler.Handler {

        private static RegionBindings regions;

        static void register(RegionBindings bindings) {
            regions = bindings;
            com.sk89q.worldguard.WorldGuard.getInstance().getPlatform().getSessionManager()
                    .registerHandler(new Factory(), null);
        }

        private static final class Factory extends com.sk89q.worldguard.session.handler.Handler.Factory<Hook> {
            @Override
            public Hook create(com.sk89q.worldguard.session.Session session) {
                return new Hook(session);
            }
        }

        Hook(com.sk89q.worldguard.session.Session session) {
            super(session);
        }

        @Override
        public boolean onCrossBoundary(com.sk89q.worldguard.LocalPlayer player,
                                       com.sk89q.worldedit.util.Location from,
                                       com.sk89q.worldedit.util.Location to,
                                       com.sk89q.worldguard.protection.ApplicableRegionSet toSet,
                                       java.util.Set<com.sk89q.worldguard.protection.regions.ProtectedRegion> entered,
                                       java.util.Set<com.sk89q.worldguard.protection.regions.ProtectedRegion> exited,
                                       com.sk89q.worldguard.session.MoveType moveType) {
            RegionBindings bindings = regions;
            Player bukkit = Bukkit.getPlayer(player.getUniqueId());
            if (bindings != null && bukkit != null && (!entered.isEmpty() || !exited.isEmpty())) {
                List<String> in = new ArrayList<>();
                entered.forEach(r -> in.add(r.getId()));
                List<String> out = new ArrayList<>();
                exited.forEach(r -> out.add(r.getId()));
                // The world moved to: on a teleport between worlds the player is not in it yet.
                String world = to.getExtent() instanceof com.sk89q.worldedit.world.World w ? w.getName() : bukkit.getWorld().getName();
                bindings.crossed(bukkit, world, in, out);
            }
            return true;
        }
    }
}
