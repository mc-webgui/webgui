package land.webgui.paper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import land.webgui.protocol.Protocol;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * {@code /webgui}, with the mod's syntax so guides and scripts work on both:
 *
 * <pre>
 * /webgui gui &lt;targets&gt; &lt;url&gt;
 * /webgui hud &lt;targets&gt; &lt;url&gt;
 * /webgui emit &lt;targets&gt; &lt;event&gt; &lt;json&gt;
 * /webgui toast &lt;targets&gt; &lt;title&gt; [description]   (a title with spaces goes in quotes)
 * /webgui reload
 * /webgui status [targets]
 * </pre>
 *
 * Targets are anything a vanilla command takes: a name, {@code @a}, {@code @p[distance=..5]}.
 */
final class Commands implements TabExecutor {

    private static final List<String> SUBCOMMANDS = List.of("gui", "hud", "emit", "toast", "reload", "status");

    private final WebGUIPaper plugin;

    Commands(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            return false;
        }
        String sub = args[0].toLowerCase();
        if (!SUBCOMMANDS.contains(sub)) {
            return false;
        }
        if (!sender.hasPermission("webgui.command." + sub)) {
            sender.sendMessage(Component.text("You do not have permission to use /webgui " + sub + ".", NamedTextColor.RED));
            return true;
        }
        switch (sub) {
            case "gui", "hud" -> {
                if (args.length < 3) {
                    return false;
                }
                open(sender, sub, args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            case "emit" -> {
                if (args.length < 4) {
                    return false;
                }
                emit(sender, args[1], args[2], String.join(" ", Arrays.copyOfRange(args, 3, args.length)));
            }
            case "toast" -> {
                if (args.length < 3) {
                    return false;
                }
                toast(sender, args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            case "reload" -> {
                plugin.reload();
                sender.sendMessage(Component.text("WebGUI: reloaded " + plugin.configPath(), NamedTextColor.GREEN));
            }
            case "status" -> status(sender, args.length >= 2 ? args[1] : "@a");
            default -> {
                return false;
            }
        }
        return true;
    }

    private void open(CommandSender sender, String mode, String selector, String url) {
        List<Player> players = players(sender, selector);
        if (players == null) {
            return;
        }
        int sent = 0;
        List<String> without = new ArrayList<>();
        for (Player player : players) {
            boolean ok;
            try {
                ok = plugin.pages().open(player, mode.equals("gui") ? Protocol.MODE_GUI : Protocol.MODE_HUD, url);
            } catch (IllegalArgumentException tooLong) {
                sender.sendMessage(Component.text("That URL is too long: a client accepts "
                        + Protocol.MAX_URL_LENGTH + " characters, token included.", NamedTextColor.RED));
                return;
            }
            if (ok) {
                sent++;
            } else {
                without.add(player.getName());
            }
        }
        sender.sendMessage(Component.text((mode.equals("gui") ? "Web GUI" : "Web HUD") + " → " + sent + " player(s)",
                NamedTextColor.GREEN));
        reportWithout(sender, without);
    }

    private void emit(CommandSender sender, String selector, String event, String json) {
        List<Player> players = players(sender, selector);
        if (players == null) {
            return;
        }
        int sent = 0;
        List<String> without = new ArrayList<>();
        for (Player player : players) {
            try {
                if (plugin.pages().emit(player, event, json)) {
                    sent++;
                } else {
                    without.add(player.getName());
                }
            } catch (IllegalArgumentException tooLong) {
                sender.sendMessage(Component.text("Event name or data too long: " + tooLong.getMessage(), NamedTextColor.RED));
                return;
            }
        }
        sender.sendMessage(Component.text("WebGUI: " + event + " → " + sent + " player(s)", NamedTextColor.GREEN));
        reportWithout(sender, without);
    }

    /** {@code "Server restart" in 5 minutes}: the quoted part is the title, the rest the second line. */
    private void toast(CommandSender sender, String selector, String text) {
        String title;
        String description;
        String t = text.strip();
        if (t.startsWith("\"") && t.indexOf('"', 1) > 0) {
            int close = t.indexOf('"', 1);
            title = t.substring(1, close);
            description = t.substring(close + 1).strip();
        } else {
            int space = t.indexOf(' ');
            title = space < 0 ? t : t.substring(0, space);
            description = space < 0 ? "" : t.substring(space + 1).strip();
        }
        List<Player> players = players(sender, selector);
        if (players == null) {
            return;
        }
        int sent = 0;
        List<String> without = new ArrayList<>();
        for (Player player : players) {
            if (plugin.pages().toast(player, title, description, null)) {
                sent++;
            } else {
                without.add(player.getName());
            }
        }
        sender.sendMessage(Component.text("WebGUI: toast → " + sent + " player(s)", NamedTextColor.GREEN));
        reportWithout(sender, without);
    }

    private void status(CommandSender sender, String selector) {
        // The version first and always: it is what an operator checking an empty server wants.
        sender.sendMessage(Component.text("WebGUI " + plugin.version() + " for Paper, protocol " + Protocol.VERSION));
        if (selector.equals("@a") && Bukkit.getOnlinePlayers().isEmpty()) {
            sender.sendMessage(Component.text(" No players online.", NamedTextColor.GRAY));
            return;
        }
        List<Player> players = players(sender, selector);
        if (players == null) {
            return;
        }
        for (Player player : players) {
            Set<String> ours = new TreeSet<>();
            for (String channel : player.getListeningPluginChannels()) {
                if (channel.startsWith(Protocol.NAMESPACE + ":")) {
                    ours.add(channel.substring(Protocol.NAMESPACE.length() + 1));
                }
            }
            sender.sendMessage(Component.text(" " + player.getName() + ": " + Clients.kind(player)
                    + (plugin.clients().greeted(player) ? ", greeted" : "")
                    + (ours.isEmpty() ? "" : " [" + String.join(", ", ours) + "]"), NamedTextColor.GRAY));
        }
    }

    private static void reportWithout(CommandSender sender, List<String> without) {
        if (!without.isEmpty()) {
            sender.sendMessage(Component.text("Without WebGUI, so not sent: " + String.join(", ", without),
                    NamedTextColor.YELLOW));
        }
    }

    /** The players a selector names, or null after telling the sender what was wrong with it. */
    private static List<Player> players(CommandSender sender, String selector) {
        List<Entity> entities;
        try {
            entities = Bukkit.selectEntities(sender, selector);
        } catch (IllegalArgumentException bad) {
            sender.sendMessage(Component.text("Bad target " + selector + ": " + bad.getMessage(), NamedTextColor.RED));
            return null;
        }
        List<Player> players = entities.stream().filter(e -> e instanceof Player).map(e -> (Player) e)
                .collect(Collectors.toList());
        if (players.isEmpty()) {
            sender.sendMessage(Component.text("No player was found", NamedTextColor.RED));
            return null;
        }
        return players;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) {
            return filter(SUBCOMMANDS.stream().filter(s -> sender.hasPermission("webgui.command." + s))
                    .collect(Collectors.toList()), args[0]);
        }
        String sub = args[0].toLowerCase();
        if (args.length == 2 && List.of("gui", "hud", "emit", "toast", "status").contains(sub)) {
            List<String> options = new ArrayList<>(List.of("@a", "@p", "@s", "@r"));
            Bukkit.getOnlinePlayers().forEach(p -> options.add(p.getName()));
            return filter(options, args[1]);
        }
        if (args.length == 3 && (sub.equals("gui") || sub.equals("hud"))) {
            return filter(List.of("https://", "webgui://"), args[2]);
        }
        return List.of();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String p = prefix.toLowerCase();
        return options.stream().filter(o -> o.toLowerCase().startsWith(p)).collect(Collectors.toList());
    }
}
