package land.webgui;

import land.webgui.server.WebviewServerConfig;
import net.minecraft.server.level.ServerPlayer;
//? if fabric {
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
//? } else {
/*import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;*/
//? }

public final class WebviewJoinHud {

    private WebviewJoinHud() {}

    //? if fabric {
    public static void register() {
        land.webgui.server.MainMenuRenewal.register();
        ServerPlayConnectionEvents.JOIN.register(
                (handler, sender, server) -> {
                    ServerPlayer player = handler.player;
                    if (player == null) {
                        return;
                    }

                    // Before the client check: this one is about the server's own version and
                    // is worth saying to an operator whose client has no WebGUI at all.
                    land.webgui.server.WebGUIUpdateChecker.notifyOnJoin(player);

                    // First: everything below is pointless for a client that cannot receive it,
                    // and this is also where such a client is told so.
                    if (!land.webgui.server.WebviewClientCheck.onJoin(player)) {
                        return;
                    }

                    WebviewNetworking.sendConfigSnapshot(player);

                    if (!WebviewServerConfig.autoHudOnJoin()) {
                        return;
                    }
                    String url = WebviewServerConfig.autoHudUrl();
                    if (url.isEmpty()) {
                        WebGUIMod.LOGGER.warn(
                                "webgui: autoHudOnJoin is true but autoHudUrl is empty — set autoHudUrl in config/webgui/server.json");
                        return;
                    }
                    WebviewNetworking.openHud(player, url);
                    WebGUIMod.LOGGER.info("webgui: auto HUD for {} → {}", player.getName().getString(), url);
                });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.player != null) {
                land.webgui.server.WebviewRateLimiter.forget(handler.player.getUUID());
                land.webgui.server.MainMenuRenewal.forget(handler.player.getUUID());
            }
        });
    }
    //? } else {
    /*public static void register() {
        land.webgui.server.MainMenuRenewal.register();
        NeoForge.EVENT_BUS.addListener(WebviewJoinHud::onPlayerJoin);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            land.webgui.server.WebviewRateLimiter.forget(event.getEntity().getUUID());
            land.webgui.server.MainMenuRenewal.forget(event.getEntity().getUUID());
        });
    }

    private static void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        ServerPlayer player = (ServerPlayer) event.getEntity();

        // Before the client check: this one is about the server's own version and is worth
        // saying to an operator whose client has no WebGUI at all.
        land.webgui.server.WebGUIUpdateChecker.notifyOnJoin(player);

        // First: everything below is pointless for a client that cannot receive it, and
        // this is also where such a client is told so.
        if (!land.webgui.server.WebviewClientCheck.onJoin(player)) {
            return;
        }

        WebviewNetworking.sendConfigSnapshot(player);

        if (!WebviewServerConfig.autoHudOnJoin()) {
            return;
        }
        String url = WebviewServerConfig.autoHudUrl();
        if (url.isEmpty()) {
            WebGUIMod.LOGGER.warn(
                    "webgui: autoHudOnJoin is true but autoHudUrl is empty — set autoHudUrl in config/webgui/server.json");
            return;
        }
        WebviewNetworking.openHud(player, url);
        WebGUIMod.LOGGER.info("webgui: auto HUD for {} -> {}", player.getName().getString(), url);
    }*/
    //? }
}
