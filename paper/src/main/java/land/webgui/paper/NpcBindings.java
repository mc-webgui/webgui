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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Pages bound to Citizens NPCs by their NPC id, which outlives the entity: an NPC despawned and
 * spawned again keeps its id, and the id is what {@code /npc} shows. Kept in
 * {@code plugins/WebGUI/npc_bindings.json}; clicks are only heard while Citizens is there.
 */
final class NpcBindings {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    static final String FILE = "npc_bindings.json";

    private static final class Entry {
        int npc;
        String urlTemplate;
        boolean cancelInteraction;
    }

    private static final class FileData {
        List<Entry> bindings = new ArrayList<>();
    }

    private final WebGUIPaper plugin;
    private final Map<Integer, Bindings.Binding> bindings = new ConcurrentHashMap<>();
    private boolean citizens;

    NpcBindings(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    /** Starts listening for NPC clicks when Citizens is there. */
    void enable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
            return;
        }
        try {
            Bukkit.getPluginManager().registerEvents(new Hook(this), plugin);
            citizens = true;
            plugin.getLogger().info("Citizens found: pages can be bound to NPCs");
        } catch (LinkageError e) {
            plugin.getLogger().warning("Could not hook into Citizens: " + e);
        }
    }

    boolean citizens() {
        return citizens;
    }

    private Path file() {
        return plugin.getDataFolder().toPath().resolve(FILE);
    }

    void load() {
        Path path = file();
        Map<Integer, Bindings.Binding> read = new ConcurrentHashMap<>();
        if (Files.isRegularFile(path)) {
            try {
                FileData data = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), FileData.class);
                if (data != null && data.bindings != null) {
                    for (Entry e : data.bindings) {
                        if (e != null && e.urlTemplate != null && !e.urlTemplate.isBlank()) {
                            read.put(e.npc, new Bindings.Binding(e.urlTemplate.trim(), e.cancelInteraction));
                        }
                    }
                }
            } catch (IOException | JsonParseException e) {
                plugin.getLogger().severe("Could not read " + FILE + ", keeping the previous bindings: " + e.getMessage());
                return;
            }
        }
        bindings.clear();
        bindings.putAll(read);
    }

    private void save() {
        FileData data = new FileData();
        bindings.forEach((id, b) -> {
            Entry e = new Entry();
            e.npc = id;
            e.urlTemplate = b.urlTemplate();
            e.cancelInteraction = b.cancelInteraction();
            data.bindings.add(e);
        });
        data.bindings.sort((a, b) -> Integer.compare(a.npc, b.npc));
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save " + FILE + ": " + e.getMessage());
        }
    }

    void bind(int npc, Bindings.Binding binding) {
        bindings.put(npc, binding);
        save();
    }

    boolean unbind(int npc) {
        boolean removed = bindings.remove(npc) != null;
        if (removed) {
            save();
        }
        return removed;
    }

    Bindings.Binding get(int npc) {
        return bindings.get(npc);
    }

    /**
     * The NPC id a command names: a number, or {@code selected} for the one picked with
     * {@code /npc select}. Null after telling the sender why not.
     */
    Integer npcId(CommandSender sender, String which) {
        if (which.equalsIgnoreCase("selected")) {
            if (!citizens) {
                sender.sendMessage(net.kyori.adventure.text.Component.text("Citizens is not installed",
                        net.kyori.adventure.text.format.NamedTextColor.RED));
                return null;
            }
            Integer id = Hook.selected(sender);
            if (id == null) {
                sender.sendMessage(net.kyori.adventure.text.Component.text("No NPC selected; pick one with /npc select",
                        net.kyori.adventure.text.format.NamedTextColor.RED));
            }
            return id;
        }
        try {
            return Integer.parseInt(which);
        } catch (NumberFormatException e) {
            sender.sendMessage(net.kyori.adventure.text.Component.text("Give an NPC id or \"selected\", not " + which,
                    net.kyori.adventure.text.format.NamedTextColor.RED));
            return null;
        }
    }

    void clicked(Player player, int npc, String npcName, Entity entity, Runnable cancel) {
        Bindings.Binding binding = bindings.get(npc);
        if (binding == null) {
            return;
        }
        if (binding.cancelInteraction()) {
            cancel.run();
        }
        Bindings clicks = plugin.bindings();
        if (!clicks.firstOpen(player)) {
            return;
        }
        String url = fillNpc(binding.urlTemplate(), npc, npcName);
        url = entity != null ? Bindings.resolveEntity(url, player, entity) : Bindings.fillPlayer(url, player);
        url = plugin.placeholders().expandUrl(player, url);
        clicks.open(player, url, contextJson(entity, npc, npcName), "NPC " + npc);
    }

    /** {@code {npc_id}} and {@code {npc_name}}. */
    static String fillNpc(String template, int npc, String name) {
        return template.replace("{npc_id}", Integer.toString(npc)).replace("{npc_name}", name);
    }

    /** What an entity binding sends, plus {@code npcId} and {@code npcName}. */
    static String contextJson(Entity entity, int npc, String name) {
        JsonObject o = entity != null
                ? GSON.fromJson(Bindings.entityContextJson(entity), JsonObject.class)
                : new JsonObject();
        o.addProperty("npcId", npc);
        o.addProperty("npcName", name);
        return o.toString();
    }

    /** Everything that names a Citizens class, loaded only when Citizens is there. */
    private static final class Hook implements Listener {
        private final NpcBindings npcs;

        Hook(NpcBindings npcs) {
            this.npcs = npcs;
        }

        // High, as for entities: a plugin that cancels the click before gets its say first.
        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void onRightClick(net.citizensnpcs.api.event.NPCRightClickEvent event) {
            net.citizensnpcs.api.npc.NPC npc = event.getNPC();
            String name = org.bukkit.ChatColor.stripColor(npc.getName());
            npcs.clicked(event.getClicker(), npc.getId(), name == null ? "" : name, npc.getEntity(),
                    () -> event.setCancelled(true));
        }

        static Integer selected(CommandSender sender) {
            net.citizensnpcs.api.npc.NPC npc = net.citizensnpcs.api.CitizensAPI.getDefaultNPCSelector().getSelected(sender);
            return npc == null ? null : npc.getId();
        }
    }
}
