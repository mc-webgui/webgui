package land.webgui.paper;

import java.nio.file.Path;
import land.webgui.protocol.Payloads;
import land.webgui.protocol.Protocol;
import land.webgui.protocol.RateLimiter;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.plugin.messaging.PluginMessageListener;

/**
 * WebGUI's server side on Paper: the same protocol, config and commands as the mod's, so players
 * keep the WebGUI client mod they have and a server picks whichever side suits it.
 */
public final class WebGUIPaper extends JavaPlugin implements PluginMessageListener {

    private static volatile WebGUIPaper instance;

    private PaperConfig config;
    private Pages pages;
    private Clients clients;
    private UpdateChecker updates;
    private RateLimiter limiter;

    static WebGUIPaper instance() {
        return instance;
    }

    @Override
    public void onEnable() {
        config = new PaperConfig(configPath(), getLogger());
        config.load();
        pages = new Pages(this, config);
        clients = new Clients(this);
        updates = new UpdateChecker(this);
        limiter = new RateLimiter((player, bucket, limit) -> getLogger().warning("Dropping " + bucket.what()
                + " from " + player + ": over " + limit + "/s. Raise or disable " + bucket.setting()
                + " in " + configPath() + " if this is legitimate."));

        Messenger messenger = getServer().getMessenger();
        for (Protocol.Channel channel : Protocol.Channel.values()) {
            if (channel == Protocol.Channel.PAGE_EVENT || channel == Protocol.Channel.ASSET_REQUEST) {
                messenger.registerIncomingPluginChannel(this, channel.id(), this);
            } else {
                messenger.registerOutgoingPluginChannel(this, channel.id());
            }
        }
        getServer().getPluginManager().registerEvents(clients, this);
        PluginCommand command = getCommand("webgui");
        if (command != null) {
            Commands commands = new Commands(this);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
        instance = this;
        getLogger().info("WebGUI " + version() + " for Paper, protocol " + Protocol.VERSION);
        updates.checkAsync();
    }

    @Override
    public void onDisable() {
        instance = null;
        getServer().getMessenger().unregisterIncomingPluginChannel(this);
        getServer().getMessenger().unregisterOutgoingPluginChannel(this);
    }

    /** Re-reads the config and sends every greeted player the settings their client holds. */
    void reload() {
        config.load();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (clients.greeted(player)) {
                clients.sendConfig(player);
            }
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!Protocol.Channel.PAGE_EVENT.id().equals(channel)) {
            // Asset requests: this plugin hosts no pages yet, so there is nothing to answer.
            return;
        }
        Payloads.PageEvent event;
        try {
            event = Payloads.PageEvent.decode(message);
        } catch (IllegalArgumentException malformed) {
            getLogger().warning("Malformed page event from " + player.getName() + ": " + malformed.getMessage());
            return;
        }
        if (!limiter.allow(player.getUniqueId(), player.getName(), RateLimiter.Bucket.PAGE_EVENTS, 1,
                config.pageEventsPerSecond())) {
            return;
        }
        getServer().getPluginManager().callEvent(new PageEventReceivedEvent(player, event.channel(), event.json()));
    }

    /** This plugin's version, which is the mod version it is released with. */
    @SuppressWarnings("deprecation") // getPluginMeta is Paper 1.20.5+; this jar loads on 1.20.1.
    String version() {
        return getDescription().getVersion();
    }

    /** What the handshake reports, as the mod reports {@code 2.3.0+mc1.21.11}. */
    String helloVersion() {
        return version() + "+paper";
    }

    Path configPath() {
        return getDataFolder().toPath().resolve("server.json");
    }

    PaperConfig config() {
        return config;
    }

    Pages pages() {
        return pages;
    }

    Clients clients() {
        return clients;
    }

    UpdateChecker updates() {
        return updates;
    }

    RateLimiter limiter() {
        return limiter;
    }
}
