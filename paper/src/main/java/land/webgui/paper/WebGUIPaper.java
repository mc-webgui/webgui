package land.webgui.paper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

/**
 * Prototype of WebGUI's server side on Paper.
 *
 * <p>It answers one question before any more is built: whether the WebGUI client mod, unchanged,
 * can be driven by a plugin. That comes down to whether each loader's client tells a non-modded
 * server which channels it listens on. Paper delivers a plugin message only on a channel the
 * client registered, and drops the rest without a word, so a client that never registers looks
 * exactly like a client without the mod. Hence the logging on join and {@code /webgui status}.
 *
 * <p>Covered: the handshake, opening a GUI or HUD, events to a page, and events from a page
 * (echoed back, so a test page sees the round trip). Not covered: signed tokens, entity binding,
 * the death screen, server-hosted pages, config.
 */
public final class WebGUIPaper extends JavaPlugin implements Listener, PluginMessageListener, TabExecutor {

    // Mirrors of the constants in the mod's WebviewNetworking and WebviewPayloads. They move
    // into a shared module when the plugin stops being a prototype.
    static final int PROTOCOL_VERSION = 1;
    static final int MODE_GUI = 0;
    static final int MODE_HUD = 1;
    static final int MAX_URL_LENGTH = 16384;
    static final int MAX_EVENT_NAME_LENGTH = 256;
    static final int MAX_EVENT_DATA_LENGTH = 32_768;
    static final int MAX_VERSION_LENGTH = 64;

    static final String HELLO = "webgui:hello";
    static final String OPEN_WEB = "webgui:open_web";
    static final String EMIT_TO_PAGE = "webgui:emit_to_page";
    static final String TRUSTED_ORIGINS = "webgui:trusted_origins";
    static final String PAGE_EVENT = "webgui:page_event";

    /** Players already told who we are, so a client that registers twice is greeted once. */
    private final Set<UUID> greeted = ConcurrentHashMap.newKeySet();

    @Override
    public void onEnable() {
        var messenger = getServer().getMessenger();
        messenger.registerOutgoingPluginChannel(this, HELLO);
        messenger.registerOutgoingPluginChannel(this, OPEN_WEB);
        messenger.registerOutgoingPluginChannel(this, EMIT_TO_PAGE);
        messenger.registerOutgoingPluginChannel(this, TRUSTED_ORIGINS);
        messenger.registerIncomingPluginChannel(this, PAGE_EVENT, this);

        getServer().getPluginManager().registerEvents(this, this);
        var command = getCommand("webgui");
        if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
        }
        getLogger().info("WebGUI for Paper " + version() + " (prototype, protocol " + PROTOCOL_VERSION + ")");
    }

    private String version() {
        return "paper-" + getDescription().getVersion();
    }

    // --- Handshake -----------------------------------------------------------------------

    /**
     * The client announces its channels with {@code minecraft:register}, which may arrive before
     * or after the join event depending on the loader and the version, so both places try.
     */
    @EventHandler
    public void onRegister(PlayerRegisterChannelEvent event) {
        if (HELLO.equals(event.getChannel()) && event.getPlayer().isOnline()) {
            greet(event.getPlayer());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // A tick later, so registrations sent alongside the join have been processed.
        Bukkit.getScheduler().runTask(this, () -> {
            if (!player.isOnline()) {
                return;
            }
            getLogger().info(player.getName() + " listens on: " + describeChannels(player));
            greet(player);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        greeted.remove(event.getPlayer().getUniqueId());
    }

    private void greet(Player player) {
        if (!listens(player, HELLO) || !greeted.add(player.getUniqueId())) {
            return;
        }
        send(player, HELLO, new Wire.Writer()
                .varInt(PROTOCOL_VERSION)
                .string(version(), MAX_VERSION_LENGTH)
                .bytes());
        getLogger().info("Sent hello to " + player.getName());
    }

    // --- Server to page --------------------------------------------------------------------

    /** @return whether the client could receive it; false means it does not have the mod */
    boolean open(Player player, int mode, String url) {
        return send(player, OPEN_WEB, new Wire.Writer()
                .varInt(PROTOCOL_VERSION)
                .varInt(mode)
                .string(url, MAX_URL_LENGTH)
                .bytes());
    }

    boolean emit(Player player, String event, String json) {
        return send(player, EMIT_TO_PAGE, new Wire.Writer()
                .string(event, MAX_EVENT_NAME_LENGTH)
                .string(json, MAX_EVENT_DATA_LENGTH)
                .bytes());
    }

    private boolean send(Player player, String channel, byte[] payload) {
        if (!listens(player, channel)) {
            return false;
        }
        player.sendPluginMessage(this, channel, payload);
        return true;
    }

    private static boolean listens(Player player, String channel) {
        return player.getListeningPluginChannels().contains(channel);
    }

    private static String describeChannels(Player player) {
        Set<String> ours = new TreeSet<>();
        for (String channel : player.getListeningPluginChannels()) {
            if (channel.startsWith("webgui:")) {
                ours.add(channel);
            }
        }
        return ours.isEmpty() ? "no webgui channels" : String.join(", ", ours);
    }

    // --- Page to server --------------------------------------------------------------------

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!PAGE_EVENT.equals(channel)) {
            return;
        }
        String event;
        String json;
        try {
            var reader = new Wire.Reader(message);
            event = reader.string(MAX_EVENT_NAME_LENGTH);
            json = reader.string(MAX_EVENT_DATA_LENGTH);
        } catch (IllegalArgumentException e) {
            getLogger().warning("Malformed page event from " + player.getName() + ": " + e.getMessage());
            return;
        }
        getLogger().info("[page -> server] " + player.getName() + " " + event + " " + json);
        // Back to the page, so a test page can see that the round trip works.
        emit(player, "paper:echo", "{\"channel\":" + quote(event) + ",\"data\":" + json + "}");
    }

    private static String quote(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }

    // --- Command ---------------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            return false;
        }
        String sub = args[0].toLowerCase();
        if (sub.equals("status")) {
            return status(sender, args);
        }
        if ((sub.equals("gui") || sub.equals("hud")) && args.length >= 3) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "No player named " + args[1]);
                return true;
            }
            String url = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
            boolean sent = open(target, sub.equals("gui") ? MODE_GUI : MODE_HUD, url);
            report(sender, target, sent, "Opened " + sub + " for " + target.getName());
            return true;
        }
        if (sub.equals("trust") && args.length >= 3) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "No player named " + args[1]);
                return true;
            }
            // Newline-joined, as the mod's trustedCommandOrigins are sent.
            String origins = String.join("\n", Arrays.copyOfRange(args, 2, args.length));
            boolean sent = send(target, TRUSTED_ORIGINS, new Wire.Writer()
                    .string(origins, MAX_EVENT_DATA_LENGTH)
                    .bytes());
            report(sender, target, sent, "Trusted origins sent to " + target.getName());
            return true;
        }
        if (sub.equals("emit") && args.length >= 4) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "No player named " + args[1]);
                return true;
            }
            String json = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
            boolean sent = emit(target, args[2], json);
            report(sender, target, sent, "Sent " + args[2] + " to " + target.getName());
            return true;
        }
        return false;
    }

    private static void report(CommandSender sender, Player target, boolean sent, String ok) {
        if (sent) {
            sender.sendMessage(ChatColor.GREEN + ok);
        } else {
            sender.sendMessage(ChatColor.RED + target.getName()
                    + "'s client has not registered the WebGUI channels. Either it does not have"
                    + " the mod, or its loader does not announce channels to a Paper server.");
        }
    }

    private boolean status(CommandSender sender, String[] args) {
        List<Player> players = new ArrayList<>();
        if (args.length >= 2) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "No player named " + args[1]);
                return true;
            }
            players.add(target);
        } else {
            players.addAll(Bukkit.getOnlinePlayers());
        }
        sender.sendMessage("WebGUI " + version() + ", protocol " + PROTOCOL_VERSION);
        for (Player player : players) {
            sender.sendMessage(" " + player.getName() + ": " + describeChannels(player)
                    + (greeted.contains(player.getUniqueId()) ? " (greeted)" : ""));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) {
            return filter(List.of("gui", "hud", "emit", "trust", "status"), args[0]);
        }
        if (args.length == 2) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList()), args[1]);
        }
        return List.of();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String p = prefix.toLowerCase();
        return options.stream().filter(o -> o.toLowerCase().startsWith(p)).collect(Collectors.toList());
    }
}
