package land.webgui.server;

import java.time.Instant;
import java.util.UUID;
import land.webgui.WebGUIMod;
import land.webgui.WebviewNetworking;
import land.webgui.protocol.MainMenuUrls;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
//? if fabric {
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
//? } else {
/*import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;*/
//? }

/**
 * Keeps each player's main-menu token fresh.
 *
 * <p>The client opens the main-menu page whenever the player presses the key, long after the
 * server sent its URL, so the token signed then would have expired. Once a second this sends each
 * player whose token is half spent the same page again, freshly signed. The client only replaces
 * the URL it holds; a main menu that is open stays as it is.
 */
public final class MainMenuRenewal {

    private static final MainMenuUrls URLS = new MainMenuUrls();
    private static int ticks;

    private MainMenuRenewal() {}

    public static void register() {
        //? if fabric {
        ServerTickEvents.END_SERVER_TICK.register(MainMenuRenewal::tick);
        //? } else {
        /*NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer()));*/
        //? }
    }

    /** Notes the main-menu URL sent to a player, as set; returns it trimmed, empty for none. */
    public static String sent(ServerPlayer player, String url) {
        String u = url == null ? "" : url.trim();
        URLS.sent(player.getUUID(), u, Instant.now().getEpochSecond());
        return u;
    }

    /** Forgets a player who left. */
    public static void forget(UUID player) {
        URLS.forget(player);
    }

    private static void tick(MinecraftServer server) {
        if (++ticks < 20) {
            return;
        }
        ticks = 0;
        if (!WebviewServerConfig.enableTokens()) {
            return;
        }
        URLS.due(Instant.now().getEpochSecond(), WebviewServerConfig.tokenTtlSeconds()).forEach((id, url) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                URLS.forget(id);
                return;
            }
            try {
                WebviewNetworking.sendMainMenuUrl(player, url);
            } catch (RuntimeException e) {
                // Said once, not every second: the page is not renewed again until it is set anew.
                URLS.forget(id);
                WebGUIMod.LOGGER.warn("webgui: main menu for {} not renewed: {}", player.getName().getString(), e.toString());
            }
        });
    }
}
