package land.webgui.paper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import land.webgui.protocol.BlockTypeRules;
import land.webgui.protocol.ItemRules;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * {@code /webgui bind blocktype}, {@code /webgui bind item} and their {@code unbind}s, as on the mod:
 *
 * <pre>
 * /webgui bind blocktype &lt;block|#tag&gt; &lt;url&gt; [cancel_interaction]
 * /webgui unbind blocktype &lt;block|#tag&gt;
 * /webgui bind item hand &lt;url&gt; [cancel_interaction]
 * /webgui bind item list
 * /webgui unbind item hand|&lt;number&gt;
 * /webgui bind npc &lt;id|selected&gt; &lt;url&gt; [cancel_interaction]
 * /webgui unbind npc &lt;id|selected&gt;
 * /webgui bind region &lt;region&gt; &lt;url&gt; [enter|leave] [gui|hud]
 * /webgui unbind region &lt;region&gt;
 * </pre>
 */
final class RuleCommands {

    private final WebGUIPaper plugin;

    RuleCommands(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    /** {@code args} from the kind on: {@code blocktype ...} or {@code item ...}. False for a usage error. */
    boolean bind(CommandSender sender, String[] args) {
        String kind = args[0].toLowerCase();
        if (kind.equals("blocktype") && args.length >= 3) {
            bindBlockType(sender, args[1], Arrays.copyOfRange(args, 2, args.length));
            return true;
        }
        if (kind.equals("item") && args.length >= 2 && args[1].equalsIgnoreCase("list")) {
            listItems(sender);
            return true;
        }
        if (kind.equals("item") && args.length >= 3 && args[1].equalsIgnoreCase("hand")) {
            bindItem(sender, Arrays.copyOfRange(args, 2, args.length));
            return true;
        }
        if (kind.equals("npc") && args.length >= 3) {
            bindNpc(sender, args[1], Arrays.copyOfRange(args, 2, args.length));
            return true;
        }
        if (kind.equals("region") && args.length >= 3) {
            bindRegion(sender, args[1], Arrays.copyOfRange(args, 2, args.length));
            return true;
        }
        return false;
    }

    boolean unbind(CommandSender sender, String[] args) {
        String kind = args[0].toLowerCase();
        if (kind.equals("blocktype") && args.length >= 2) {
            unbindBlockType(sender, args[1]);
            return true;
        }
        if (kind.equals("item") && args.length >= 2) {
            unbindItem(sender, args[1]);
            return true;
        }
        if (kind.equals("region") && args.length >= 2) {
            int removed = plugin.regions().unbind(args[1]);
            sender.sendMessage(Component.text(removed > 0
                    ? "WebGUI: unbound region " + args[1] : "WebGUI: no page is bound to region " + args[1], NamedTextColor.GREEN));
            return true;
        }
        if (kind.equals("npc") && args.length >= 2) {
            Integer id = plugin.npcs().npcId(sender, args[1]);
            if (id != null) {
                sender.sendMessage(Component.text(plugin.npcs().unbind(id)
                        ? "WebGUI: unbound NPC " + id : "WebGUI: no page is bound to NPC " + id, NamedTextColor.GREEN));
            }
            return true;
        }
        return false;
    }

    // --- regions --------------------------------------------------------------------------

    private void bindRegion(CommandSender sender, String region, String[] rest) {
        String[] parsed = urlAndWords(rest);
        boolean enter = true;
        boolean hud = false;
        boolean ok = parsed != null;
        if (ok) {
            for (int i = 1; i < parsed.length; i++) {
                switch (parsed[i].toLowerCase()) {
                    case "enter" -> enter = true;
                    case "leave" -> enter = false;
                    case "gui" -> hud = false;
                    case "hud" -> hud = true;
                    default -> ok = false;
                }
            }
        }
        if (!ok) {
            sender.sendMessage(Component.text("Usage: /webgui bind region <region> <url> [enter|leave] [gui|hud]", NamedTextColor.RED));
            return;
        }
        plugin.regions().bind(region, null, parsed[0], enter, hud);
        String note = plugin.regions().worldGuard() ? "" : " (WorldGuard is not installed: it does nothing until it is)";
        sender.sendMessage(Component.text("WebGUI: " + (enter ? "entering" : "leaving") + " region " + region + " opens "
                + parsed[0] + (hud ? " as the HUD" : "") + note, NamedTextColor.GREEN));
    }

    /** The URL, quoted when it has spaces, then the words after it; null when there is no URL. */
    static String[] urlAndWords(String[] args) {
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
        if (url.isEmpty()) {
            return null;
        }
        List<String> out = new ArrayList<>();
        out.add(url);
        if (!tail.isEmpty()) {
            out.addAll(Arrays.asList(tail.split("\\s+")));
        }
        return out.toArray(new String[0]);
    }

    // --- NPCs -----------------------------------------------------------------------------

    private void bindNpc(CommandSender sender, String which, String[] rest) {
        Integer id = plugin.npcs().npcId(sender, which);
        if (id == null) {
            return;
        }
        Bindings.Binding binding = Commands.binding(rest);
        if (binding == null) {
            sender.sendMessage(Component.text("Usage: /webgui bind npc <id|selected> <url> [true|false]", NamedTextColor.RED));
            return;
        }
        plugin.npcs().bind(id, binding);
        String note = plugin.npcs().citizens() ? "" : " (Citizens is not installed: it does nothing until it is)";
        sender.sendMessage(Component.text("WebGUI: bound NPC " + id + " -> " + binding.urlTemplate() + note, NamedTextColor.GREEN));
    }

    // --- block types ----------------------------------------------------------------------

    private void bindBlockType(CommandSender sender, String raw, String[] rest) {
        String block = blockKey(sender, raw);
        if (block == null) {
            return;
        }
        Bindings.Binding binding = Commands.binding(rest);
        if (binding == null) {
            sender.sendMessage(Component.text("Usage: /webgui bind blocktype <block|#tag> <url> [true|false]", NamedTextColor.RED));
            return;
        }
        RuleBindings rules = plugin.rules();
        rules.blockTypes().put(new BlockTypeRules.Rule(block, null, binding.urlTemplate(), binding.cancelInteraction()));
        rules.saveBlockTypes();
        sender.sendMessage(Component.text("WebGUI: bound every " + block + " -> " + binding.urlTemplate(), NamedTextColor.GREEN));
    }

    private void unbindBlockType(CommandSender sender, String raw) {
        String block = BlockTypeRules.normalize(raw);
        RuleBindings rules = plugin.rules();
        int removed = 0;
        if (block != null) {
            for (BlockTypeRules.Rule r : rules.blockTypes().list()) {
                if (r.block.equals(block) && rules.blockTypes().remove(r.block, r.dimension)) {
                    removed++;
                }
            }
        }
        if (removed > 0) {
            rules.saveBlockTypes();
        }
        sender.sendMessage(Component.text(removed > 0 ? "WebGUI: unbound " + block : "WebGUI: no page is bound to " + raw,
                NamedTextColor.GREEN));
    }

    /** The block or tag, normalized, when the server has it; null after telling the sender why not. */
    private static String blockKey(CommandSender sender, String raw) {
        String key = BlockTypeRules.normalize(raw);
        boolean known = false;
        if (key != null) {
            if (key.startsWith("#")) {
                NamespacedKey tag = NamespacedKey.fromString(key.substring(1));
                known = tag != null && Bukkit.getTag(Tag.REGISTRY_BLOCKS, tag, Material.class) != null;
            } else {
                Material m = Material.matchMaterial(key);
                known = m != null && m.isBlock();
            }
        }
        if (!known) {
            sender.sendMessage(Component.text("No block or block tag " + raw + " (try minecraft:lectern or #minecraft:signs)",
                    NamedTextColor.RED));
            return null;
        }
        return key;
    }

    // --- items ----------------------------------------------------------------------------

    private void bindItem(CommandSender sender, String[] rest) {
        ItemStack held = held(sender);
        if (held == null) {
            return;
        }
        Bindings.Binding binding = Commands.binding(rest);
        if (binding == null) {
            sender.sendMessage(Component.text("Usage: /webgui bind item hand <url> [true|false]", NamedTextColor.RED));
            return;
        }
        // Unlike a block, an item's own use is stopped unless the command says otherwise.
        String last = rest[rest.length - 1];
        boolean cancel = last.equalsIgnoreCase("false") ? false : true;
        ItemRules.Rule rule = ItemRules.suggest(view(held), binding.urlTemplate(), cancel);
        RuleBindings rules = plugin.rules();
        rules.items().put(rule);
        rules.saveItems();
        String warning = rule.tag == null && rule.name == null ? " (every such item: it has no name or plugin id)" : "";
        sender.sendMessage(Component.text("WebGUI: bound items by " + rule.describe() + " -> " + rule.urlTemplate + warning,
                NamedTextColor.GREEN));
    }

    private void listItems(CommandSender sender) {
        List<ItemRules.Rule> rules = plugin.rules().items().list();
        if (rules.isEmpty()) {
            sender.sendMessage(Component.text("WebGUI: no item bindings", NamedTextColor.GREEN));
            return;
        }
        sender.sendMessage(Component.text("WebGUI: item bindings, first match wins:", NamedTextColor.GREEN));
        for (int i = 0; i < rules.size(); i++) {
            ItemRules.Rule r = rules.get(i);
            sender.sendMessage(Component.text((i + 1) + ". " + r.describe() + " -> " + r.urlTemplate));
        }
    }

    private void unbindItem(CommandSender sender, String which) {
        RuleBindings rules = plugin.rules();
        ItemRules.Rule removed;
        if (which.equalsIgnoreCase("hand")) {
            ItemStack held = held(sender);
            if (held == null) {
                return;
            }
            removed = rules.items().removeMatching(view(held));
        } else {
            try {
                removed = rules.items().remove(Integer.parseInt(which));
            } catch (NumberFormatException e) {
                sender.sendMessage(Component.text("Usage: /webgui unbind item hand|<number>", NamedTextColor.RED));
                return;
            }
        }
        if (removed == null) {
            sender.sendMessage(Component.text("WebGUI: no item binding matches", NamedTextColor.RED));
            return;
        }
        rules.saveItems();
        sender.sendMessage(Component.text("WebGUI: unbound items by " + removed.describe(), NamedTextColor.GREEN));
    }

    private ItemRules.Item view(ItemStack item) {
        Map<String, Object> nbt = plugin.bindings().items().read(item);
        return RuleBindings.view(item, nbt);
    }

    private static ItemStack held(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only a player can use the item in their hand", NamedTextColor.RED));
            return null;
        }
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType().isAir()) {
            sender.sendMessage(Component.text("Hold the item in your main hand", NamedTextColor.RED));
            return null;
        }
        return item;
    }

    // --- completion -----------------------------------------------------------------------

    /** Completion from the kind on, for {@code blocktype} and {@code item}; null when it is neither. */
    static List<String> complete(boolean bind, String[] args) {
        String kind = args[0].toLowerCase();
        String last = args[args.length - 1];
        if (kind.equals("blocktype")) {
            if (args.length == 2) {
                return Commands.filter(blockKeys(last), last);
            }
            if (bind && args.length == 3) {
                return Commands.filter(List.of("https://", "webgui://"), last);
            }
            if (bind && args.length == 4) {
                return Commands.filter(List.of("true", "false"), last);
            }
            return List.of();
        }
        if (kind.equals("region")) {
            if (args.length == 2) {
                return List.of();
            }
            if (bind && args.length == 3) {
                return Commands.filter(List.of("https://", "webgui://"), last);
            }
            if (bind && args.length >= 4 && args.length <= 5) {
                return Commands.filter(List.of("enter", "leave", "gui", "hud"), last);
            }
            return List.of();
        }
        if (kind.equals("npc")) {
            if (args.length == 2) {
                return Commands.filter(List.of("selected"), last);
            }
            if (bind && args.length == 3) {
                return Commands.filter(List.of("https://", "webgui://"), last);
            }
            if (bind && args.length == 4) {
                return Commands.filter(List.of("true", "false"), last);
            }
            return List.of();
        }
        if (kind.equals("item")) {
            if (args.length == 2) {
                return Commands.filter(bind ? List.of("hand", "list") : List.of("hand", "1"), last);
            }
            if (bind && args.length == 3 && args[1].equalsIgnoreCase("hand")) {
                return Commands.filter(List.of("https://", "webgui://"), last);
            }
            if (bind && args.length == 4 && args[1].equalsIgnoreCase("hand")) {
                return Commands.filter(List.of("true", "false"), last);
            }
            return List.of();
        }
        return null;
    }

    private static List<String> blockKeys(String typed) {
        List<String> out = new ArrayList<>();
        if (typed.startsWith("#")) {
            for (Tag<Material> tag : Bukkit.getTags(Tag.REGISTRY_BLOCKS, Material.class)) {
                out.add("#" + tag.getKey());
            }
            return out;
        }
        boolean namespaced = typed.contains(":");
        for (Material m : Material.values()) {
            if (m.isBlock() && !m.isLegacy()) {
                out.add(namespaced ? m.getKey().toString() : m.getKey().getKey());
            }
        }
        return out;
    }
}
