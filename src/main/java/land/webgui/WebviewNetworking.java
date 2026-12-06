package land.webgui;

import land.webgui.server.WebviewServerConfig;
import land.webgui.server.WebviewServerEvents;
import land.webgui.server.WebviewSignedToken;
import land.webgui.server.WebviewUrlBuilder;
//? if fabric {
//? if >=1.20.5 {
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
//? } else {
/*import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;*/
//? }
import net.minecraft.server.level.ServerPlayer;
//? } else {
/*import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;*/
//? }

public final class WebviewNetworking {
    public static final int PROTOCOL_VERSION = land.webgui.protocol.Protocol.VERSION;
    public static final int MODE_GUI = land.webgui.protocol.Protocol.MODE_GUI;
    public static final int MODE_HUD = land.webgui.protocol.Protocol.MODE_HUD;
    public static final int MAX_URL_LENGTH = land.webgui.protocol.Protocol.MAX_URL_LENGTH;

    /** What the far end of a connection turned out to be. */
    public enum ClientKind {
        /** Speaks this protocol: the handshake channel is registered. */
        CURRENT,
        /** Has WebGUI, but an older build without the handshake channel. */
        OUTDATED,
        /** No WebGUI at all — a vanilla client, or one that simply does not have it. */
        ABSENT,
    }

    private WebviewNetworking() {}

    //? if fabric {
    public static void registerPayloadTypes() {
        //? if >=1.20.5 {
        //? if >=26 {
        /*var toClient = PayloadTypeRegistry.clientboundPlay();
        var toServer = PayloadTypeRegistry.serverboundPlay();
        *///? } else {
        var toClient = PayloadTypeRegistry.playS2C();
        var toServer = PayloadTypeRegistry.playC2S();
        //? }
        toClient.register(WebviewPayloads.OpenWebS2CPayload.TYPE, WebviewPayloads.OpenWebS2CPayload.STREAM_CODEC);
        toClient.register(WebviewPayloads.WebUIMainMenuPayload.TYPE, WebviewPayloads.WebUIMainMenuPayload.STREAM_CODEC);
        toClient.register(WebviewPayloads.WebviewEmitS2CPayload.TYPE, WebviewPayloads.WebviewEmitS2CPayload.STREAM_CODEC);
        toClient.register(WebviewPayloads.WebviewEntityContextS2CPayload.TYPE, WebviewPayloads.WebviewEntityContextS2CPayload.STREAM_CODEC);
        toClient.register(WebviewPayloads.WebviewTrustedOriginsS2CPayload.TYPE, WebviewPayloads.WebviewTrustedOriginsS2CPayload.STREAM_CODEC);
        toClient.register(WebviewPayloads.WebviewDeathS2CPayload.TYPE, WebviewPayloads.WebviewDeathS2CPayload.STREAM_CODEC);
        toClient.register(WebviewPayloads.WebviewHelloS2CPayload.TYPE, WebviewPayloads.WebviewHelloS2CPayload.STREAM_CODEC);
        toClient.register(WebviewPayloads.WebviewAssetManifestS2CPayload.TYPE, WebviewPayloads.WebviewAssetManifestS2CPayload.STREAM_CODEC);
        toClient.register(WebviewPayloads.WebviewAssetChunkS2CPayload.TYPE, WebviewPayloads.WebviewAssetChunkS2CPayload.STREAM_CODEC);
        toClient.register(WebviewPayloads.HudLayerS2CPayload.TYPE, WebviewPayloads.HudLayerS2CPayload.STREAM_CODEC);
        toServer.register(WebviewPayloads.WebviewPageEventC2SPayload.TYPE, WebviewPayloads.WebviewPageEventC2SPayload.STREAM_CODEC);
        toServer.register(WebviewPayloads.WebviewAssetRequestC2SPayload.TYPE, WebviewPayloads.WebviewAssetRequestC2SPayload.STREAM_CODEC);
        //? }
    }
    //? } else {
    /*public static void registerPayloadTypes(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> {
            // Optional, or NeoForge refuses any client that does not register every one
            // of these channels — including a client running an older WebGUI — and the
            // player is told "Incompatible client! Please use NeoForge <x>", which names
            // the wrong mod entirely. WebGUI enhances a client; it does not gate entry.
            // Servers that really do require it set requireClientMod in server.json, and
            // then the kick message says so in as many words.
            final var reg = event.registrar("1").optional();
            reg.playToServer(WebviewPayloads.WebviewPageEventC2SPayload.TYPE,
                    WebviewPayloads.WebviewPageEventC2SPayload.STREAM_CODEC,
                    (payload, ctx) -> {
                        net.minecraft.server.level.ServerPlayer sender = (net.minecraft.server.level.ServerPlayer) ctx.player();
                        // Checked here, off the server thread: enqueueing first would put the
                        // flood on the tick loop, which is the thing being protected.
                        if (sender == null || !land.webgui.server.WebviewRateLimiter.allowPageEvent(sender.getUUID(), sender.getName().getString())) {
                            return;
                        }
                        ctx.enqueueWork(() ->
                                WebviewServerEvents.firePageEvent(sender, payload.channel(), payload.jsonPayload()));
                    });

            reg.playToServer(WebviewPayloads.WebviewAssetRequestC2SPayload.TYPE,
                    WebviewPayloads.WebviewAssetRequestC2SPayload.STREAM_CODEC,
                    (payload, ctx) -> {
                        net.minecraft.server.level.ServerPlayer sender = (net.minecraft.server.level.ServerPlayer) ctx.player();
                        if (sender == null) {
                            return;
                        }
                        // Reading and slicing a file has no business on the tick loop, and
                        // the budget check inside is what keeps this from stalling it.
                        serveAsset(sender, payload.path());
                    });

            // S2C types register on both sides (the server sends them), but their
            // handlers touch client-only classes — loading those on a dedicated
            // server trips the RuntimeDistCleaner. So: real handlers on the client,
            // no-op handlers on the server (S2C is never received server-side).
            //? if >=1.21.5 {
            boolean client = net.neoforged.fml.loading.FMLEnvironment.getDist().isClient();
            //? } else {
            boolean client = net.neoforged.fml.loading.FMLEnvironment.dist.isClient();
            //? }
            if (client) {
                WebGUIClient.registerClientReceivers(event);
            } else {
                reg.playToClient(WebviewPayloads.OpenWebS2CPayload.TYPE,
                        WebviewPayloads.OpenWebS2CPayload.STREAM_CODEC, (payload, ctx) -> {});
                reg.playToClient(WebviewPayloads.WebUIMainMenuPayload.TYPE,
                        WebviewPayloads.WebUIMainMenuPayload.STREAM_CODEC, (payload, ctx) -> {});
                reg.playToClient(WebviewPayloads.WebviewEmitS2CPayload.TYPE,
                        WebviewPayloads.WebviewEmitS2CPayload.STREAM_CODEC, (payload, ctx) -> {});
                reg.playToClient(WebviewPayloads.WebviewEntityContextS2CPayload.TYPE,
                        WebviewPayloads.WebviewEntityContextS2CPayload.STREAM_CODEC, (payload, ctx) -> {});
                reg.playToClient(WebviewPayloads.WebviewTrustedOriginsS2CPayload.TYPE,
                        WebviewPayloads.WebviewTrustedOriginsS2CPayload.STREAM_CODEC, (payload, ctx) -> {});
                reg.playToClient(WebviewPayloads.WebviewDeathS2CPayload.TYPE,
                        WebviewPayloads.WebviewDeathS2CPayload.STREAM_CODEC, (payload, ctx) -> {});
                reg.playToClient(WebviewPayloads.WebviewHelloS2CPayload.TYPE,
                        WebviewPayloads.WebviewHelloS2CPayload.STREAM_CODEC, (payload, ctx) -> {});
                reg.playToClient(WebviewPayloads.WebviewAssetManifestS2CPayload.TYPE,
                        WebviewPayloads.WebviewAssetManifestS2CPayload.STREAM_CODEC, (payload, ctx) -> {});
                reg.playToClient(WebviewPayloads.WebviewAssetChunkS2CPayload.TYPE,
                        WebviewPayloads.WebviewAssetChunkS2CPayload.STREAM_CODEC, (payload, ctx) -> {});
                reg.playToClient(WebviewPayloads.HudLayerS2CPayload.TYPE,
                        WebviewPayloads.HudLayerS2CPayload.STREAM_CODEC, (payload, ctx) -> {});
            }
        });
    }*/
    //? }

    //? if fabric {
    public static void registerServerReceivers() {
        //? if >=1.20.5 {
        ServerPlayNetworking.registerGlobalReceiver(WebviewPayloads.WebviewPageEventC2SPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            String channel = payload.channel();
            String json    = payload.jsonPayload();
            // Checked here, off the server thread: scheduling first would put the flood on
            // the tick loop, which is the thing being protected.
            if (player == null || !land.webgui.server.WebviewRateLimiter.allowPageEvent(player.getUUID(), player.getName().getString())) {
                return;
            }
            context.server().execute(() ->
                    WebviewServerEvents.PAGE_EVENT.invoker().onPageEvent(player, channel, json));
        });

        ServerPlayNetworking.registerGlobalReceiver(WebviewPayloads.WebviewAssetRequestC2SPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (player == null) {
                return;
            }
            // Reading and slicing a file has no business on the tick loop, and the
            // budget check inside is what keeps this from being a way to stall it.
            serveAsset(player, payload.path());
        });
        //? } else {
        /*ServerPlayNetworking.registerGlobalReceiver(WebviewPayloads.PAGE_EVENT_CHANNEL, (server, player, handler, buf, responseSender) -> {
            String channel = buf.readUtf(WebviewPayloads.MAX_EVENT_NAME_LENGTH);
            String json    = buf.readUtf(WebviewPayloads.MAX_EVENT_DATA_LENGTH);
            // Checked here, off the server thread: scheduling first would put the flood on
            // the tick loop, which is the thing being protected.
            if (player == null || !land.webgui.server.WebviewRateLimiter.allowPageEvent(player.getUUID(), player.getName().getString())) {
                return;
            }
            server.execute(() -> WebviewServerEvents.PAGE_EVENT.invoker().onPageEvent(player, channel, json));
        });

        ServerPlayNetworking.registerGlobalReceiver(WebviewPayloads.ASSET_REQUEST_CHANNEL, (server, player, handler, buf, responseSender) -> {
            String path = buf.readUtf(WebviewPayloads.MAX_ASSET_PATH_LENGTH);
            if (player == null) {
                return;
            }
            // Reading and slicing a file has no business on the tick loop, and the budget
            // check inside is what keeps this from being a way to stall it.
            serveAsset(player, path);
        });*/
        //? }
    }
    //? } else {
    /*public static void registerServerReceivers() {} // no-op: handled in registerPayloadTypes for NeoForge*/
    //? }

    //? if fabric {
    public static void openGui(ServerPlayer player, String url) {
        clearEntityContext(player);
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.OpenWebS2CPayload(PROTOCOL_VERSION, MODE_GUI, withPlayerToken(player, url)));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeVarInt(PROTOCOL_VERSION);
        buf.writeVarInt(MODE_GUI);
        buf.writeUtf(withPlayerToken(player, url), MAX_URL_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.OPEN_WEB_CHANNEL, buf);*/
        //? }
    }

    public static void openHud(ServerPlayer player, String url) {
        clearEntityContext(player);
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.OpenWebS2CPayload(PROTOCOL_VERSION, MODE_HUD, withPlayerToken(player, url)));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeVarInt(PROTOCOL_VERSION);
        buf.writeVarInt(MODE_HUD);
        buf.writeUtf(withPlayerToken(player, url), MAX_URL_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.OPEN_WEB_CHANNEL, buf);*/
        //? }
    }

    /** Whether the player's client can show named HUD layers: WebGUI 2.11.0 or newer. */
    public static boolean supportsHudLayers(ServerPlayer player) {
        //? if >=1.20.5 {
        return ServerPlayNetworking.canSend(player, WebviewPayloads.HudLayerS2CPayload.TYPE);
        //? } else {
        /*return ServerPlayNetworking.canSend(player, WebviewPayloads.HUD_LAYER_CHANNEL);*/
        //? }
    }

    private static void sendHudLayer(ServerPlayer player, String layer, String url, int z, String region) {
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.HudLayerS2CPayload(layer, url, z, region));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(layer, land.webgui.protocol.Protocol.MAX_HUD_LAYER_LENGTH);
        buf.writeUtf(url, MAX_URL_LENGTH);
        buf.writeVarInt(z);
        buf.writeUtf(region, land.webgui.protocol.Protocol.MAX_HUD_REGION_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.HUD_LAYER_CHANNEL, buf);*/
        //? }
    }

    /** A HUD with no token and no placeholders: an empty one, {@code about:blank}. */
    private static void openHudUnsigned(ServerPlayer player, String url) {
        clearEntityContext(player);
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.OpenWebS2CPayload(PROTOCOL_VERSION, MODE_HUD, url));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeVarInt(PROTOCOL_VERSION);
        buf.writeVarInt(MODE_HUD);
        buf.writeUtf(url, MAX_URL_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.OPEN_WEB_CHANNEL, buf);*/
        //? }
    }

    public static void openGuiWithContext(ServerPlayer player, String url, String contextJson) {
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.OpenWebS2CPayload(PROTOCOL_VERSION, MODE_GUI, withPlayerToken(player, url)));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeVarInt(PROTOCOL_VERSION);
        buf.writeVarInt(MODE_GUI);
        buf.writeUtf(withPlayerToken(player, url), MAX_URL_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.OPEN_WEB_CHANNEL, buf);*/
        //? }
        // The context goes out after the open, not before it. Opening a gui builds a new
        // browser and clears the client's push cache, and the context (the entity, block or
        // item the page was opened from) lives in that
        // cache: sent first, it was wiped by the very screen it was meant for, and the page
        // received null. Packets on one connection keep their order, so this arrives after.
        sendEntityContext(player, contextJson);
    }

    public static void sendEntityContext(ServerPlayer player, String entityJson) {
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.WebviewEntityContextS2CPayload(entityJson));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(entityJson, WebviewPayloads.MAX_EVENT_DATA_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.ENTITY_CONTEXT_CHANNEL, buf);*/
        //? }
    }

    public static void clearEntityContext(ServerPlayer player) {
        sendEntityContext(player, "null");
    }

    public static void emitToPage(ServerPlayer player, String eventName, String jsonPayload) {
        String name = sanitizeStr(eventName, WebviewPayloads.MAX_EVENT_NAME_LENGTH);
        String data = (jsonPayload == null || jsonPayload.isBlank()) ? "null" : sanitizeStr(jsonPayload, WebviewPayloads.MAX_EVENT_DATA_LENGTH);
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.WebviewEmitS2CPayload(name, data));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(name, WebviewPayloads.MAX_EVENT_NAME_LENGTH);
        buf.writeUtf(data, WebviewPayloads.MAX_EVENT_DATA_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.EMIT_TO_PAGE_CHANNEL, buf);*/
        //? }
    }

    /**
     * The page the main-menu key opens, with the player's token like any other page. The client
     * opens it whenever the key is pressed, long after this, so {@link
     * land.webgui.server.MainMenuRenewal} sends it again, freshly signed, before the token runs out.
     */
    public static void sendMainMenuUrl(ServerPlayer player, String url) {
        String u = land.webgui.server.MainMenuRenewal.sent(player, url);
        String signed = u.isEmpty() ? "" : withPlayerToken(player, u);
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.WebUIMainMenuPayload(signed));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(signed, MAX_URL_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.MAIN_MENU_CHANNEL, buf);*/
        //? }
    }

    /**
     * Tells the client which page replaces the vanilla death screen, and — when the
     * player has just died — what killed them.
     *
     * The URL carries a per-player token like any other page the mod opens, so the
     * death page can verify who it is talking about.
     */
    public static void sendDeathScreen(ServerPlayer player, String url, String infoJson) {
        String u = (url == null || url.isBlank()) ? "" : withPlayerToken(player, url);
        String info = (infoJson == null || infoJson.isBlank()) ? "" : sanitizeStr(infoJson, WebviewPayloads.MAX_EVENT_DATA_LENGTH);
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.WebviewDeathS2CPayload(u, info));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(u, MAX_URL_LENGTH);
        buf.writeUtf(info, WebviewPayloads.MAX_EVENT_DATA_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.DEATH_SCREEN_CHANNEL, buf);*/
        //? }
    }

    /**
     * Tells the client which WebGUI the server runs. Silently skipped for a client that
     * has no such channel — that case is reported to the player as text instead.
     */
    public static void sendHello(ServerPlayer player) {
        //? if >=1.20.5 {
        if (!ServerPlayNetworking.canSend(player, WebviewPayloads.WebviewHelloS2CPayload.TYPE)) {
            return;
        }
        ServerPlayNetworking.send(player, new WebviewPayloads.WebviewHelloS2CPayload(PROTOCOL_VERSION, WebGUIVersion.current()));
        //? } else {
        /*if (!ServerPlayNetworking.canSend(player, WebviewPayloads.HELLO_CHANNEL)) {
            return;
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeVarInt(PROTOCOL_VERSION);
        buf.writeUtf(WebGUIVersion.current(), WebviewPayloads.MAX_VERSION_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.HELLO_CHANNEL, buf);*/
        //? }
    }

    /** Whether the player's client has WebGUI, and whether it is new enough to talk to us. */
    public static ClientKind clientKind(ServerPlayer player) {
        //? if >=1.20.5 {
        if (ServerPlayNetworking.canSend(player, WebviewPayloads.WebviewHelloS2CPayload.TYPE)) {
            return ClientKind.CURRENT;
        }
        // No handshake channel but the original one is there: WebGUI, just an older build.
        return ServerPlayNetworking.canSend(player, WebviewPayloads.OpenWebS2CPayload.TYPE)
                ? ClientKind.OUTDATED
                : ClientKind.ABSENT;
        //? } else {
        /*if (ServerPlayNetworking.canSend(player, WebviewPayloads.HELLO_CHANNEL)) {
            return ClientKind.CURRENT;
        }
        return ServerPlayNetworking.canSend(player, WebviewPayloads.OPEN_WEB_CHANNEL)
                ? ClientKind.OUTDATED
                : ClientKind.ABSENT;*/
        //? }
    }

    /** Tells the client which pages this server ships. Skipped when it ships none. */
    public static void sendAssetManifest(ServerPlayer player) {
        //? if >=1.20.5 {
        if (!land.webgui.server.WebviewAssets.enabled()
                || !ServerPlayNetworking.canSend(player, WebviewPayloads.WebviewAssetManifestS2CPayload.TYPE)) {
            return;
        }
        land.webgui.protocol.AssetStore store = land.webgui.server.WebviewAssets.store();
        ServerPlayNetworking.send(player,
                new WebviewPayloads.WebviewAssetManifestS2CPayload(store.revision(), store.toManifest()));
        //? } else {
        /*if (!land.webgui.server.WebviewAssets.enabled()
                || !ServerPlayNetworking.canSend(player, WebviewPayloads.ASSET_MANIFEST_CHANNEL)) {
            return;
        }
        land.webgui.protocol.AssetStore store = land.webgui.server.WebviewAssets.store();
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(store.revision(), WebviewPayloads.MAX_VERSION_LENGTH);
        buf.writeUtf(store.toManifest(), WebviewPayloads.MAX_MANIFEST_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.ASSET_MANIFEST_CHANNEL, buf);*/
        //? }
    }

    /**
     * Answers one asset request, in slices.
     *
     * Always answers, even with nothing: the client has a browser request parked on this,
     * and a page that hangs forever is far worse to diagnose than one that reports a
     * missing file.
     */
    public static void serveAsset(ServerPlayer player, String requested) {
        String path = land.webgui.protocol.AssetStore.normalizeRequest(requested);
        java.util.List<byte[]> chunks = land.webgui.server.WebviewAssets.chunksFor(
                player.getUUID(), player.getName().getString(), path);

        if (chunks.isEmpty()) {
            sendAssetChunk(player, path, 0, 0, new byte[0]);
            return;
        }
        for (int i = 0; i < chunks.size(); i++) {
            sendAssetChunk(player, path, i, chunks.size(), chunks.get(i));
        }
    }

    private static void sendAssetChunk(ServerPlayer player, String path, int index, int count, byte[] bytes) {
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.WebviewAssetChunkS2CPayload(path, index, count, bytes));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(path, WebviewPayloads.MAX_ASSET_PATH_LENGTH);
        buf.writeVarInt(index);
        buf.writeVarInt(count);
        buf.writeByteArray(bytes);
        ServerPlayNetworking.send(player, WebviewPayloads.ASSET_CHUNK_CHANNEL, buf);*/
        //? }
    }


    /**
     * Sends a player every client-side copy of a server setting.
     *
     * One place, called both when a player joins and when {@code /webgui reload} runs.
     * These values live on the client once pushed, and each one the reload path forgot to
     * re-send was a setting that silently did not apply until the player reconnected —
     * which is how an edited page kept showing its old self.
     */
    public static void sendConfigSnapshot(ServerPlayer player) {
        sendTrustedOrigins(player, WebviewServerConfig.trustedCommandOriginsJoined());
        // Before any page URL: a page pointed at webgui:/ cannot resolve anything until
        // the client knows what the server ships.
        sendAssetManifest(player);
        // Pushed ahead of the death itself: the client has to know whether to suppress
        // the vanilla screen the instant it is opened.
        sendDeathScreen(player, WebviewServerConfig.deathScreenUrl(), "");
        // Empty included, so clearing mainMenuUrl reaches a player who was given one.
        sendMainMenuUrl(player, WebviewServerConfig.mainMenuUrl());
        // The screens in the world, from scratch: on join, and after a reload.
        land.webgui.server.WorldScreenStore.sync(player);
    }

    public static void sendTrustedOrigins(ServerPlayer player, String origins) {
        String o = origins == null ? "" : origins;
        //? if >=1.20.5 {
        ServerPlayNetworking.send(player, new WebviewPayloads.WebviewTrustedOriginsS2CPayload(o));
        //? } else {
        /*FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(o, WebviewPayloads.MAX_EVENT_DATA_LENGTH);
        ServerPlayNetworking.send(player, WebviewPayloads.TRUSTED_ORIGINS_CHANNEL, buf);*/
        //? }
    }

    /** A page address as one player is sent it: placeholders filled in and their token added. */
    public static String withPlayerToken(ServerPlayer player, String url) {
        url = land.webgui.server.WebviewPlaceholderApi.expandUrl(player, url);
        if (!WebviewServerConfig.enableTokens()) {
            return sanitizeUrl(url);
        }
        String token = WebviewSignedToken.create(player);
        if (token.isEmpty()) {
            return sanitizeUrl(url);
        }
        String withParam = WebviewUrlBuilder.appendQueryParam(url == null ? "" : url, WebviewServerConfig.queryParamName(), token);
        return sanitizeUrl(withParam);
    }
    //? } else {
    /*public static void openGui(ServerPlayer player, String url) {
        clearEntityContext(player);
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.OpenWebS2CPayload(PROTOCOL_VERSION, MODE_GUI, withPlayerToken(player, url)));
    }

    public static void openHud(ServerPlayer player, String url) {
        clearEntityContext(player);
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.OpenWebS2CPayload(PROTOCOL_VERSION, MODE_HUD, withPlayerToken(player, url)));
    }

    // Whether the player's client can show named HUD layers: WebGUI 2.11.0 or newer.
    public static boolean supportsHudLayers(ServerPlayer player) {
        return player.connection.hasChannel(WebviewPayloads.HudLayerS2CPayload.TYPE);
    }

    private static void sendHudLayer(ServerPlayer player, String layer, String url, int z, String region) {
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.HudLayerS2CPayload(layer, url, z, region));
    }

    // A HUD with no token and no placeholders: an empty one, about:blank.
    private static void openHudUnsigned(ServerPlayer player, String url) {
        clearEntityContext(player);
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.OpenWebS2CPayload(PROTOCOL_VERSION, MODE_HUD, url));
    }

    public static void openGuiWithContext(ServerPlayer player, String url, String contextJson) {
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.OpenWebS2CPayload(PROTOCOL_VERSION, MODE_GUI, withPlayerToken(player, url)));
        // The context goes out after the open, not before it. Opening a gui builds a new
        // browser and clears the client's push cache, and the context (the entity, block or
        // item the page was opened from) lives in that
        // cache: sent first, it was wiped by the very screen it was meant for, and the page
        // received null. Packets on one connection keep their order, so this arrives after.
        sendEntityContext(player, contextJson);
    }

    public static void sendEntityContext(ServerPlayer player, String entityJson) {
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.WebviewEntityContextS2CPayload(entityJson));
    }

    public static void clearEntityContext(ServerPlayer player) {
        sendEntityContext(player, "null");
    }

    public static void emitToPage(ServerPlayer player, String eventName, String jsonPayload) {
        String name = sanitizeStr(eventName, WebviewPayloads.MAX_EVENT_NAME_LENGTH);
        String data = (jsonPayload == null || jsonPayload.isBlank()) ? "null" : sanitizeStr(jsonPayload, WebviewPayloads.MAX_EVENT_DATA_LENGTH);
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.WebviewEmitS2CPayload(name, data));
    }

    // With the player's token like any other page; MainMenuRenewal signs it again before it runs out.
    public static void sendMainMenuUrl(ServerPlayer player, String url) {
        String u = land.webgui.server.MainMenuRenewal.sent(player, url);
        String signed = u.isEmpty() ? "" : withPlayerToken(player, u);
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.WebUIMainMenuPayload(signed));
    }

    public static void sendDeathScreen(ServerPlayer player, String url, String infoJson) {
        String u = (url == null || url.isBlank()) ? "" : withPlayerToken(player, url);
        String info = (infoJson == null || infoJson.isBlank()) ? "" : sanitizeStr(infoJson, WebviewPayloads.MAX_EVENT_DATA_LENGTH);
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.WebviewDeathS2CPayload(u, info));
    }


    // Sends a player every client-side copy of a server setting.
    //
    // One place, called both when a player joins and when /webgui reload runs. These
    // values live on the client once pushed, and each one the reload path forgot to
    // re-send was a setting that silently did not apply until the player reconnected —
    // which is how an edited page kept showing its old self.
    //
    // Line comments, not a javadoc block: this whole branch is one commented-out region,
    // and a nested end-of-comment marker would close it early.
    public static void sendConfigSnapshot(ServerPlayer player) {
        sendTrustedOrigins(player, WebviewServerConfig.trustedCommandOriginsJoined());
        // Before any page URL: a page pointed at webgui:/ cannot resolve anything until
        // the client knows what the server ships.
        sendAssetManifest(player);
        // Pushed ahead of the death itself: the client has to know whether to suppress
        // the vanilla screen the instant it is opened.
        sendDeathScreen(player, WebviewServerConfig.deathScreenUrl(), "");
        // Empty included, so clearing mainMenuUrl reaches a player who was given one.
        sendMainMenuUrl(player, WebviewServerConfig.mainMenuUrl());
        // The screens in the world, from scratch: on join, and after a reload.
        land.webgui.server.WorldScreenStore.sync(player);
    }

    public static void sendTrustedOrigins(ServerPlayer player, String origins) {
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.WebviewTrustedOriginsS2CPayload(origins == null ? "" : origins));
    }

    // Tells the client which pages this server ships. Skipped when it ships none.
    public static void sendAssetManifest(ServerPlayer player) {
        if (!land.webgui.server.WebviewAssets.enabled()
                || !player.connection.hasChannel(WebviewPayloads.WebviewAssetManifestS2CPayload.TYPE)) {
            return;
        }
        land.webgui.protocol.AssetStore store = land.webgui.server.WebviewAssets.store();
        PacketDistributor.sendToPlayer(player,
                new WebviewPayloads.WebviewAssetManifestS2CPayload(store.revision(), store.toManifest()));
    }

    // Answers one asset request, in slices. Always answers, even with nothing: the client
    // has a browser request parked on this, and a page that hangs forever is far worse to
    // diagnose than one that reports a missing file.
    public static void serveAsset(ServerPlayer player, String requested) {
        String path = land.webgui.protocol.AssetStore.normalizeRequest(requested);
        java.util.List<byte[]> chunks = land.webgui.server.WebviewAssets.chunksFor(
                player.getUUID(), player.getName().getString(), path);

        if (chunks.isEmpty()) {
            PacketDistributor.sendToPlayer(player,
                    new WebviewPayloads.WebviewAssetChunkS2CPayload(path, 0, 0, new byte[0]));
            return;
        }
        for (int i = 0; i < chunks.size(); i++) {
            PacketDistributor.sendToPlayer(player,
                    new WebviewPayloads.WebviewAssetChunkS2CPayload(path, i, chunks.size(), chunks.get(i)));
        }
    }

    // Tells the client which WebGUI the server runs. Silently skipped for a client that
    // has no such channel — that case is reported to the player as text instead.
    public static void sendHello(ServerPlayer player) {
        if (!player.connection.hasChannel(WebviewPayloads.WebviewHelloS2CPayload.TYPE)) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new WebviewPayloads.WebviewHelloS2CPayload(PROTOCOL_VERSION, WebGUIVersion.current()));
    }

    // Whether the player's client has WebGUI, and whether it is new enough to talk to us.
    public static ClientKind clientKind(ServerPlayer player) {
        if (player.connection.hasChannel(WebviewPayloads.WebviewHelloS2CPayload.TYPE)) {
            return ClientKind.CURRENT;
        }
        // No handshake channel but the original one is there: WebGUI, just an older build.
        return player.connection.hasChannel(WebviewPayloads.OpenWebS2CPayload.TYPE)
                ? ClientKind.OUTDATED
                : ClientKind.ABSENT;
    }

    // A page address as one player is sent it: placeholders filled in and their token added.
    public static String withPlayerToken(ServerPlayer player, String url) {
        url = land.webgui.server.WebviewPlaceholderApi.expandUrl(player, url);
        if (!WebviewServerConfig.enableTokens()) {
            return sanitizeUrl(url);
        }
        String token = WebviewSignedToken.create(player);
        if (token.isEmpty()) {
            return sanitizeUrl(url);
        }
        String withParam = WebviewUrlBuilder.appendQueryParam(url == null ? "" : url, WebviewServerConfig.queryParamName(), token);
        return sanitizeUrl(withParam);
    }*/
    //? }

    /**
     * Opens {@code url} in a HUD layer, where it sits and stacks as {@code placement} says.
     *
     * <p>The main layer, at full screen and z 0, goes out as it always has, so every WebGUI client
     * shows it. Anything else needs a client with HUD layers; an older one still gets a main layer
     * opened over the whole screen, and nothing at all for a named one.
     *
     * @return false when the client cannot show it
     */
    public static boolean openHudLayer(ServerPlayer player, String layer, String url,
                                       land.webgui.protocol.HudPlacement placement) {
        boolean main = land.webgui.protocol.Protocol.MAIN_HUD_LAYER.equals(layer);
        boolean layers = supportsHudLayers(player);
        if (main && (!layers || (placement.full() && placement.z() == 0))) {
            if (clientKind(player) == ClientKind.ABSENT) {
                return false;
            }
            openHud(player, url);
            return true;
        }
        if (!layers) {
            return false;
        }
        clearEntityContext(player);
        sendHudLayer(player, layer, withPlayerToken(player, url), placement.z(), placement.region());
        return true;
    }

    /**
     * Closes a HUD layer. A client without HUD layers can only have its main layer emptied, which
     * it is, with a blank page.
     *
     * @return false when the client cannot have that layer
     */
    public static boolean closeHudLayer(ServerPlayer player, String layer) {
        if (supportsHudLayers(player)) {
            sendHudLayer(player, layer, "", 0, "");
            return true;
        }
        if (!land.webgui.protocol.Protocol.MAIN_HUD_LAYER.equals(layer) || clientKind(player) == ClientKind.ABSENT) {
            return false;
        }
        openHudUnsigned(player, "about:blank");
        return true;
    }

    private static String sanitizeUrl(String url) {
        if (url == null) {
            return "";
        }
        if (url.length() > MAX_URL_LENGTH) {
            return url.substring(0, MAX_URL_LENGTH);
        }
        return url;
    }

    private static String sanitizeStr(String s, int maxLen) {
        if (s == null) return "";
        return s.length() > maxLen ? s.substring(0, maxLen) : s;
    }
}
