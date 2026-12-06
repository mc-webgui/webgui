package land.webgui.paper;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import org.bukkit.inventory.ItemStack;

/**
 * Items that open a page: any item whose custom data carries {@code "webgui:url"}, as on the mod.
 *
 * <p>Nothing registers them. {@code /give @p compass[custom_data={"webgui:url":"webgui://quests.html"}]}
 * makes one (on 1.20.1 to 1.20.4, {@code /give @p compass{"webgui:url":"webgui://quests.html"}}),
 * and so does a datapack, a loot table or another plugin, which is the point.
 */
final class BoundItems {

    static final String KEY = "webgui:url";
    /** Where Bukkit's PersistentDataContainer lives in an item's custom data. */
    static final String PDC = "PublicBukkitValues";

    static String[] path(String[] root, String... rest) {
        String[] out = java.util.Arrays.copyOf(root, root.length + rest.length);
        System.arraycopy(rest, 0, out, root.length, rest.length);
        return out;
    }

    private final Logger logger;
    /** URLs refused once already, so a refused item does not fill the log on every click. */
    private final Set<String> refused = ConcurrentHashMap.newKeySet();
    private volatile boolean unreadable;

    BoundItems(Logger logger) {
        this.logger = logger;
    }

    /**
     * The URL the item opens, or null when it opens none.
     *
     * <p>Custom data is not in the Bukkit API on every version this jar runs on: 1.20.1 to 1.20.4
     * keep it as loose tags on the item, 1.20.5 and later as the {@code minecraft:custom_data}
     * component, and Paper's data component API, where there is one, leaves that component out on
     * purpose. What every version from 1.20.1 to 26.x does have is
     * {@link ItemStack#serializeAsBytes()}: the item as the game saves it, in NBT. So the item is
     * serialized and the tag looked up in whichever of the two layouts it has, with no reflection
     * and nothing tied to one server version. Only items that carry any data at all get that far,
     * so a plain block or a stack of food costs nothing.
     */
    String url(ItemStack item) {
        Map<String, Object> nbt = read(item);
        return nbt == null ? null : url(nbt);
    }

    /**
     * The item as the game saves it, in NBT; null for an item without data, or when this server
     * cannot serialize items (said once).
     */
    Map<String, Object> read(ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0 || !item.hasItemMeta()) {
            return null;
        }
        try {
            return Nbt.read(item.serializeAsBytes());
        } catch (IOException | RuntimeException | LinkageError e) {
            if (!unreadable) {
                unreadable = true;
                logger.warning("Cannot read items' custom data on this server, so items with \"" + KEY
                        + "\" open nothing: " + e);
            }
            return null;
        }
    }

    /**
     * The URL in an item serialized as NBT: {@code components."minecraft:custom_data"."webgui:url"}
     * from 1.20.5 on, {@code tag."webgui:url"} before; in either, also under
     * {@code PublicBukkitValues}, where Bukkit's {@code PersistentDataContainer} keeps what plugins
     * set through it.
     */
    static String url(byte[] serialized) throws IOException {
        return url(Nbt.read(serialized));
    }

    static String url(Map<String, Object> item) {
        String url = null;
        for (String[] root : new String[][]{{"components", "minecraft:custom_data"}, {"tag"}}) {
            url = Nbt.string(item, path(root, KEY));
            if (url == null) {
                url = Nbt.string(item, path(root, PDC, KEY));
            }
            if (url != null) {
                break;
            }
        }
        if (url == null) {
            return null;
        }
        url = url.trim();
        return url.isEmpty() ? null : url;
    }

    /**
     * Whether an item may open this page: the server's own pages always, anything else only from
     * an origin the server lists in {@code itemUrlOrigins}. Says once per URL when it may not.
     *
     * <p>Every page this plugin opens carries the player's signed token, and an item is something
     * a player can make in creative and hand to someone else. Without the list, a stranger's
     * compass could send its new owner's token to a site of the stranger's choosing.
     *
     * @param template the URL as the item has it, which the log names
     * @param url      the same with its placeholders filled in: the address that would really open
     */
    boolean allowed(String template, String url, List<String> origins) {
        if (allowed(template, origins) && allowed(url, origins)) {
            return true;
        }
        if (refused.add(template.toLowerCase(Locale.ROOT))) {
            logger.warning("An item asked to open " + template + ", whose origin is not in itemUrlOrigins; ignored");
        }
        return false;
    }

    static boolean allowed(String url, List<String> origins) {
        if (url == null) {
            return false;
        }
        String u = url.trim();
        if (u.regionMatches(true, 0, "webgui://", 0, "webgui://".length())) {
            return true;
        }
        String origin = origin(u);
        if (origin == null) {
            return false;
        }
        for (String listed : origins) {
            if (origin.equals(origin(listed))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A URL reduced to {@code scheme://host[:port]}, lowercased, default ports dropped; null when it
     * has no host. The same reduction the client applies to {@code trustedCommandOrigins}.
     *
     * <p>Only the part up to the path is parsed, so a path or query that is not a strict URI, such
     * as one with a placeholder PlaceholderAPI is not there to fill, does not get an allowed site
     * refused. Anything unusual in the part that names the site (a backslash, a tab, a missing
     * {@code //}, which a browser would read its own way) is refused rather than guessed at.
     */
    static String origin(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String u = url.trim();
        int sep = u.indexOf("://");
        if (sep <= 0) {
            return null;
        }
        int end = u.length();
        for (char c : new char[]{'/', '?', '#'}) {
            int at = u.indexOf(c, sep + 3);
            if (at >= 0 && at < end) {
                end = at;
            }
        }
        try {
            URI parsed = URI.create(u.substring(0, end));
            String scheme = parsed.getScheme();
            String host = parsed.getHost();
            if (scheme == null || host == null) {
                return null;
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            String origin = scheme + "://" + host.toLowerCase(Locale.ROOT);
            int port = parsed.getPort();
            boolean defaultPort = ("https".equals(scheme) && port == 443) || ("http".equals(scheme) && port == 80);
            return port == -1 || defaultPort ? origin : origin + ":" + port;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Forgets which URLs were refused, so a reload that still refuses one says so again. */
    void forgetRefused() {
        refused.clear();
    }
}
