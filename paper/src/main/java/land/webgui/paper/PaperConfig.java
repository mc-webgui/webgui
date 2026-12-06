package land.webgui.paper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * {@code plugins/WebGUI/server.json}: the same fields, names and meanings as the mod's
 * {@code config/webgui/server.json}, so a file moves between the two and a backend that checks
 * tokens needs no change.
 *
 * <p>A field the plugin has no use for is read and written back untouched, so a file copied from
 * a mod server loads without complaint and keeps its settings.
 */
final class PaperConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** The file as Gson reads and writes it. Boxed booleans tell "absent" from "false". */
    static final class Data {
        Boolean enableTokens;
        int tokenTtlSeconds = 900;
        String queryParamName = "webgui_token";
        String tokenSecretBase64 = "";

        Boolean autoHudOnJoin;
        // The pages the plugin creates for itself on first start, so a fresh server shows
        // something rather than nothing.
        String autoHudUrl = "webgui://hud.html";
        String mainMenuUrl = "webgui://index.html";
        // Shown instead of the vanilla death screen. Empty keeps the vanilla screen.
        String deathScreenUrl = "";

        Boolean requireClientMod;
        int pageEventsPerSecond = 20;
        Boolean updateNotifyInChat;
        List<String> trustedCommandOrigins = new ArrayList<>();

        // Pages in plugins/WebGUI/<bundledPagesDir>, served to players as webgui:// URLs.
        Boolean serveBundledPages;
        String bundledPagesDir = "web";
        int assetBytesPerSecond = 4 * 1024 * 1024;
        // PlaceholderAPI placeholders a page may ask the value of. Empty = none.
        List<String> pagePlaceholders = new ArrayList<>();
        // Origins (scheme://host[:port]) an item's "webgui:url" may open, besides the server's own
        // webgui:// pages. Anyone in creative can make such an item and hand it to someone else,
        // and every page gets that player's signed token: an item may not send it just anywhere.
        // Empty = webgui:// pages only.
        List<String> itemUrlOrigins = new ArrayList<>();

        // Integrations: each setting matters only when its plugin is installed.
        // AuthMe: the page a player who has not logged in yet is shown instead of the chat
        // prompt. Empty = AuthMe's own chat prompt only.
        String loginPageUrl = "webgui://login.html";
        // Velocity or BungeeCord: the servers a page may send the player to. ["*"] = any server
        // the proxy has. Empty = none.
        List<String> proxyServers = new ArrayList<>();
        // Vault: what a page may sell, by id. The server takes the money and runs the commands;
        // the page only names the product.
        Map<String, Product> products = new LinkedHashMap<>();
        // LuckPerms: meta keys a page may read, besides the prefix, suffix and groups. Empty = none.
        List<String> pageMetaKeys = new ArrayList<>();

        // A full-screen page opened once a player has joined (rules, news, a welcome). Off while
        // its url is empty. With AuthMe, it waits for the login.
        JoinPage joinPage = new JoinPage();
    }

    /** The page opened on join. */
    static final class JoinPage {
        String url = "";
        // Only on the player's first visit to the server.
        Boolean firstJoinOnly;
        // After joining, so the page comes after the auto HUD rather than with it.
        int delayTicks = 40;
    }

    /** Something a page can buy. */
    static final class Product {
        double price;
        String name = "";
        String description = "";
        // Needed to buy it; empty = anyone.
        String permission = "";
        // Run from the console once paid, with {player_name} and {player_uuid} filled in.
        List<String> commands = new ArrayList<>();
    }

    private final Path path;
    private final Logger logger;
    private volatile Data data = new Data();

    PaperConfig(Path path, Logger logger) {
        this.path = path;
        this.logger = logger;
    }

    /** Reads the file, creating it, and a token secret, when missing. Keeps the old settings on a broken file. */
    void load() {
        try {
            Files.createDirectories(path.getParent());
            Data read = new Data();
            if (Files.isRegularFile(path)) {
                Data parsed = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), Data.class);
                if (parsed != null) {
                    read = parsed;
                }
            }
            boolean write = !Files.isRegularFile(path);
            if (read.tokenSecretBase64 == null || read.tokenSecretBase64.isBlank()) {
                byte[] secret = new byte[32];
                new SecureRandom().nextBytes(secret);
                read.tokenSecretBase64 = Base64.getEncoder().encodeToString(secret);
                logger.info("Generated a token secret in " + path
                        + ". Give your web backend the same secret to verify tokens.");
                write = true;
            }
            clean(read);
            data = read;
            if (write) {
                Files.writeString(path, GSON.toJson(read), StandardCharsets.UTF_8);
            }
        } catch (IOException | JsonParseException e) {
            logger.severe("Could not read " + path + ", keeping the previous settings: " + e.getMessage());
        }
    }

    private static void clean(Data d) {
        if (d.tokenTtlSeconds < 60) {
            d.tokenTtlSeconds = 900;
        }
        if (d.queryParamName == null || d.queryParamName.isBlank()) {
            d.queryParamName = "webgui_token";
        }
        d.autoHudUrl = d.autoHudUrl == null ? "" : d.autoHudUrl.trim();
        d.mainMenuUrl = d.mainMenuUrl == null ? "" : d.mainMenuUrl.trim();
        d.deathScreenUrl = d.deathScreenUrl == null ? "" : d.deathScreenUrl.trim();
        if (d.bundledPagesDir == null || d.bundledPagesDir.isBlank()) {
            d.bundledPagesDir = "web";
        }
        List<String> ids = new ArrayList<>();
        if (d.pagePlaceholders != null) {
            for (String id : d.pagePlaceholders) {
                if (id != null && !id.isBlank()) {
                    ids.add(Placeholders.strip(id));
                }
            }
        }
        d.pagePlaceholders = ids;
        d.trustedCommandOrigins = trimmed(d.trustedCommandOrigins);
        d.itemUrlOrigins = trimmed(d.itemUrlOrigins);
        d.loginPageUrl = d.loginPageUrl == null ? "" : d.loginPageUrl.trim();
        d.proxyServers = trimmed(d.proxyServers);
        d.pageMetaKeys = trimmed(d.pageMetaKeys);
        if (d.joinPage == null) {
            d.joinPage = new JoinPage();
        }
        d.joinPage.url = d.joinPage.url == null ? "" : d.joinPage.url.trim();
        d.joinPage.delayTicks = Math.max(0, Math.min(20 * 60, d.joinPage.delayTicks));
        Map<String, Product> products = new LinkedHashMap<>();
        if (d.products != null) {
            d.products.forEach((id, product) -> {
                if (id == null || id.isBlank() || product == null) {
                    return;
                }
                if (!(product.price >= 0) || Double.isInfinite(product.price)) {
                    throw new JsonParseException("product " + id + " has a price below zero");
                }
                product.name = product.name == null ? "" : product.name;
                product.description = product.description == null ? "" : product.description;
                product.permission = product.permission == null ? "" : product.permission.trim();
                product.commands = trimmed(product.commands);
                products.put(id.trim(), product);
            });
        }
        d.products = products;
    }

    /** The list without blank entries and with the rest trimmed; empty for a missing list. */
    private static List<String> trimmed(List<String> list) {
        List<String> out = new ArrayList<>();
        if (list != null) {
            for (String o : list) {
                if (o != null && !o.isBlank()) {
                    out.add(o.trim());
                }
            }
        }
        return out;
    }

    boolean enableTokens() {
        return data.enableTokens == null || data.enableTokens;
    }

    int tokenTtlSeconds() {
        return Math.max(60, data.tokenTtlSeconds);
    }

    String queryParamName() {
        return data.queryParamName;
    }

    byte[] tokenSecret() {
        try {
            return Base64.getDecoder().decode(data.tokenSecretBase64.trim());
        } catch (IllegalArgumentException e) {
            logger.severe("tokenSecretBase64 in " + path + " is not valid base64; pages get no token.");
            return new byte[0];
        }
    }

    boolean autoHudOnJoin() {
        return data.autoHudOnJoin == null || data.autoHudOnJoin;
    }

    String autoHudUrl() {
        return data.autoHudUrl;
    }

    String mainMenuUrl() {
        return data.mainMenuUrl;
    }

    /**
     * The page shown instead of the vanilla death screen; empty keeps the vanilla one. Opt-in on
     * purpose: replacing the death screen takes away the player's only way to respawn, so it
     * happens only when a server explicitly asks for it.
     */
    String deathScreenUrl() {
        return data.deathScreenUrl;
    }

    boolean serveBundledPages() {
        return data.serveBundledPages == null || data.serveBundledPages;
    }

    String bundledPagesDir() {
        return data.bundledPagesDir;
    }

    int assetBytesPerSecond() {
        return data.assetBytesPerSecond;
    }

    List<String> pagePlaceholders() {
        return List.copyOf(data.pagePlaceholders);
    }

    boolean requireClientMod() {
        return data.requireClientMod != null && data.requireClientMod;
    }

    int pageEventsPerSecond() {
        return data.pageEventsPerSecond;
    }

    boolean updateNotifyInChat() {
        return data.updateNotifyInChat == null || data.updateNotifyInChat;
    }

    List<String> trustedCommandOrigins() {
        return List.copyOf(data.trustedCommandOrigins);
    }

    /** Where, besides {@code webgui://}, an item's {@code webgui:url} may lead. */
    List<String> itemUrlOrigins() {
        return List.copyOf(data.itemUrlOrigins);
    }

    /** The page shown to a player AuthMe has not logged in yet; empty for none. */
    String loginPageUrl() {
        return data.loginPageUrl;
    }

    /** Servers behind the proxy a page may send a player to; {@code *} for any. */
    List<String> proxyServers() {
        return List.copyOf(data.proxyServers);
    }

    /** What pages may sell, by id, in the file's order. */
    Map<String, Product> products() {
        return java.util.Collections.unmodifiableMap(data.products);
    }

    /** LuckPerms meta keys a page may read. */
    List<String> pageMetaKeys() {
        return List.copyOf(data.pageMetaKeys);
    }

    /** The page opened on join; empty for none. */
    String joinPageUrl() {
        return data.joinPage.url;
    }

    boolean joinPageFirstJoinOnly() {
        return data.joinPage.firstJoinOnly != null && data.joinPage.firstJoinOnly;
    }

    int joinPageDelayTicks() {
        return data.joinPage.delayTicks;
    }

    /** Whether a player without the mod would miss something here, which decides whether to tell them. */
    boolean usesPages() {
        return !mainMenuUrl().isEmpty() || !deathScreenUrl().isEmpty() || !joinPageUrl().isEmpty() || (autoHudOnJoin() && !autoHudUrl().isEmpty());
    }
}
