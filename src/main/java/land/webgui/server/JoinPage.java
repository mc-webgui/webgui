package land.webgui.server;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import land.webgui.WebGUIMod;
import land.webgui.WebviewNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
//? if fabric {
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
//? } else {
/*import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;*/
//? }

/**
 * The full-screen page a server opens once a player has joined: rules, news, a welcome.
 *
 * <p>It opens {@code joinPage.delayTicks} after the join, so after the auto HUD rather than at
 * the same moment, and only for a player still online then.
 */
public final class JoinPage {

    private record Due(long tick, boolean firstJoin) {}

    private static final Map<UUID, Due> DUE = new ConcurrentHashMap<>();
    private static long ticks;

    private JoinPage() {}

    public static void register() {
        //? if fabric {
        ServerTickEvents.END_SERVER_TICK.register(JoinPage::tick);
        //? } else {
        /*NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer()));*/
        //? }
    }

    /** Queues the page for a player who just joined, when the server has one for them. */
    public static void joined(ServerPlayer player) {
        String url = WebviewServerConfig.joinPageUrl();
        if (url.isEmpty()) {
            return;
        }
        boolean first = firstJoin(player);
        if (WebviewServerConfig.joinPageFirstJoinOnly() && !first) {
            return;
        }
        DUE.put(player.getUUID(), new Due(ticks + WebviewServerConfig.joinPageDelayTicks(), first));
    }

    /** Forgets a player who left before their page opened. */
    public static void forget(UUID player) {
        DUE.remove(player);
    }

    /**
     * Whether this is the player's first time on the server: they have never left it. The game
     * counts every disconnect in the player's statistics, which the server keeps per world.
     */
    static boolean firstJoin(ServerPlayer player) {
        return player.getStats().getValue(Stats.CUSTOM.get(Stats.LEAVE_GAME)) == 0;
    }

    private static void tick(MinecraftServer server) {
        ticks++;
        if (DUE.isEmpty()) {
            return;
        }
        for (Iterator<Map.Entry<UUID, Due>> it = DUE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Due> e = it.next();
            if (e.getValue().tick() > ticks) {
                continue;
            }
            it.remove();
            ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
            String url = WebviewServerConfig.joinPageUrl();
            if (player == null || url.isEmpty()) {
                continue;
            }
            WebviewNetworking.openGui(player, WebviewPlaceholders.resolveJoin(url, player, e.getValue().firstJoin()));
            WebGUIMod.LOGGER.info("webgui: join page for {} -> {}", player.getName().getString(), url);
        }
    }
}
