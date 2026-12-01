package land.webgui.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Method;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import land.webgui.WebGUIMod;
import land.webgui.api.WebviewApi;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Placeholders from Text Placeholder API ({@code eu.pb4:placeholder-api}), when it is installed.
 *
 * <p>Two places use them. A page URL — every {@code %namespace:name%} in it is replaced with
 * that placeholder's value for the player the page opens for, URL-encoded. And a page can ask
 * for values with {@code webgui.resolvePlaceholders([...])}, answered only for the ids the
 * server lists in {@code pagePlaceholders}, so a page reads what the operator chose to share and
 * nothing else.
 *
 * <p>Reached by reflection rather than compiled against: it is an optional mod, on Fabric only,
 * published separately for each Minecraft version. Without it a URL is left exactly as given and
 * a page's request is answered with an error. Its own names are not remapped, so looking them up
 * by name holds in production as in development.
 */
public final class WebviewPlaceholderApi {

    /** The page event a page asks on, and the one it is answered with. */
    public static final String CHANNEL = "webgui:placeholders";

    /** {@code %namespace:name%}, with arguments after the name; no spaces, so {@code %20} never matches. */
    private static final Pattern PLACEHOLDER = Pattern.compile("%([a-z0-9_.-]+:[^%\\s]+)%");
    private static final int MAX_KEYS = 64;

    private static volatile boolean looked;
    private static Method contextOf;
    private static Method parseText;

    private WebviewPlaceholderApi() {}

    /** Answers pages' requests. Call once, at startup, on both loaders. */
    public static void register() {
        WebviewApi.onPageEvent(CHANNEL, WebviewPlaceholderApi::answer);
    }

    /** Whether Text Placeholder API is installed. */
    public static boolean available() {
        lookUp();
        return parseText != null;
    }

    /** The URL with each placeholder in it replaced by its URL-encoded value for this player. */
    public static String expandUrl(ServerPlayer player, String url) {
        if (url == null || url.indexOf('%') < 0 || player == null || !available()) {
            return url;
        }
        Matcher m = PLACEHOLDER.matcher(url);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = resolve(player, m.group(1));
            String replacement = value == null ? m.group() : URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** One placeholder's value for this player, or null if it could not be resolved. */
    static String resolve(ServerPlayer player, String id) {
        if (!available()) {
            return null;
        }
        try {
            Object context = contextOf.invoke(null, player);
            Object text = parseText.invoke(null, Component.literal("%" + id + "%"), context);
            return text instanceof Component c ? c.getString() : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            WebGUIMod.LOGGER.debug("webgui: placeholder {} failed: {}", id, e.toString());
            return null;
        }
    }

    private static void answer(ServerPlayer player, String payload) {
        JsonObject reply = new JsonObject();
        try {
            JsonObject request = JsonParser.parseString(payload).getAsJsonObject();
            if (request.has("id")) {
                reply.add("id", request.get("id"));
            }
            if (!available()) {
                reply.addProperty("error", "Text Placeholder API is not installed on this server");
            } else {
                List<String> allowed = WebviewServerConfig.pagePlaceholders();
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
        WebviewApi.emitToPage(player, CHANNEL, reply.toString());
    }

    /** {@code %player:name%} and {@code player:name} mean the same id. */
    static String strip(String key) {
        String k = key.trim();
        if (k.length() > 1 && k.startsWith("%") && k.endsWith("%")) {
            k = k.substring(1, k.length() - 1);
        }
        return k;
    }

    private static synchronized void lookUp() {
        if (looked) {
            return;
        }
        looked = true;
        try {
            Class<?> placeholders = Class.forName("eu.pb4.placeholders.api.Placeholders");
            Class<?> context = Class.forName("eu.pb4.placeholders.api.PlaceholderContext");
            // of(ServerPlayer) when there is one, rather than of(Entity), which also accepts
            // a player but knows less about it.
            for (Method m : context.getMethods()) {
                if (m.getName().equals("of") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isAssignableFrom(ServerPlayer.class)
                        && (contextOf == null || m.getParameterTypes()[0] == ServerPlayer.class)) {
                    contextOf = m;
                }
            }
            for (Method m : placeholders.getMethods()) {
                if (m.getName().equals("parseText") && m.getParameterCount() == 2
                        && m.getParameterTypes()[0].isAssignableFrom(Component.class)
                        && m.getParameterTypes()[1] == context) {
                    parseText = m;
                    break;
                }
            }
            if (contextOf == null || parseText == null) {
                parseText = null;
                WebGUIMod.LOGGER.warn("webgui: Text Placeholder API is installed but not in a shape this version understands;"
                        + " placeholders stay off");
            } else {
                WebGUIMod.LOGGER.info("webgui: Text Placeholder API found; %placeholders% in page URLs will be filled in");
            }
        } catch (ClassNotFoundException e) {
            // Not installed: the ordinary case.
        }
    }
}
