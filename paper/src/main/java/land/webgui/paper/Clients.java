package land.webgui.paper;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import land.webgui.protocol.Protocol;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;

/**
 * Who has WebGUI, and what they get on join: the same as on a mod server, in the same order.
 *
 * <p>The difference from the mod is timing. A mod server knows a client's channels before the
 * player joins; Paper learns them from {@code minecraft:register}, which can arrive after the join
 * event. So a client is greeted the moment it registers the handshake channel, and judged to be
 * without WebGUI only once a grace period has passed with no registration.
 */
final class Clients implements Listener {

    /** What the far end turned out to be. */
    enum Kind {
        /** Speaks this protocol: the handshake channel is registered. */
        CURRENT,
        /** Has WebGUI, but an older build without the handshake channel. */
        OUTDATED,
        /** No WebGUI at all. */
        ABSENT
    }

    /** How long a client has to register its channels after joining before it counts as having none. */
    static final long GRACE_TICKS = 60;

    private final WebGUIPaper plugin;
    /** Players already greeted, so a client that registers twice is greeted once. */
    private final Set<UUID> greeted = ConcurrentHashMap.newKeySet();
    /** Whether each online player was new to the server when they joined. */
    private final Map<UUID, Boolean> firstJoin = new ConcurrentHashMap<>();
    /** Players whose join page has been queued this visit, so a second AuthMe login does not reopen it. */
    private final Set<UUID> joinPageQueued = ConcurrentHashMap.newKeySet();

    Clients(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    static Kind kind(Player player) {
        if (Pages.listens(player, Protocol.Channel.HELLO)) {
            return Kind.CURRENT;
        }
        // No handshake channel but the original one is there: WebGUI, just an older build.
        return Pages.listens(player, Protocol.Channel.OPEN_WEB) ? Kind.OUTDATED : Kind.ABSENT;
    }

    boolean greeted(Player player) {
        return greeted.contains(player.getUniqueId());
    }

    @EventHandler
    public void onRegister(PlayerRegisterChannelEvent event) {
        Player player = event.getPlayer();
        if (Protocol.Channel.HELLO.id().equals(event.getChannel()) && player.isOnline()) {
            // Next tick: the client registers its channels one after another, and the ones it
            // registers right after the handshake should be there when we send on them.
            Bukkit.getScheduler().runTask(plugin, () -> welcome(player));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Here and not later: once the player is in, the server counts them as having played.
        firstJoin.put(player.getUniqueId(), !player.hasPlayedBefore());
        plugin.updates().notifyOnJoin(player);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && kind(player) == Kind.CURRENT) {
                welcome(player);
            }
        });
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && !greeted(player)) {
                judge(player, kind(player));
            }
        }, GRACE_TICKS);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        greeted.remove(event.getPlayer().getUniqueId());
        firstJoin.remove(event.getPlayer().getUniqueId());
        joinPageQueued.remove(event.getPlayer().getUniqueId());
        plugin.limiter().forget(event.getPlayer().getUniqueId());
        plugin.pages().forgetMainMenu(event.getPlayer().getUniqueId());
    }

    /** Hello, then the config, then the auto HUD: what a mod server sends a client with WebGUI. */
    private void welcome(Player player) {
        if (!player.isOnline() || !greeted.add(player.getUniqueId())) {
            return;
        }
        plugin.pages().hello(player, plugin.helloVersion());
        sendConfig(player);
        AuthRequests auth = plugin.auth();
        if (auth != null && !auth.loggedIn(player)) {
            // The rest waits for AuthMe: loggedIn() below, once the player is in.
            auth.joined(player);
            return;
        }
        autoHud(player);
        joinPage(player, 0);
    }

    /** AuthMe logged the player in: what everyone else got on join, now with their token. */
    void loggedIn(Player player) {
        if (!player.isOnline() || !greeted(player)) {
            return;
        }
        sendConfig(player);
        // A moment later: the login page closes itself on this same login, and the client
        // should not be tearing down one browser while it starts the HUD's.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && greeted(player)) {
                autoHud(player);
            }
        }, 20L);
        joinPage(player, 20);
    }

    /** AuthMe logged the player out: the main menu goes back to the login page, tokens stop. */
    void loggedOut(Player player) {
        if (player.isOnline() && greeted(player)) {
            sendConfig(player);
        }
    }

    private void autoHud(Player player) {
        PaperConfig config = plugin.config();
        if (!config.autoHudOnJoin()) {
            return;
        }
        String url = config.autoHudUrl();
        if (url.isEmpty()) {
            return;
        }
        if (plugin.pages().open(player, Protocol.MODE_HUD, url)) {
            plugin.getLogger().info("Auto HUD for " + player.getName() + " -> " + url);
        }
    }

    /** Queues the join page, once a visit, when the server has one for this player. */
    private void joinPage(Player player, long after) {
        PaperConfig config = plugin.config();
        boolean first = firstJoin.getOrDefault(player.getUniqueId(), false);
        if (config.joinPageUrl().isEmpty() || (config.joinPageFirstJoinOnly() && !first)
                || !joinPageQueued.add(player.getUniqueId())) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            String template = plugin.config().joinPageUrl();
            AuthRequests auth = plugin.auth();
            if (template.isEmpty() || !player.isOnline() || !greeted(player) || (auth != null && !auth.loggedIn(player))) {
                return;
            }
            String url = plugin.placeholders().expandUrl(player,
                    Bindings.fillPlayer(template.replace("{first_join}", Boolean.toString(first)), player));
            try {
                if (plugin.pages().open(player, Protocol.MODE_GUI, url)) {
                    plugin.getLogger().info("Join page for " + player.getName() + " -> " + template);
                }
            } catch (IllegalArgumentException tooLong) {
                plugin.getLogger().warning("joinPage.url is too long to send once filled in: " + url);
            }
        }, after + config.joinPageDelayTicks());
    }

    /** The settings a client holds on to: on join, and again for everyone after a reload. */
    void sendConfig(Player player) {
        PaperConfig config = plugin.config();
        plugin.pages().trustedOrigins(player, config.trustedCommandOrigins());
        // Before any page URL: a webgui:// page cannot resolve until the client knows what exists.
        plugin.assets().sendManifest(player);
        // Ahead of any death: the client must know whether to hold back the vanilla screen.
        plugin.pages().deathScreen(player, config.deathScreenUrl(), "");
        // Empty included, so clearing mainMenuUrl reaches a player who was given one.
        plugin.pages().mainMenu(player, config.mainMenuUrl());
        // The screens in the world, from scratch: on join, and after a reload.
        plugin.screens().sync(player);
    }

    private void judge(Player player, Kind kind) {
        if (kind == Kind.CURRENT) {
            welcome(player);
            return;
        }
        String version = plugin.version();
        if (plugin.config().requireClientMod()) {
            plugin.getLogger().info("Refused " + player.getName() + ": client is " + kind);
            player.kick(Component.text(kind == Kind.OUTDATED
                    ? "Your WebGUI is out of date.\nThis server runs WebGUI " + version + " (protocol " + Protocol.VERSION + ")."
                    : "This server requires the WebGUI mod.\nIt runs WebGUI " + version + " (protocol " + Protocol.VERSION + ")."));
            return;
        }
        if (kind == Kind.OUTDATED) {
            plugin.getLogger().warning(player.getName() + " has an outdated WebGUI; the server runs " + version);
            player.sendMessage(Component.text("[WebGUI] This server runs WebGUI " + version + " (protocol " + Protocol.VERSION
                    + "). Your WebGUI is older and cannot receive its pages — update it to " + version + ".",
                    NamedTextColor.YELLOW));
        } else if (plugin.config().usesPages()) {
            plugin.getLogger().info(player.getName() + " joined without WebGUI; the server runs " + version);
            player.sendMessage(Component.text("[WebGUI] This server runs WebGUI " + version
                    + " and shows some of its interface through it. Your client does not have WebGUI,"
                    + " so those pages will not appear.", NamedTextColor.GRAY));
        }
    }
}
