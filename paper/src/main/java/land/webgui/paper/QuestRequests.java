package land.webgui.paper;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * {@code webgui:quests}: the player's quests, so a page can draw a quest log or a tracker.
 *
 * <p>{@code { op: "list" }} answers {@code { source, quests: [...] }}, each quest
 * {@code { id, name, description, completed, objectives: [{ text, progress, goal, done }] }}.
 * {@code completed: true} in the request adds the quests the player has finished. From BetonQuest
 * the answer also has {@code journal}, the player's journal entries as text.
 *
 * <p>When the player's quests change, the page hears {@code { op: "changed" }} on this channel, to
 * ask again. Read only: nothing here starts, advances or drops a quest.
 *
 * <p>Supported: Quests by PikaMug and BetonQuest 3. Their classes are named only in the nested
 * adapters, so nothing loads them unless the plugin is installed.
 */
final class QuestRequests implements PageRequests.Handler {

    static final String CHANNEL = "webgui:quests";
    private static final String PIKAMUG_MAIN = "me.pikamug.quests.BukkitQuestsPlugin";

    /** One quest plugin, as the page sees it. */
    interface Source {
        String name();

        JsonObject list(Player player, boolean completed);
    }

    private final WebGUIPaper plugin;
    private final Source source;
    /** Players with a change push already queued for the next tick, so a burst sends one. */
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();

    private QuestRequests(WebGUIPaper plugin, Source source) {
        this.plugin = plugin;
        this.source = source;
    }

    /** The handler for the quest plugin on the server, or null when there is none it supports. */
    static QuestRequests create(WebGUIPaper plugin) {
        var plugins = Bukkit.getPluginManager();
        try {
            Plugin quests = plugins.getPlugin("Quests");
            if (quests != null && quests.isEnabled() && PIKAMUG_MAIN.equals(quests.getDescription().getMain())) {
                QuestRequests requests = new QuestRequests(plugin, new PikaMug(quests));
                plugins.registerEvents(new PikaMug.Events(requests::changed), plugin);
                return requests;
            }
            if (plugins.isPluginEnabled("BetonQuest")) {
                QuestRequests requests = new QuestRequests(plugin, new BetonQuest(plugin));
                plugins.registerEvents(new BetonQuest.Events(requests::changed), plugin);
                return requests;
            }
        } catch (RuntimeException | LinkageError e) {
            // A version of the quest plugin this was not built for.
            plugin.getLogger().warning("Cannot read quests from this quest plugin: " + e);
        }
        return null;
    }

    String sourceName() {
        return source.name();
    }

    /** Called from the quest plugin's events, on any thread. */
    void changed(UUID id) {
        if (id == null || !pending.add(id)) {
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
        if (op != null && !"list".equals(op)) {
            reply.accept(PageRequests.error("unknown_op"));
            return;
        }
        boolean completed = request.has("completed") && request.get("completed").isJsonPrimitive()
                && request.get("completed").getAsBoolean();
        JsonObject out;
        try {
            out = source.list(player, completed);
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().warning("Reading " + player.getName() + "'s quests: " + e);
            reply.accept(PageRequests.error("quests_unavailable"));
            return;
        }
        out.addProperty("ok", true);
        out.addProperty("source", source.name());
        reply.accept(out);
    }

    static String plain(String text) {
        return text == null ? "" : ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', text)).trim();
    }

    static JsonObject objective(String id, String text, Integer progress, Integer goal, boolean done) {
        JsonObject o = new JsonObject();
        if (id != null) {
            o.addProperty("id", id);
        }
        o.addProperty("text", text);
        if (progress != null) {
            o.addProperty("progress", progress);
        }
        if (goal != null) {
            o.addProperty("goal", goal);
        }
        o.addProperty("done", done);
        return o;
    }

    /** Quests by PikaMug: quests with stages, each stage with objectives that count. */
    private static final class PikaMug implements Source {
        private final me.pikamug.quests.Quests quests;

        PikaMug(Plugin plugin) {
            this.quests = (me.pikamug.quests.Quests) plugin;
        }

        @Override
        public String name() {
            return "quests";
        }

        @Override
        public JsonObject list(Player player, boolean completed) {
            JsonArray list = new JsonArray();
            me.pikamug.quests.player.Quester quester = quests.getQuester(player.getUniqueId());
            if (quester != null) {
                for (me.pikamug.quests.quests.Quest quest : quester.getCurrentQuests().keySet()) {
                    JsonObject q = quest(quest, false);
                    JsonArray objectives = new JsonArray();
                    for (me.pikamug.quests.quests.components.Objective o : quester.getCurrentObjectives(quest, false, true)) {
                        int goal = o.getGoal();
                        int progress = o.getProgress();
                        objectives.add(objective(null, plain(o.getMessage()), progress, goal, goal > 0 && progress >= goal));
                    }
                    q.add("objectives", objectives);
                    list.add(q);
                }
                if (completed) {
                    for (me.pikamug.quests.quests.Quest quest : quester.getCompletedQuests()) {
                        JsonObject q = quest(quest, true);
                        q.add("objectives", new JsonArray());
                        list.add(q);
                    }
                }
            }
            JsonObject out = new JsonObject();
            out.add("quests", list);
            return out;
        }

        private static JsonObject quest(me.pikamug.quests.quests.Quest quest, boolean completed) {
            JsonObject q = new JsonObject();
            q.addProperty("id", quest.getId());
            q.addProperty("name", plain(quest.getName()));
            q.addProperty("description", plain(quest.getDescription()));
            q.addProperty("completed", completed);
            return q;
        }

        /** Every event after which what {@link #list} answers may differ. */
        static final class Events implements Listener {
            private final Consumer<UUID> changed;

            Events(Consumer<UUID> changed) {
                this.changed = changed;
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onStart(me.pikamug.quests.events.quester.BukkitQuesterPostStartQuestEvent event) {
                changed.accept(event.getQuester().getUUID());
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onObjective(me.pikamug.quests.events.quester.BukkitQuesterPostUpdateObjectiveEvent event) {
                changed.accept(event.getQuester().getUUID());
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onStage(me.pikamug.quests.events.quester.BukkitQuesterPostChangeStageEvent event) {
                changed.accept(event.getQuester().getUUID());
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onComplete(me.pikamug.quests.events.quester.BukkitQuesterPostCompleteQuestEvent event) {
                changed.accept(event.getQuester().getUUID());
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onFail(me.pikamug.quests.events.quester.BukkitQuesterPostFailQuestEvent event) {
                changed.accept(event.getQuester().getUUID());
            }

            /** Fires before the quest is dropped; the push goes out a tick later, after it. */
            @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
            public void onQuit(me.pikamug.quests.events.quest.BukkitQuestQuitEvent event) {
                changed.accept(event.getQuester().getUUID());
            }
        }
    }

    /**
     * BetonQuest 3: no quest objects, only objectives the player has running, grouped here by the
     * quest package they are written in; plus the journal, which is where BetonQuest tells the story.
     */
    private static final class BetonQuest implements Source {
        private final org.betonquest.betonquest.api.BetonQuestApi api;

        BetonQuest(WebGUIPaper plugin) {
            this.api = org.betonquest.betonquest.api.BetonQuestApiService.get()
                    .orElseThrow(() -> new IllegalStateException("BetonQuest's API service is not registered"))
                    .api(plugin);
        }

        @Override
        public String name() {
            return "betonquest";
        }

        @Override
        public JsonObject list(Player player, boolean completed) {
            var profile = api.profiles().getProfile(player);
            Map<String, JsonArray> byPackage = new TreeMap<>();
            for (var objective : api.objectives().manager().getForProfile(profile)) {
                var id = objective.getObjectiveID();
                String pkg = id.getPackage() == null ? "" : id.getPackage().getQuestPath();
                // Signed in some objectives: "block" counts blocks broken as a negative amount.
                Integer goal = abs(number(objective, "total", profile));
                Integer left = abs(number(objective, "left", profile));
                Integer progress = abs(number(objective, "amount", profile));
                if (goal != null && left != null) {
                    progress = Math.max(0, goal - left);
                } else if (goal == null) {
                    progress = null;
                }
                byPackage.computeIfAbsent(pkg, k -> new JsonArray())
                        .add(objective(id.getFull(), id.get(), progress, goal, false));
            }
            JsonArray list = new JsonArray();
            byPackage.forEach((pkg, objectives) -> {
                JsonObject q = new JsonObject();
                q.addProperty("id", pkg);
                q.addProperty("name", pkg);
                q.addProperty("description", "");
                q.addProperty("completed", false);
                q.add("objectives", objectives);
                list.add(q);
            });
            JsonObject out = new JsonObject();
            out.add("quests", list);
            out.add("journal", journal(profile));
            return out;
        }

        private static Integer abs(Integer n) {
            return n == null ? null : Math.abs(n);
        }

        private static Integer number(org.betonquest.betonquest.api.quest.objective.Objective objective, String property,
                org.betonquest.betonquest.api.profile.Profile profile) {
            try {
                String value = objective.getService().getProperties().getProperty(property, profile);
                return value == null || value.isBlank() ? null : Integer.valueOf(value.trim());
            } catch (org.betonquest.betonquest.api.QuestException | NumberFormatException | NullPointerException e) {
                // This kind of objective does not count anything.
                return null;
            }
        }

        private static JsonArray journal(org.betonquest.betonquest.api.profile.Profile profile) {
            JsonArray entries = new JsonArray();
            try {
                var journal = org.betonquest.betonquest.BetonQuest.getInstance().getPlayerDataStorage().get(profile).getJournal();
                journal.generateTexts();
                var serializer = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
                for (net.kyori.adventure.text.Component text : journal.getText()) {
                    // Laid out for the journal book: its line breaks are the page's, not the author's.
                    String entry = serializer.serialize(text).replaceAll("\\s+", " ").trim();
                    if (!entry.isEmpty()) {
                        entries.add(entry);
                    }
                }
            } catch (org.betonquest.betonquest.api.QuestException | RuntimeException e) {
                // No journal to show; the objectives still are.
            }
            return entries;
        }

        /** Every event after which what {@link #list} answers may differ. Some come off the main thread. */
        static final class Events implements Listener {
            private final Consumer<UUID> changed;

            Events(Consumer<UUID> changed) {
                this.changed = changed;
            }

            private void changed(org.betonquest.betonquest.api.bukkit.event.ProfileEvent event) {
                changed.accept(event.getProfile().getPlayerUUID());
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onObjective(org.betonquest.betonquest.api.bukkit.event.PlayerObjectiveChangeEvent event) {
                changed(event);
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onData(org.betonquest.betonquest.api.bukkit.event.QuestDataUpdateEvent event) {
                changed(event);
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onJournalAdd(org.betonquest.betonquest.api.bukkit.event.PlayerJournalAddEvent event) {
                changed(event);
            }

            @EventHandler(priority = EventPriority.MONITOR)
            public void onJournalDelete(org.betonquest.betonquest.api.bukkit.event.PlayerJournalDeleteEvent event) {
                changed(event);
            }
        }
    }
}
