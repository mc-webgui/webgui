package land.webgui.paper;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;

/**
 * {@code webgui:proxy}: a server selector behind Velocity or BungeeCord. A page lists the servers
 * with their player counts and sends the player to one.
 *
 * <p>Through the proxy's BungeeCord messaging channel, which both proxies speak (on Velocity,
 * {@code bungee-plugin-message-channel}, on by default), so nothing has to be installed on the
 * proxy. Messages to the proxy travel through a player's connection, so it is always the asking
 * player's.
 *
 * <p>A connect sent this way skips the proxy's own permission for {@code /server}, so the servers
 * a page may send anyone to are the ones {@code proxyServers} lists; none by default.
 */
final class ProxyRequests implements PageRequests.Handler, PluginMessageListener {

    static final String CHANNEL = "webgui:proxy";
    static final String BUNGEE = "BungeeCord";
    /** How long the proxy has to answer before the page hears it is not behind one. */
    private static final long TIMEOUT_TICKS = 40;

    private final WebGUIPaper plugin;
    /** Each player's server list being put together, while the proxy answers. */
    private final Map<UUID, Listing> listings = new ConcurrentHashMap<>();

    ProxyRequests(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    void enable() {
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, BUNGEE);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, BUNGEE, this);
    }

    /** Whether a page may send players to this server. */
    static boolean allowed(List<String> listed, String server) {
        if (server == null || server.isBlank()) {
            return false;
        }
        for (String s : listed) {
            if (s.equals("*") || s.equalsIgnoreCase(server)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void handle(Player player, JsonObject request, Consumer<JsonObject> reply) {
        List<String> listed = plugin.config().proxyServers();
        String op = PageRequests.string(request, "op");
        if ("connect".equals(op)) {
            String server = PageRequests.string(request, "server");
            if (!allowed(listed, server)) {
                reply.accept(PageRequests.error("server_not_allowed"));
                return;
            }
            send(player, "Connect", server.trim());
            plugin.getLogger().info("Sending " + player.getName() + " to " + server.trim() + " (asked by a page)");
            reply.accept(PageRequests.ok());
            return;
        }
        // "servers": the listed ones, or every server the proxy has when the list says "*".
        if (listed.isEmpty()) {
            JsonObject out = PageRequests.ok();
            out.add("servers", new JsonArray());
            reply.accept(out);
            return;
        }
        Listing listing = new Listing(reply);
        Listing previous = listings.put(player.getUniqueId(), listing);
        if (previous != null) {
            previous.finish(PageRequests.error("superseded"));
        }
        send(player, "GetServer");
        if (listed.contains("*")) {
            send(player, "GetServers");
        } else {
            for (String server : listed) {
                listing.expect(server);
                send(player, "PlayerCount", server);
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (listings.remove(player.getUniqueId(), listing)) {
                listing.finish(listing.answeredAny() ? listing.result() : PageRequests.error("no_proxy"));
            }
        }, TIMEOUT_TICKS);
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!BUNGEE.equals(channel)) {
            return;
        }
        Listing listing = listings.get(player.getUniqueId());
        if (listing == null) {
            return;
        }
        try {
            ByteArrayDataInput in = ByteStreams.newDataInput(message);
            String sub = in.readUTF();
            switch (sub) {
                case "GetServer" -> listing.current = in.readUTF();
                case "GetServers" -> {
                    for (String server : in.readUTF().split(",\\s*")) {
                        if (!server.isBlank()) {
                            listing.expect(server.trim());
                            send(player, "PlayerCount", server.trim());
                        }
                    }
                    listing.serversKnown = true;
                }
                case "PlayerCount" -> listing.count(in.readUTF(), in.readInt());
                default -> {
                    return;
                }
            }
        } catch (RuntimeException malformed) {
            return;
        }
        if (listing.complete() && listings.remove(player.getUniqueId(), listing)) {
            listing.finish(listing.result());
        }
    }

    private void send(Player player, String... parts) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        for (String part : parts) {
            out.writeUTF(part);
        }
        player.sendPluginMessage(plugin, BUNGEE, out.toByteArray());
    }

    /** One player's server list as the proxy's answers come in. */
    private static final class Listing {
        private final Consumer<JsonObject> reply;
        private final Map<String, Integer> counts = new LinkedHashMap<>();
        private final List<String> waiting = new ArrayList<>();
        volatile String current;
        volatile boolean serversKnown;
        private boolean done;

        Listing(Consumer<JsonObject> reply) {
            this.reply = reply;
        }

        synchronized void expect(String server) {
            counts.putIfAbsent(server, null);
            waiting.add(server.toLowerCase(Locale.ROOT));
        }

        synchronized void count(String server, int players) {
            for (String known : counts.keySet()) {
                if (known.equalsIgnoreCase(server)) {
                    counts.put(known, players);
                }
            }
            waiting.remove(server.toLowerCase(Locale.ROOT));
        }

        synchronized boolean answeredAny() {
            return current != null || counts.values().stream().anyMatch(java.util.Objects::nonNull);
        }

        synchronized boolean complete() {
            return current != null && waiting.isEmpty() && (serversKnown || !counts.isEmpty());
        }

        synchronized JsonObject result() {
            JsonObject out = PageRequests.ok();
            if (current != null) {
                out.addProperty("current", current);
            }
            JsonArray servers = new JsonArray();
            counts.forEach((name, players) -> {
                JsonObject s = new JsonObject();
                s.addProperty("name", name);
                if (players != null) {
                    s.addProperty("players", players);
                }
                servers.add(s);
            });
            out.add("servers", servers);
            return out;
        }

        synchronized void finish(JsonObject answer) {
            if (!done) {
                done = true;
                reply.accept(answer);
            }
        }
    }
}
