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
    private PaperAssets assets;
    private Placeholders placeholders;
    private Bindings bindings;
    private WorldScreens screens;

    static WebGUIPaper instance() {
        return instance;
    }

    @Override
    public void onEnable() {
        config = new PaperConfig(configPath(), getLogger());
        config.load();
        placeholders = new Placeholders(this);
        pages = new Pages(this, config, placeholders);
        assets = new PaperAssets(this);
        assets.reload();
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
        getServer().getPluginManager().registerEvents(new DeathScreens(this), this);
        screens = new WorldScreens(this);
        screens.load();
        bindings = new Bindings(this);
        getServer().getPluginManager().registerEvents(bindings, this);
        PluginCommand command = getCommand("webgui");
        if (command != null) {
            Commands commands = new Commands(this);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
        // Once a second: a main-menu token is renewed half its lifetime after it was signed.
        Bukkit.getScheduler().runTaskTimer(this, pages::renewMainMenus, 20, 20);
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
        assets.reload();
        // An item refused before may be allowed now, or still refused, which is worth saying again.
        bindings.items().forgetRefused();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (clients.greeted(player)) {
                clients.sendConfig(player);
            }
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (Protocol.Channel.ASSET_REQUEST.id().equals(channel)) {
            String path;
            try {
                path = Payloads.AssetRequest.decode(message).path();
            } catch (IllegalArgumentException malformed) {
                getLogger().warning("Malformed page file request from " + player.getName() + ": " + malformed.getMessage());
                return;
            }
            assets.serve(player, path);
            return;
        }
        if (!Protocol.Channel.PAGE_EVENT.id().equals(channel)) {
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
        if (Placeholders.CHANNEL.equals(event.channel())) {
            // WebGUI's own request, answered here; other plugins have nothing to add to it.
            placeholders.answer(player, event.json());
            return;
        }
        if (land.webgui.protocol.Screens.URL_REQUEST.equals(event.channel())) {
            // The client asking for a screen's address again; not a page event of anyone's.
            screens.answer(player, event.json());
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

    PaperAssets assets() {
        return assets;
    }

    Placeholders placeholders() {
        return placeholders;
    }

    Bindings bindings() {
        return bindings;
    }

    WorldScreens screens() {
        return screens;
    }
}
