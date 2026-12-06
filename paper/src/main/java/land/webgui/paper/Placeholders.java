package land.webgui.paper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Placeholders from PlaceholderAPI, when it is installed: the Paper counterpart of the mod's
 * Text Placeholder API support.
 *
 * <p>Two places use them, as on the mod. A page URL: each {@code %expansion_params%} in it is
 * replaced with its value for the player the page opens for, URL-encoded. And a page can ask for
 * values with {@code webgui.resolvePlaceholders([...])}, answered only for the ids the server lists
 * in {@code pagePlaceholders}.
 *
 * <p>Only placeholders of an installed expansion are touched, so percent-encoding already in a
 * URL ({@code %20}, {@code %2F_x%}) is never mistaken for one.
 */
final class Placeholders {

    /** The page event a page asks on, and the one it is answered with; the same as on the mod. */
    static final String CHANNEL = "webgui:placeholders";

    /** {@code %expansion_params%}, PlaceholderAPI's form; no spaces or percent signs inside. */
    private static final Pattern PLACEHOLDER = Pattern.compile("%([A-Za-z0-9]+)_([^%\\s]+)%");
    private static final int MAX_KEYS = 64;

    private final WebGUIPaper plugin;

    Placeholders(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    /** Whether PlaceholderAPI is installed and enabled. */
    boolean available() {
        return Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
    }

    /** The URL with each placeholder in it replaced by its URL-encoded value for this player. */
    String expandUrl(Player player, String url) {
        if (url == null || url.indexOf('%') < 0 || player == null || !available()) {
            return url;
        }
        Matcher m = PLACEHOLDER.matcher(url);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = Papi.isRegistered(m.group(1).toLowerCase(Locale.ROOT)) ? resolve(player, m.group(1) + "_" + m.group(2)) : null;
            String replacement = value == null ? m.group() : URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** Text with PlaceholderAPI's placeholders filled in for the player, as is when it is not installed. */
    String expandText(Player player, String text) {
        if (text == null || text.indexOf('%') < 0 || player == null || !available()) {
            return text;
        }
        try {
            return Papi.set(player, text);
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().fine("Placeholders in " + text + " failed: " + e);
            return text;
        }
    }

    /** One placeholder's value, or null when PlaceholderAPI does not know it. */
    String resolve(Player player, String id) {
        if (!available()) {
            return null;
        }
        try {
            String text = "%" + id + "%";
            String value = Papi.set(player, text);
            return value == null || value.equals(text) ? null : value;
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().fine("Placeholder " + id + " failed: " + e);
            return null;
        }
    }

    /** Answers a page's {@code resolvePlaceholders}, on the same channel. */
    void answer(Player player, String payload) {
        JsonObject reply = new JsonObject();
        try {
            JsonObject request = JsonParser.parseString(payload).getAsJsonObject();
            if (request.has("id")) {
                reply.add("id", request.get("id"));
            }
            if (!available()) {
                reply.addProperty("error", "PlaceholderAPI is not installed on this server");
            } else {
                List<String> allowed = plugin.config().pagePlaceholders();
                JsonObject values = new JsonObject();
                JsonArray keys = request.has("keys") && request.get("keys").isJsonArray()
                        ? request.getAsJsonArray("keys") : new JsonArray();
                int n = 0;
                for (JsonElement key : keys) {
                    if (++n > MAX_KEYS || !key.isJsonPrimitive()) {
                        break;
                    }
                    String id = strip(key.getAsString());
                    // Not listed means not answered, and the page is told which: null.
                    values.addProperty(key.getAsString(), allowed.contains(id) ? resolve(player, id) : null);
                }
                reply.add("values", values);
            }
        } catch (RuntimeException e) {
            reply.addProperty("error", "malformed request");
        }
        plugin.pages().emit(player, CHANNEL, reply.toString());
    }

    /** {@code %player_name%} and {@code player_name} mean the same id. */
    static String strip(String key) {
        String k = key.trim();
        if (k.length() > 1 && k.startsWith("%") && k.endsWith("%")) {
            k = k.substring(1, k.length() - 1);
        }
        return k;
    }

    /** The only place PlaceholderAPI's classes are named, so nothing loads them unless it is installed. */
    private static final class Papi {
        static boolean isRegistered(String identifier) {
            return me.clip.placeholderapi.PlaceholderAPI.isRegistered(identifier);
        }

        static String set(Player player, String text) {
            return me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, text);
        }
    }
}
