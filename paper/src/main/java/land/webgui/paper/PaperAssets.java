package land.webgui.paper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import land.webgui.protocol.AssetStore;
import land.webgui.protocol.Payloads;
import land.webgui.protocol.Protocol;
import land.webgui.protocol.RateLimiter;
import org.bukkit.entity.Player;

/**
 * Pages the server hosts: {@code plugins/WebGUI/web/}, shipped to players down the connection
 * they are already on, so a server needs no web host. The same store and the same packets as the
 * mod, so a page written for one works on the other at the same {@code webgui://} address.
 *
 * <p>Rebuilt on start and on {@code /webgui reload}. Reads are lock-free: the store is swapped
 * for a fully built one, and a request in flight finishes against the store it started with.
 */
final class PaperAssets {

    private final WebGUIPaper plugin;
    private volatile AssetStore store = AssetStore.empty();

    PaperAssets(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    boolean enabled() {
        return plugin.config().serveBundledPages() && !store.isEmpty();
    }

    /** Rescans the directory, creating it with a starter page and HUD the first time. */
    void reload() {
        PaperConfig config = plugin.config();
        if (!config.serveBundledPages()) {
            store = AssetStore.empty();
            plugin.getLogger().info("Hosted pages are off (serveBundledPages is false)");
            return;
        }
        Path root = plugin.getDataFolder().toPath().resolve(config.bundledPagesDir());
        try {
            if (!Files.exists(root)) {
                Files.createDirectories(root);
                writeStarter(root.resolve("index.html"), StarterPages.INDEX);
                writeStarter(root.resolve("hud.html"), StarterPages.HUD);
            }
            // A server that has AuthMe gets a login page to start from, unless it named its own.
            if (AuthRequests.present() && "webgui://login.html".equals(config.loginPageUrl())) {
                writeStarter(root.resolve("login.html"), StarterPages.LOGIN);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not create " + root + ": " + e.getMessage());
        }
        AssetStore scanned = AssetStore.scan(root);
        store = scanned;
        for (String problem : scanned.problems()) {
            plugin.getLogger().warning("Skipped a page file: " + problem);
        }
        if (scanned.isEmpty()) {
            plugin.getLogger().info("No hosted pages in " + root);
        } else {
            plugin.getLogger().info("Serving " + scanned.fileCount() + " page file(s), " + scanned.totalBytes() / 1024
                    + " KiB, revision " + scanned.revision() + " from " + root);
        }
    }

    private void writeStarter(Path file, String html) throws IOException {
        if (!Files.exists(file)) {
            Files.writeString(file, html);
            plugin.getLogger().info("Created a starter page at " + file);
        }
    }

    /** Tells the client which pages exist, before any webgui:// URL is opened. Skipped when there are none. */
    void sendManifest(Player player) {
        AssetStore current = store;
        if (!plugin.config().serveBundledPages() || current.isEmpty()) {
            return;
        }
        plugin.pages().send(player, Protocol.Channel.ASSET_MANIFEST,
                new Payloads.AssetManifest(current.revision(), current.toManifest()).encode());
    }

    /**
     * Answers one request, in slices. Always answers, even with nothing: the client has a browser
     * request waiting on it, and a page that hangs is far worse to diagnose than a missing file.
     */
    void serve(Player player, String requested) {
        String path = AssetStore.normalizeRequest(requested);
        List<byte[]> chunks = chunksFor(player, path);
        if (chunks.isEmpty()) {
            plugin.pages().send(player, Protocol.Channel.ASSET_CHUNK, new Payloads.AssetChunk(path, 0, 0, new byte[0]).encode());
            return;
        }
        for (int i = 0; i < chunks.size(); i++) {
            plugin.pages().send(player, Protocol.Channel.ASSET_CHUNK,
                    new Payloads.AssetChunk(path, i, chunks.size(), chunks.get(i)).encode());
        }
    }

    private List<byte[]> chunksFor(Player player, String path) {
        AssetStore current = store;
        AssetStore.Asset asset = current.find(path);
        if (asset == null || !plugin.config().serveBundledPages()) {
            return List.of();
        }
        if (!plugin.limiter().allow(player.getUniqueId(), player.getName(), RateLimiter.Bucket.ASSET_BYTES,
                asset.size(), plugin.config().assetBytesPerSecond())) {
            return List.of();
        }
        byte[] bytes;
        try {
            bytes = current.read(path);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not read hosted page " + path + ": " + e.getMessage());
            return List.of();
        }
        if (bytes == null) {
            return List.of();
        }
        if (bytes.length == 0) {
            return List.of(new byte[0]);
        }
        List<byte[]> chunks = new ArrayList<>();
        for (int offset = 0; offset < bytes.length; offset += Protocol.ASSET_CHUNK_BYTES) {
            chunks.add(Arrays.copyOfRange(bytes, offset, Math.min(offset + Protocol.ASSET_CHUNK_BYTES, bytes.length)));
        }
        return chunks;
    }
}
