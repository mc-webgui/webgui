package land.webgui.paper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import land.webgui.protocol.HudCommand;
import land.webgui.protocol.Protocol;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * {@code /webgui}, with the mod's syntax so guides and scripts work on both:
 *
 * <pre>
 * /webgui gui &lt;targets&gt; &lt;url&gt;
 * /webgui hud &lt;targets&gt; &lt;url&gt; [layer] [x y width height [z]]
 * /webgui hud &lt;targets&gt; close [layer]
 * /webgui emit &lt;targets&gt; &lt;event&gt; &lt;json&gt;
 * /webgui toast &lt;targets&gt; &lt;title&gt; [description]   (a title with spaces goes in quotes)
 * /webgui bind entity &lt;entities&gt; &lt;url&gt; [cancel_interaction]
 * /webgui unbind entity &lt;entities&gt;
 * /webgui bind block &lt;x&gt; &lt;y&gt; &lt;z&gt; &lt;url&gt; [cancel_interaction]
 * /webgui unbind block &lt;x&gt; &lt;y&gt; &lt;z&gt;
 * /webgui bind blocktype &lt;block|#tag&gt; &lt;url&gt; [cancel_interaction]
 * /webgui unbind blocktype &lt;block|#tag&gt;
 * /webgui bind item hand &lt;url&gt; [cancel_interaction]
 * /webgui bind item list
 * /webgui unbind item hand|&lt;number&gt;
 * /webgui bind npc &lt;id|selected&gt; &lt;url&gt; [cancel_interaction]
 * /webgui unbind npc &lt;id|selected&gt;
 * /webgui bind region &lt;region&gt; &lt;url&gt; [enter|leave] [gui|hud]
 * /webgui unbind region &lt;region&gt;
 * /webgui screen here &lt;id&gt; &lt;width&gt; &lt;height&gt; &lt;url&gt;
 * /webgui screen add &lt;id&gt; &lt;x&gt; &lt;y&gt; &lt;z&gt; &lt;facing&gt; &lt;width&gt; &lt;height&gt; &lt;url&gt;
 * /webgui screen remove|list|url|resolution|transparent|interactive|emit ...
 * /webgui reload
 * /webgui status [targets]
 * </pre>
 *
 * Targets are anything a vanilla command takes: a name, {@code @a}, {@code @p[distance=..5]}.
 * Coordinates too: {@code 12 64 -3}, {@code ~ ~-1 ~} or {@code ^ ^ ^2}, in the sender's world.
 */
final class Commands implements TabExecutor {

    private static final List<String> SUBCOMMANDS = List.of("gui", "hud", "emit", "toast", "bind", "unbind", "screen", "reload", "status");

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
            case "gui" -> {
                if (args.length < 3) {
                    return false;
                }
                open(sender, sub, args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            case "hud" -> {
                if (args.length < 3) {
                    return false;
                }
                String rest = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                if (args[2].equalsIgnoreCase("close")) {
                    closeHud(sender, args[1], rest);
                } else {
                    openHud(sender, args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
                }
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
            case "bind" -> {
                String kind = args.length < 2 ? "" : args[1].toLowerCase();
                if (kind.equals("entity") && args.length >= 4) {
                    bind(sender, args);
                } else if (kind.equals("block") && args.length >= 6) {
                    bindBlock(sender, args);
                } else if (args.length < 2 || !new RuleCommands(plugin).bind(sender, Arrays.copyOfRange(args, 1, args.length))) {
                    return false;
                }
            }
            case "unbind" -> {
                String kind = args.length < 2 ? "" : args[1].toLowerCase();
                if (kind.equals("entity") && args.length >= 3) {
                    unbind(sender, args[2]);
                } else if (kind.equals("block") && args.length >= 5) {
                    unbindBlock(sender, args);
                } else if (args.length < 2 || !new RuleCommands(plugin).unbind(sender, Arrays.copyOfRange(args, 1, args.length))) {
                    return false;
                }
            }
            case "screen" -> {
                if (args.length < 2) {
                    return false;
                }
                new ScreenCommands(plugin).run(sender, Arrays.copyOfRange(args, 1, args.length));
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

    private void openHud(CommandSender sender, String selector, String text) {
        HudCommand hud;
        try {
            hud = HudCommand.parse(text);
        } catch (IllegalArgumentException e) {
            sender.sendMessage(Component.text(e.getMessage(), NamedTextColor.RED));
            return;
        }
        List<Player> players = players(sender, selector);
        if (players == null) {
            return;
        }
        int sent = 0;
        List<String> without = new ArrayList<>();
        for (Player player : players) {
            try {
                if (plugin.pages().openHud(player, hud.layer(), hud.url(), hud.placement())) {
                    sent++;
                } else {
                    without.add(player.getName());
                }
            } catch (IllegalArgumentException tooLong) {
                sender.sendMessage(Component.text("That URL is too long: a client accepts "
                        + Protocol.MAX_URL_LENGTH + " characters, token included.", NamedTextColor.RED));
                return;
            }
        }
        reportHud(sender, "Web HUD", hud.layer(), sent, without);
    }

    private void closeHud(CommandSender sender, String selector, String text) {
        String layer = HudCommand.closeLayer(text);
        if (layer == null) {
            sender.sendMessage(Component.text("Not a layer name: " + text, NamedTextColor.RED));
            return;
        }
        List<Player> players = players(sender, selector);
        if (players == null) {
            return;
        }
        int sent = 0;
        List<String> without = new ArrayList<>();
        for (Player player : players) {
            if (plugin.pages().closeHud(player, layer)) {
                sent++;
            } else {
                without.add(player.getName());
            }
        }
        reportHud(sender, "Web HUD closed", layer, sent, without);
    }

    private void reportHud(CommandSender sender, String what, String layer, int sent, List<String> without) {
        boolean main = Protocol.MAIN_HUD_LAYER.equals(layer);
        sender.sendMessage(Component.text(what + (main ? "" : " (layer " + layer + ")") + " → " + sent + " player(s)",
                NamedTextColor.GREEN));
        if (main) {
            reportWithout(sender, without);
        } else if (!without.isEmpty()) {
            sender.sendMessage(Component.text("Skipped, with no WebGUI or one without HUD layers (before 2.11.0): "
                    + String.join(", ", without), NamedTextColor.YELLOW));
        }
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

    /**
     * {@code /webgui bind entity <entities> <url> [cancel_interaction]}, as on the mod. The URL may
     * be quoted; {@code {entity_id}}, {@code {player_name}} and the other variables in it are
     * filled in when the entity is clicked.
     */
    private void bind(CommandSender sender, String[] args) {
        List<Entity> entities = entities(sender, args[2]);
        if (entities == null) {
            return;
        }
        Bindings.Binding binding = binding(Arrays.copyOfRange(args, 3, args.length));
        if (binding == null) {
            sender.sendMessage(Component.text("Usage: /webgui bind entity <entities> <url> [true|false]", NamedTextColor.RED));
            return;
        }
        String url = binding.urlTemplate();
        for (Entity entity : entities) {
            plugin.bindings().bind(entity, binding);
        }
        sender.sendMessage(Component.text("WebGUI: bound " + entities.size() + " entity/entities -> " + url, NamedTextColor.GREEN));
    }

    private void unbind(CommandSender sender, String selector) {
        List<Entity> entities = entities(sender, selector);
        if (entities == null) {
            return;
        }
        int removed = 0;
        for (Entity entity : entities) {
            if (plugin.bindings().unbind(entity)) {
                removed++;
            }
        }
        sender.sendMessage(Component.text("WebGUI: unbound " + removed + " entity/entities", NamedTextColor.GREEN));
    }

    /**
     * {@code /webgui bind block <x> <y> <z> <url> [cancel_interaction]}, as on the mod: a right
     * click on the block at that position, in the sender's world, opens the page.
     */
    private void bindBlock(CommandSender sender, String[] args) {
        Block block = block(sender, args[2], args[3], args[4]);
        if (block == null) {
            return;
        }
        Bindings.Binding binding = binding(Arrays.copyOfRange(args, 5, args.length));
        if (binding == null) {
            sender.sendMessage(Component.text("Usage: /webgui bind block <x> <y> <z> <url> [true|false]", NamedTextColor.RED));
            return;
        }
        plugin.bindings().bind(block, binding);
        sender.sendMessage(Component.text("WebGUI: bound block " + where(block) + " -> " + binding.urlTemplate(),
                NamedTextColor.GREEN));
    }

    private void unbindBlock(CommandSender sender, String[] args) {
        Block block = block(sender, args[2], args[3], args[4]);
        if (block == null) {
            return;
        }
        sender.sendMessage(Component.text(plugin.bindings().unbind(block)
                ? "WebGUI: unbound block " + where(block)
                : "WebGUI: no page is bound to block " + where(block), NamedTextColor.GREEN));
    }

    private static String where(Block block) {
        return block.getX() + "," + block.getY() + "," + block.getZ() + " in " + block.getWorld().getKey();
    }

    /**
     * {@code <url> [true|false]}, the URL quoted when it has spaces; null when it is not that.
     * {@code {entity_id}}, {@code {block_pos}}, {@code {player_name}} and the other variables in
     * the URL are filled in at the click.
     */
    static Bindings.Binding binding(String[] args) {
        String rest = String.join(" ", args).strip();
        String url;
        String tail;
        if (rest.startsWith("\"") && rest.indexOf('"', 1) > 0) {
            int close = rest.indexOf('"', 1);
            url = rest.substring(1, close);
            tail = rest.substring(close + 1).strip();
        } else {
            int space = rest.indexOf(' ');
            url = space < 0 ? rest : rest.substring(0, space);
            tail = space < 0 ? "" : rest.substring(space + 1).strip();
        }
        if (url.isEmpty() || !(tail.isEmpty() || tail.equalsIgnoreCase("true") || tail.equalsIgnoreCase("false"))) {
            return null;
        }
        return new Bindings.Binding(url, tail.equalsIgnoreCase("true"));
    }

    /**
     * The block at these coordinates in the sender's world, or null after telling the sender why.
     * Relative and local coordinates count from where the sender is, as in a vanilla command: a
     * player's feet, or the middle of a command block.
     */
    private static Block block(CommandSender sender, String x, String y, String z) {
        CommandSender source = sender instanceof ProxiedCommandSender proxied ? proxied.getCallee() : sender;
        Location from = source instanceof Entity entity ? entity.getLocation()
                : source instanceof BlockCommandSender commandBlock ? commandBlock.getBlock().getLocation().add(0.5, 0.5, 0.5)
                : null;
        if (from == null || from.getWorld() == null) {
            sender.sendMessage(Component.text("Only a player or a command block can bind blocks: the block is in their world.",
                    NamedTextColor.RED));
            return null;
        }
        int[] pos;
        try {
            pos = blockPos(x, y, z, from.getX(), from.getY(), from.getZ(), from.getYaw(), from.getPitch());
        } catch (IllegalArgumentException bad) {
            sender.sendMessage(Component.text(bad.getMessage(), NamedTextColor.RED));
            return null;
        }
        World world = from.getWorld();
        if (pos[1] < world.getMinHeight() || pos[1] >= world.getMaxHeight()) {
            sender.sendMessage(Component.text("That position is out of the world", NamedTextColor.RED));
            return null;
        }
        if (!world.isChunkLoaded(pos[0] >> 4, pos[2] >> 4)) {
            sender.sendMessage(Component.text("That position is not loaded", NamedTextColor.RED));
            return null;
        }
        return world.getBlockAt(pos[0], pos[1], pos[2]);
    }

    /**
     * Block coordinates as a vanilla command reads them: each absolute ({@code 12}) or relative
     * ({@code ~}, {@code ~-1.5}), or all three local ({@code ^left ^up ^forward}, along where the
     * source looks), from a source at {@code x y z} looking along {@code yaw} and {@code pitch}.
     *
     * @throws IllegalArgumentException with a message for the sender, when they are not coordinates
     */
    static int[] blockPos(String xs, String ys, String zs, double x, double y, double z, float yaw, float pitch) {
        int local = 0;
        for (String p : new String[]{xs, ys, zs}) {
            if (p.startsWith("^")) {
                local++;
            }
        }
        if (local == 3) {
            double left = offset(xs);
            double up = offset(ys);
            double forwards = offset(zs);
            // The same vectors as vanilla's local coordinates: forward along the view, up
            // perpendicular to it, left perpendicular to both.
            double f = Math.cos(Math.toRadians(yaw + 90.0));
            double g = Math.sin(Math.toRadians(yaw + 90.0));
            double h = Math.cos(Math.toRadians(-pitch));
            double i = Math.sin(Math.toRadians(-pitch));
            double j = Math.cos(Math.toRadians(-pitch + 90.0));
            double k = Math.sin(Math.toRadians(-pitch + 90.0));
            double[] fw = {f * h, i, g * h};
            double[] upv = {f * j, k, g * j};
            double[] lf = {
                    -(fw[1] * upv[2] - fw[2] * upv[1]),
                    -(fw[2] * upv[0] - fw[0] * upv[2]),
                    -(fw[0] * upv[1] - fw[1] * upv[0])};
            return new int[]{
                    (int) Math.floor(x + fw[0] * forwards + upv[0] * up + lf[0] * left),
                    (int) Math.floor(y + fw[1] * forwards + upv[1] * up + lf[1] * left),
                    (int) Math.floor(z + fw[2] * forwards + upv[2] * up + lf[2] * left)};
        }
        if (local > 0) {
            throw new IllegalArgumentException("Cannot mix world and local coordinates (everything must either use ^ or not)");
        }
        return new int[]{coordinate(xs, x), coordinate(ys, y), coordinate(zs, z)};
    }

    private static int coordinate(String s, double base) {
        if (s.startsWith("~")) {
            return (int) Math.floor(base + offset(s));
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected a whole number or ~ for a block coordinate, got " + s);
        }
    }

    /** The number after {@code ~} or {@code ^}, zero when there is none. */
    private static double offset(String s) {
        String n = s.substring(1);
        if (n.isEmpty()) {
            return 0;
        }
        try {
            double d = Double.parseDouble(n);
            if (Double.isFinite(d)) {
                return d;
            }
        } catch (NumberFormatException ignored) {
            // Said below.
        }
        throw new IllegalArgumentException("Expected a number after " + s.charAt(0) + ", got " + s);
    }

    /** The entities a selector names, players excluded, or null after telling the sender why. */
    private static List<Entity> entities(CommandSender sender, String selector) {
        List<Entity> found;
        try {
            found = Bukkit.selectEntities(sender, selector);
        } catch (IllegalArgumentException bad) {
            sender.sendMessage(Component.text("Bad target " + selector + ": " + bad.getMessage(), NamedTextColor.RED));
            return null;
        }
        List<Entity> entities = found.stream().filter(e -> !(e instanceof Player)).collect(Collectors.toList());
        if (entities.isEmpty()) {
            sender.sendMessage(Component.text("No entity was found", NamedTextColor.RED));
            return null;
        }
        return entities;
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
        if (sub.equals("screen")) {
            return ScreenCommands.complete(plugin, Arrays.copyOfRange(args, 1, args.length));
        }
        if (args.length == 2 && (sub.equals("bind") || sub.equals("unbind"))) {
            return filter(List.of("entity", "block", "blocktype", "item", "npc", "region"), args[1]);
        }
        if (args.length >= 3 && (sub.equals("bind") || sub.equals("unbind"))) {
            List<String> rule = RuleCommands.complete(sub.equals("bind"), Arrays.copyOfRange(args, 1, args.length));
            if (rule != null) {
                return rule;
            }
        }
        if (args.length >= 3 && (sub.equals("bind") || sub.equals("unbind")) && args[1].equalsIgnoreCase("block")) {
            // <x> <y> <z>, then the URL and the flag as for an entity, two arguments later.
            if (args.length <= 5) {
                return filter(coordinates(sender, args.length - 3), args[args.length - 1]);
            }
            if (args.length == 6 && sub.equals("bind")) {
                return filter(List.of("https://", "webgui://"), args[5]);
            }
            if (args.length == 7 && sub.equals("bind")) {
                return filter(List.of("true", "false"), args[6]);
            }
            return List.of();
        }
        if (args.length == 3 && (sub.equals("bind") || sub.equals("unbind"))) {
            return filter(List.of("@e[type=villager,limit=1,sort=nearest]", "@e[limit=1,sort=nearest]"), args[2]);
        }
        if (args.length == 4 && sub.equals("bind")) {
            return filter(List.of("https://", "webgui://"), args[3]);
        }
        if (args.length == 5 && sub.equals("bind")) {
            return filter(List.of("true", "false"), args[4]);
        }
        if (args.length == 2 && List.of("gui", "hud", "emit", "toast", "status").contains(sub)) {
            List<String> options = new ArrayList<>(List.of("@a", "@p", "@s", "@r"));
            Bukkit.getOnlinePlayers().forEach(p -> options.add(p.getName()));
            return filter(options, args[1]);
        }
        if (args.length == 3 && sub.equals("gui")) {
            return filter(List.of("https://", "webgui://"), args[2]);
        }
        if (args.length == 3 && sub.equals("hud")) {
            return filter(List.of("https://", "webgui://", "close"), args[2]);
        }
        if (args.length == 4 && sub.equals("hud")) {
            return filter(List.of(Protocol.MAIN_HUD_LAYER), args[3]);
        }
        return List.of();
    }

    /**
     * What vanilla offers for a block position: the block the player looks at, and {@code ~},
     * from the coordinate being typed ({@code axis} 0 for x) to the last.
     */
    private static List<String> coordinates(CommandSender sender, int axis) {
        Block target = null;
        if (sender instanceof Player player) {
            try {
                target = player.getTargetBlockExact(5);
            } catch (RuntimeException ignored) {
                // Looking into an unloaded chunk or the like: offer ~ alone.
            }
        }
        List<String> options = new ArrayList<>();
        if (target != null) {
            int[] at = {target.getX(), target.getY(), target.getZ()};
            StringBuilder s = new StringBuilder();
            for (int i = axis; i < 3; i++) {
                s.append(i == axis ? "" : " ").append(at[i]);
                options.add(s.toString());
            }
        }
        StringBuilder s = new StringBuilder();
        for (int i = axis; i < 3; i++) {
            s.append(i == axis ? "~" : " ~");
            options.add(s.toString());
        }
        return options;
    }

    static List<String> filter(List<String> options, String prefix) {
        String p = prefix.toLowerCase();
        return options.stream().filter(o -> o.toLowerCase().startsWith(p)).collect(Collectors.toList());
    }
}
