package land.webgui.paper;

import com.google.gson.JsonObject;
import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

/**
 * Logging in through a page, with AuthMe: {@code webgui:auth}, and nothing else for a player AuthMe
 * has not logged in yet.
 *
 * <p>Until AuthMe says the player is in, they get no signed token and no page but the login page:
 * on an offline-mode server anyone can join under any name, and a token is what a server's web
 * backend trusts to say who the player is. Their pages' events are dropped too, except the login
 * page's own requests. Once AuthMe logs them in, by this page, the chat, a session or a premium
 * plugin, they get what everyone gets on join.
 *
 * <p>The password goes through the player's own {@code /login} and {@code /register}, as if typed,
 * so AuthMe applies everything it would: captcha, brute-force protection, two-factor, the per-IP
 * limits, its own password rules and its own log filtering. Going through its API instead would
 * skip most of that.
 */
final class AuthRequests implements PageRequests.Handler, Listener {

    static final String CHANNEL = "webgui:auth";
    /** AuthMe's own default for allowed password characters: printable ASCII, no spaces. */
    private static final Pattern PASSWORD = Pattern.compile("[!-~]{1,128}");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]{1,64}@[^\\s@]{1,190}");
    /** How long AuthMe has to say how a login went before the page hears "see the chat". */
    private static final long ANSWER_TICKS = 100;
    /** How long after joining a session or premium login has to happen before the form opens. */
    private static final long FORM_DELAY_TICKS = 30;

    private final WebGUIPaper plugin;
    /** The request each player is waiting on AuthMe for. */
    private final Map<UUID, Consumer<JsonObject>> waiting = new ConcurrentHashMap<>();
    /** Who registered, as far as AuthMe's database said when last asked. */
    private final Set<UUID> registered = ConcurrentHashMap.newKeySet();
    /** Players AuthMe's database has been asked about since they joined. */
    private final Set<UUID> checked = ConcurrentHashMap.newKeySet();
    /** Players whose login page waits for that answer, which came later than the page was due. */
    private final Set<UUID> formWaiting = ConcurrentHashMap.newKeySet();
    /** AuthMe's config.yml as last read: on enable and on {@code /webgui reload}. */
    private volatile YamlConfiguration settings = new YamlConfiguration();

    AuthRequests(WebGUIPaper plugin) {
        this.plugin = plugin;
    }

    /** Whether AuthMe is on this server; nothing here does anything otherwise. */
    static boolean present() {
        return Bukkit.getPluginManager().isPluginEnabled("AuthMe") && Hook.api();
    }

    void enable() {
        reload();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Hook.listen(plugin, this);
    }

    /**
     * Whether the player may have tokens and pages: logged in, or someone AuthMe leaves alone
     * (an NPC, an unrestricted name, or an unregistered player where registering is optional).
     */
    boolean loggedIn(Player player) {
        if (Hook.loggedIn(player)) {
            return true;
        }
        if (settings().getBoolean("settings.registration.force", true)) {
            return false;
        }
        // Registering is optional, so only a registered player has to log in. Until the database
        // has said whether this one is, they are treated as one who has to.
        UUID id = player.getUniqueId();
        return checked.contains(id) && !registered.contains(id);
    }

    /**
     * Shows the login page to a player who joined and is not logged in yet, after giving a
     * session or premium login a moment to happen first.
     */
    void joined(Player player) {
        refreshRegistered(player);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || loggedIn(player)) {
                return;
            }
            if (checked.contains(player.getUniqueId())) {
                showForm(player);
            } else {
                // The database is slow to answer: the page opens when it does, if still needed.
                formWaiting.add(player.getUniqueId());
            }
        }, FORM_DELAY_TICKS);
    }

    /** The login page, with no token: it is the one page a player who is not in yet may have. */
    void showForm(Player player) {
        String url = plugin.config().loginPageUrl();
        if (!url.isEmpty()) {
            plugin.pages().openUnsigned(player, url);
        }
    }

    /**
     * Asks AuthMe's database whether the player registered, off the main thread. Where registering
     * is optional, the answer can let them in: then they get what everyone else got on join.
     */
    private void refreshRegistered(Player player) {
        String name = player.getName();
        UUID id = player.getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean isRegistered = Hook.registered(name);
            Bukkit.getScheduler().runTask(plugin, () -> recordRegistered(player, isRegistered));
        });
    }

    /** On the main thread: what the database said, for a player who is still here. */
    private void recordRegistered(Player player, boolean isRegistered) {
        if (!player.isOnline()) {
            return;
        }
        UUID id = player.getUniqueId();
        boolean before = loggedIn(player);
        if (isRegistered) {
            registered.add(id);
        } else {
            registered.remove(id);
        }
        checked.add(id);
        boolean now = loggedIn(player);
        if (!before && now) {
            formWaiting.remove(id);
            plugin.clients().loggedIn(player);
        } else if (!now && formWaiting.remove(id)) {
            showForm(player);
        }
    }

    @Override
    public void handle(Player player, JsonObject request, Consumer<JsonObject> reply) {
        String op = PageRequests.string(request, "op");
        if ("login".equals(op) || "register".equals(op)) {
            if (Hook.loggedIn(player)) {
                reply.accept(PageRequests.error("already_logged_in"));
                return;
            }
            String password = PageRequests.string(request, "password");
            if (password == null || !PASSWORD.matcher(password).matches()) {
                reply.accept(PageRequests.error("invalid_password"));
                return;
            }
            String command;
            if ("login".equals(op)) {
                command = "login " + password;
            } else {
                String args = registerArgs(password, PageRequests.string(request, "email"), reply);
                if (args == null) {
                    return;
                }
                command = "register " + args;
            }
            Consumer<JsonObject> previous = waiting.put(player.getUniqueId(), reply);
            if (previous != null) {
                previous.accept(PageRequests.error("superseded"));
            }
            player.performCommand(command);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                // No word from AuthMe: a captcha, a temporary ban, an IP limit, two-factor, or a
                // rule it explained in the chat.
                if (waiting.remove(player.getUniqueId(), reply)) {
                    reply.accept(PageRequests.error("refused"));
                }
            }, ANSWER_TICKS);
            return;
        }
        // "status": what the page needs to show the right form.
        String name = player.getName();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean isRegistered = Hook.registered(name);
            Bukkit.getScheduler().runTask(plugin, () -> {
                recordRegistered(player, isRegistered);
                reply.accept(status(player, isRegistered));
            });
        });
    }

    private JsonObject status(Player player, boolean isRegistered) {
        YamlConfiguration s = settings();
        JsonObject out = PageRequests.ok();
        out.addProperty("loggedIn", Hook.loggedIn(player));
        out.addProperty("registered", isRegistered);
        out.addProperty("registrationEnabled", s.getBoolean("settings.registration.enabled", true));
        out.addProperty("emailRequired", "EMAIL_MANDATORY".equalsIgnoreCase(s.getString("settings.registration.secondArg", ""))
                || "EMAIL".equalsIgnoreCase(s.getString("settings.registration.type", "")));
        out.addProperty("emailOptional", "EMAIL_OPTIONAL".equalsIgnoreCase(s.getString("settings.registration.secondArg", "")));
        out.addProperty("minPasswordLength", s.getInt("settings.security.minPasswordLength", 5));
        out.addProperty("maxPasswordLength", s.getInt("settings.security.passwordMaxLength", 30));
        out.addProperty("timeoutSeconds", s.getInt(isRegistered
                ? "settings.restrictions.loginTimeout" : "settings.restrictions.registerTimeout", 30));
        return out;
    }

    /**
     * What follows {@code /register}, the way AuthMe's settings want it; null after replying with
     * the reason when it cannot be built.
     */
    private String registerArgs(String password, String email, Consumer<JsonObject> reply) {
        YamlConfiguration s = settings();
        int min = s.getInt("settings.security.minPasswordLength", 5);
        int max = s.getInt("settings.security.passwordMaxLength", 30);
        if (password.length() < min) {
            reply.accept(PageRequests.error("password_too_short"));
            return null;
        }
        if (password.length() > max) {
            reply.accept(PageRequests.error("password_too_long"));
            return null;
        }
        String type = s.getString("settings.registration.type", "PASSWORD");
        String second = s.getString("settings.registration.secondArg", "CONFIRMATION");
        boolean hasEmail = email != null && EMAIL.matcher(email).matches();
        if ("EMAIL".equalsIgnoreCase(type)) {
            // Registering by email: AuthMe mails a password, and takes the address twice.
            if (!hasEmail) {
                reply.accept(PageRequests.error("email_required"));
                return null;
            }
            return email + " " + email;
        }
        if ("EMAIL_MANDATORY".equalsIgnoreCase(second) || ("EMAIL_OPTIONAL".equalsIgnoreCase(second) && hasEmail)) {
            if (!hasEmail) {
                reply.accept(PageRequests.error("email_required"));
                return null;
            }
            return password + " " + email;
        }
        if ("NONE".equalsIgnoreCase(second)) {
            return password;
        }
        return password + " " + password;
    }

    /** Reads AuthMe's config.yml again, for its registration and password settings. */
    void reload() {
        Plugin authMe = Bukkit.getPluginManager().getPlugin("AuthMe");
        settings = authMe == null ? new YamlConfiguration()
                : YamlConfiguration.loadConfiguration(new File(authMe.getDataFolder(), "config.yml"));
    }

    private YamlConfiguration settings() {
        return settings;
    }

    // AuthMe's events, forwarded by Hook so this class names none of its types.

    void onLogin(Player player) {
        registered.add(player.getUniqueId());
        Consumer<JsonObject> reply = waiting.remove(player.getUniqueId());
        if (reply != null) {
            reply.accept(PageRequests.ok());
        }
        plugin.clients().loggedIn(player);
    }

    void onRegister(Player player) {
        registered.add(player.getUniqueId());
        // AuthMe logs a new player in right after, unless told not to; the page hears either way.
        Consumer<JsonObject> reply = waiting.remove(player.getUniqueId());
        if (reply != null) {
            JsonObject ok = PageRequests.ok();
            ok.addProperty("registered", true);
            reply.accept(ok);
        }
    }

    void onFailedLogin(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            Consumer<JsonObject> reply = waiting.remove(player.getUniqueId());
            if (reply != null) {
                reply.accept(PageRequests.error("wrong_password"));
            }
        });
    }

    /** Logged out or unregistered: back to the login page, and no more tokens. */
    void onLogout(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            refreshRegistered(player);
            plugin.clients().loggedOut(player);
            showForm(player);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        waiting.remove(id);
        registered.remove(id);
        checked.remove(id);
        formWaiting.remove(id);
    }

    /** The only place AuthMe's classes are named, so nothing loads them unless it is installed. */
    private static final class Hook {
        private Hook() {
        }

        static boolean api() {
            return fr.xephi.authme.api.v3.AuthMeApi.getInstance() != null;
        }

        static boolean loggedIn(Player player) {
            fr.xephi.authme.api.v3.AuthMeApi api = fr.xephi.authme.api.v3.AuthMeApi.getInstance();
            return api == null || api.isAuthenticated(player) || api.isUnrestricted(player) || api.isNpc(player);
        }

        /** Asks AuthMe's database: off the main thread. */
        static boolean registered(String name) {
            fr.xephi.authme.api.v3.AuthMeApi api = fr.xephi.authme.api.v3.AuthMeApi.getInstance();
            return api != null && api.isRegistered(name);
        }

        static void listen(WebGUIPaper plugin, AuthRequests auth) {
            Bukkit.getPluginManager().registerEvents(new Listener() {
                @EventHandler(priority = EventPriority.MONITOR)
                public void onLogin(fr.xephi.authme.events.LoginEvent event) {
                    auth.onLogin(event.getPlayer());
                }

                @EventHandler(priority = EventPriority.MONITOR)
                public void onRegister(fr.xephi.authme.events.RegisterEvent event) {
                    auth.onRegister(event.getPlayer());
                }

                @EventHandler(priority = EventPriority.MONITOR)
                public void onFailed(fr.xephi.authme.events.FailedLoginEvent event) {
                    auth.onFailedLogin(event.getPlayer());
                }

                @EventHandler(priority = EventPriority.MONITOR)
                public void onLogout(fr.xephi.authme.events.LogoutEvent event) {
                    auth.onLogout(event.getPlayer());
                }

                @EventHandler(priority = EventPriority.MONITOR)
                public void onUnregister(fr.xephi.authme.events.UnregisterByPlayerEvent event) {
                    if (event.getPlayer() != null) {
                        auth.onLogout(event.getPlayer());
                    }
                }

                @EventHandler(priority = EventPriority.MONITOR)
                public void onUnregisterByAdmin(fr.xephi.authme.events.UnregisterByAdminEvent event) {
                    if (event.getPlayer() != null) {
                        auth.onLogout(event.getPlayer());
                    }
                }
            }, plugin);
        }
    }
}
