package land.webgui.paper;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import land.webgui.protocol.Screens;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * {@code /webgui screen ...}, with the mod's syntax:
 *
 * <pre>
 * here &lt;id&gt; &lt;width&gt; &lt;height&gt; &lt;url&gt;    on the block face you look at, or in front of you
 * add &lt;id&gt; &lt;x&gt; &lt;y&gt; &lt;z&gt; &lt;facing&gt; &lt;width&gt; &lt;height&gt; &lt;url&gt;
 * remove &lt;id&gt;
 * list
 * url &lt;id&gt; &lt;url&gt;
 * resolution &lt;id&gt; &lt;pixels per block&gt;
 * transparent &lt;id&gt; &lt;true|false&gt;
 * interactive &lt;id&gt; &lt;true|false&gt;
 * emit &lt;id&gt; &lt;event&gt; [json]
 * </pre>
 *
 * Coordinates take {@code ~} as the vanilla commands do. The same id again replaces a screen,
 * which is also how one is moved.
 */
final class ScreenCommands {

    private static final double PLACE_REACH = 24;
    private static final double FACE_GAP = 0.02;
    private static final List<String> ACTIONS =
            List.of("here", "add", "remove", "list", "url", "resolution", "transparent", "interactive", "emit");
    private static final List<String> FACINGS = List.of("north", "south", "east", "west", "up", "down");

    private final WebGUIPaper plugin;

    ScreenCommands(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    void run(CommandSender sender, String[] a) {
        try {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "here" -> here(sender, a);
                case "add" -> add(sender, a);
                case "remove" -> {
                    need(a, 2, "remove <id>");
                    if (plugin.screens().remove(a[1])) {
                        ok(sender, "screen " + a[1] + " removed");
                    } else {
                        fail(sender, "no screen " + a[1]);
                    }
                }
                case "list" -> list(sender);
                case "url" -> {
                    need(a, 3, "url <id> <url>");
                    String url = String.join(" ", Arrays.copyOfRange(a, 2, a.length));
                    change(sender, a[1], s -> s.withUrl(url));
                }
                case "resolution" -> {
                    need(a, 3, "resolution <id> <" + Screens.MIN_RESOLUTION + "-" + Screens.MAX_RESOLUTION + ">");
                    int px = Integer.parseInt(a[2]);
                    change(sender, a[1], s -> new Screens.Screen(s.id(), s.world(), s.x(), s.y(), s.z(), s.yaw(),
                            s.pitch(), s.width(), s.height(), s.url(), px, s.transparent(), s.interactive()));
                }
                case "transparent" -> {
                    need(a, 3, "transparent <id> <true|false>");
                    boolean on = Boolean.parseBoolean(a[2]);
                    change(sender, a[1], s -> new Screens.Screen(s.id(), s.world(), s.x(), s.y(), s.z(), s.yaw(),
                            s.pitch(), s.width(), s.height(), s.url(), s.resolution(), on, s.interactive()));
                }
                case "interactive" -> {
                    need(a, 3, "interactive <id> <true|false>");
                    boolean on = Boolean.parseBoolean(a[2]);
                    change(sender, a[1], s -> s.withInteractive(on));
                }
                case "emit" -> {
                    need(a, 3, "emit <id> <event> [json]");
                    String json = a.length > 3 ? String.join(" ", Arrays.copyOfRange(a, 3, a.length)) : null;
                    if (json != null) {
                        com.google.gson.JsonParser.parseString(json);
                    }
                    if (plugin.screens().emit(a[1], a[2], json)) {
                        ok(sender, a[2] + " -> screen " + a[1]);
                    } else {
                        fail(sender, "no screen " + a[1]);
                    }
                }
                default -> fail(sender, "Usage: /webgui screen " + String.join("|", ACTIONS) + " ...");
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            // NumberFormatException and Gson's JsonSyntaxException are among these.
            fail(sender, e.getMessage());
        }
    }

    private void here(CommandSender sender, String[] a) {
        need(a, 5, "here <id> <width> <height> <url>");
        if (!(sender instanceof Player player)) {
            fail(sender, "only a player can place a screen where they look; use add");
            return;
        }
        Location eye = player.getEyeLocation();
        RayTraceResult hit = player.rayTraceBlocks(PLACE_REACH);
        Vector centre;
        float yaw;
        float pitch;
        if (hit != null && hit.getHitBlockFace() != null) {
            BlockFace face = hit.getHitBlockFace();
            centre = hit.getHitPosition().add(new Vector(face.getModX(), face.getModY(), face.getModZ()).multiply(FACE_GAP));
            float[] f = Screens.facing(face.name());
            yaw = f[0];
            pitch = f[1];
            // On a floor or a ceiling, turned to read the right way up from where the player stands.
            if (pitch < 0) {
                yaw = eye.getYaw() + 180f;
            } else if (pitch > 0) {
                yaw = eye.getYaw();
            }
        } else {
            Vector flat = eye.getDirection().setY(0);
            if (flat.lengthSquared() < 1e-6) {
                flat = new Vector(0, 0, 1);
            }
            centre = eye.toVector().add(flat.normalize().multiply(3));
            yaw = eye.getYaw() + 180f;
            pitch = 0f;
        }
        place(sender, a[1], new Location(player.getWorld(), centre.getX(), centre.getY(), centre.getZ()), yaw, pitch,
                Double.parseDouble(a[2]), Double.parseDouble(a[3]), String.join(" ", Arrays.copyOfRange(a, 4, a.length)));
    }

    private void add(CommandSender sender, String[] a) {
        need(a, 9, "add <id> <x> <y> <z> <facing> <width> <height> <url>");
        Location origin = origin(sender);
        if (origin == null) {
            fail(sender, "no world to place it in");
            return;
        }
        float[] f = Screens.facing(a[5]);
        if (f == null) {
            fail(sender, "facing must be one of " + String.join(", ", FACINGS));
            return;
        }
        Location at = new Location(origin.getWorld(), coordinate(a[2], origin.getX()),
                coordinate(a[3], origin.getY()), coordinate(a[4], origin.getZ()));
        place(sender, a[1], at, f[0], f[1], Double.parseDouble(a[6]), Double.parseDouble(a[7]),
                String.join(" ", Arrays.copyOfRange(a, 8, a.length)));
    }

    private void place(CommandSender sender, String id, Location at, float yaw, float pitch,
                       double width, double height, String url) {
        Screens.Screen previous = plugin.screens().get(id).orElse(null);
        Screens.Screen screen = new Screens.Screen(id, at.getWorld().getKey().toString(),
                round(at.getX()), round(at.getY()), round(at.getZ()), yaw, pitch, width, height, url,
                previous != null ? previous.resolution() : Screens.DEFAULT_RESOLUTION,
                previous != null && previous.transparent(),
                previous == null || previous.interactive());
        plugin.screens().put(screen);
        ok(sender, "screen " + id + (previous != null ? " replaced" : " placed") + " at "
                + screen.x() + " " + screen.y() + " " + screen.z());
    }

    private void list(CommandSender sender) {
        List<Screens.Screen> all = plugin.screens().all();
        if (all.isEmpty()) {
            sender.sendMessage(Component.text("WebGUI: no screens", NamedTextColor.GRAY));
            return;
        }
        sender.sendMessage(Component.text("WebGUI: " + all.size() + " screen(s)", NamedTextColor.GREEN));
        for (Screens.Screen s : all) {
            sender.sendMessage(Component.text("  " + s.id() + " (" + s.world() + " " + s.x() + " " + s.y() + " "
                    + s.z() + ", " + s.width() + "x" + s.height() + ") " + s.url(), NamedTextColor.GRAY));
        }
    }

    private interface Change {
        Screens.Screen apply(Screens.Screen screen);
    }

    private void change(CommandSender sender, String id, Change change) {
        Screens.Screen screen = plugin.screens().get(id).orElse(null);
        if (screen == null) {
            fail(sender, "no screen " + id);
            return;
        }
        plugin.screens().put(change.apply(screen));
        ok(sender, "screen " + id + " updated");
    }

    static List<String> complete(WebGUIPaper plugin, String[] a) {
        if (a.length == 1) {
            return Commands.filter(ACTIONS, a[0]);
        }
        String action = a[0].toLowerCase(Locale.ROOT);
        if (a.length == 2 && List.of("remove", "url", "resolution", "transparent", "interactive", "emit").contains(action)) {
            return Commands.filter(plugin.screens().all().stream().map(Screens.Screen::id).toList(), a[1]);
        }
        if (action.equals("add") && a.length >= 3 && a.length <= 5) {
            return Commands.filter(List.of("~"), a[a.length - 1]);
        }
        if (action.equals("add") && a.length == 6) {
            return Commands.filter(FACINGS, a[5]);
        }
        if ((action.equals("transparent") || action.equals("interactive")) && a.length == 3) {
            return Commands.filter(List.of("true", "false"), a[2]);
        }
        boolean urlArg = (action.equals("here") && a.length == 5) || (action.equals("add") && a.length == 9)
                || (action.equals("url") && a.length == 3);
        return urlArg ? Commands.filter(List.of("https://", "webgui://"), a[a.length - 1]) : List.of();
    }

    /**
     * Where {@code ~} counts from: the sender, the command block, or for the console the main
     * world's spawn, as a vanilla command run from the console would.
     */
    private static Location origin(CommandSender sender) {
        if (sender instanceof Entity entity) {
            return entity.getLocation();
        }
        if (sender instanceof BlockCommandSender block) {
            return block.getBlock().getLocation().add(0.5, 0, 0.5);
        }
        List<org.bukkit.World> worlds = org.bukkit.Bukkit.getWorlds();
        return worlds.isEmpty() ? null : worlds.get(0).getSpawnLocation();
    }

    private static double coordinate(String arg, double base) {
        if (arg.startsWith("~")) {
            return base + (arg.length() > 1 ? Double.parseDouble(arg.substring(1)) : 0);
        }
        return Double.parseDouble(arg);
    }

    private static void need(String[] a, int count, String usage) {
        if (a.length < count) {
            throw new IllegalArgumentException("Usage: /webgui screen " + usage);
        }
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static void ok(CommandSender sender, String text) {
        sender.sendMessage(Component.text("WebGUI: " + text, NamedTextColor.GREEN));
    }

    private static void fail(CommandSender sender, String text) {
        sender.sendMessage(Component.text("WebGUI: " + text, NamedTextColor.RED));
    }
}
