package land.webgui;

import land.webgui.server.WebGUIUpdateChecker;
import land.webgui.server.WebviewServerConfig;
//? if fabric {
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
//? } else {
/*import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;*/
//? }
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

//? if !fabric {
/*@Mod(WebGUIMod.MOD_ID)*/
//? }
public final class WebGUIMod
        //? if fabric {
        implements ModInitializer
        //? }
{
    public static final String MOD_ID = "webgui";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    //? if fabric {
    @Override
    public void onInitialize() {
        WebviewNetworking.registerPayloadTypes();
        WebviewNetworking.registerServerReceivers();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            WebviewServerConfig.load();
            EntityBindingStore.load();
            BlockBindingStore.load();
            RuleBindings.load();
            land.webgui.server.WorldScreenStore.load(server);
            land.webgui.server.WebviewAssets.reload();
        });
        EntityInteractionListener.register();
        BlockItemInteractionListener.register();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            WebGUIUpdateChecker.checkAsync();
            land.webgui.server.WebviewPermissions.serverStarted(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> land.webgui.server.WebviewPermissions.serverStopped());
        WebviewCommands.register();
        WebviewJoinHud.register();
        land.webgui.server.WebviewDeathListener.register();
        land.webgui.server.WebviewPlaceholderApi.register();
        land.webgui.server.WebviewPermissions.register();
        land.webgui.server.WorldScreenStore.register();
        LOGGER.info("WebGUI common init (S2C payloads, commands).");
    }
    //? } else {
    /*public WebGUIMod(IEventBus modBus) {
        // Registers C2S + S2C types; S2C receive-handlers are wired client-side
        // only inside registerPayloadTypes (see the note there).
        WebviewNetworking.registerPayloadTypes(modBus);
        EntityInteractionListener.register();
        BlockItemInteractionListener.register();
        WebviewCommands.register();
        WebviewJoinHud.register();
        land.webgui.server.WebviewDeathListener.register();
        land.webgui.server.WebviewPlaceholderApi.register();
        land.webgui.server.WebviewPermissions.register();
        land.webgui.server.WorldScreenStore.register();
        NeoForge.EVENT_BUS.addListener(this::onServerStarting);
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onServerStopped);
        //? if >=1.21.5 {
        Dist dist = FMLEnvironment.getDist();
        //? } else {
        Dist dist = FMLEnvironment.dist;
        //? }
        if (dist == Dist.CLIENT) {
            WebGUIClient.initClient(modBus);
        }
        LOGGER.info("WebGUI common init (S2C payloads, commands).");
    }

    private void onServerStarting(ServerStartingEvent event) {
        WebviewServerConfig.load();
        EntityBindingStore.load();
        BlockBindingStore.load();
        RuleBindings.load();
        land.webgui.server.WorldScreenStore.load(event.getServer());
        land.webgui.server.WebviewAssets.reload();
    }

    private void onServerStarted(ServerStartedEvent event) {
        WebGUIUpdateChecker.checkAsync();
        land.webgui.server.WebviewPermissions.serverStarted(event.getServer());
    }

    private void onServerStopped(ServerStoppedEvent event) {
        land.webgui.server.WebviewPermissions.serverStopped();
    }*/
    //? }
}
