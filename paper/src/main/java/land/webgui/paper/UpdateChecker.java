package land.webgui.paper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Asks Modrinth, once at start, whether a newer WebGUI plugin exists for this server's Minecraft
 * version, as the mod does for itself. Told in the console always, and to operators on join
 * unless {@code updateNotifyInChat} is false.
 */
final class UpdateChecker {

    private static final String MODRINTH_PROJECT = "tDw1xQja";
    private static final String LOADER = "paper";

    /** A version newer than the one running. */
    record Update(String version, String url, String channel) {
    }

    private final WebGUIPaper plugin;
    /** What was found, or null while nothing newer is known. Read from the join handler. */
    private volatile Update available;

    UpdateChecker(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    void checkAsync() {
        String current = plugin.version();
        String game = Bukkit.getMinecraftVersion();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Update found = fromModrinth(current, game);
            if (found == null) {
                return;
            }
            available = found;
            plugin.getLogger().info("WebGUI update available: " + current + " -> " + found.version()
                    + suffix(found) + "  " + found.url());
        });
    }

    void notifyOnJoin(Player player) {
        Update found = available;
        if (found == null || !player.isOp() || !plugin.config().updateNotifyInChat()) {
            return;
        }
        player.sendMessage(Component.text("[WebGUI] Update available: " + plugin.version() + " -> "
                + found.version() + suffix(found), NamedTextColor.YELLOW));
        player.sendMessage(Component.text("[WebGUI] " + found.url(), NamedTextColor.GRAY));
    }

    // Filtered by loader and game version, so anything that comes back can be installed here.
    private Update fromModrinth(String current, String game) {
        String url = "https://api.modrinth.com/v2/project/" + MODRINTH_PROJECT + "/version"
                + "?loaders=" + encode("[\"" + LOADER + "\"]")
                + "&game_versions=" + encode("[\"" + game + "\"]");
        try {
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", "WebGUI-Paper/" + current)
                    .header("Accept", "application/json")
                    .GET().build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return null;
            }
            JsonArray versions = JsonParser.parseString(response.body()).getAsJsonArray();
            Update best = null;
            for (JsonElement element : versions) {
                JsonObject o = element.getAsJsonObject();
                String number = Versions.strip(text(o, "version_number"));
                if (Versions.compare(number, current) <= 0
                        || (best != null && Versions.compare(number, best.version()) <= 0)) {
                    continue;
                }
                String id = text(o, "id");
                best = new Update(number, "https://modrinth.com/mod/webgui/version/" + id, text(o, "version_type"));
            }
            return best;
        } catch (Exception unreachable) {
            // Offline, blocked, or Modrinth changed its answer: nothing to tell anyone.
            return null;
        }
    }

    private static String suffix(Update found) {
        return found.channel().isEmpty() || "release".equals(found.channel()) ? "" : " (" + found.channel() + ")";
    }

    private static String text(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString().trim() : "";
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
