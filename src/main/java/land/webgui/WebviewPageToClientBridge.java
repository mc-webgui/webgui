package land.webgui;

import land.webgui.compat.Mc;
import land.webgui.browser.WebBrowser;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
//? if fabric {
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
//? } else {
/*import net.minecraft.client.Minecraft;
//? if >=1.21.5 {
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
//? } else {
import net.neoforged.neoforge.network.PacketDistributor;
//? }*/
//? }
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefMessageRouter;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefMessageRouterHandlerAdapter;

// Built-in channels: "close" — closes active GUI/HUD; "log" — logs to console;
// "toast" and "sound" — a toast or a game sound, both rate limited;
// "command" — runs a command as the player, only from a trusted origin (see WebGUITrustedOrigins).
// Other channels are forwarded to the server as page events.
public final class WebviewPageToClientBridge {
    private WebviewPageToClientBridge() {}

    public static void register() {
        CefMessageRouter router = CefMessageRouter.create();
        router.addHandler(new CefMessageRouterHandlerAdapter() {
            @Override
            public boolean onQuery(CefBrowser browser, CefFrame frame, long queryId,
                                   String request, boolean persistent, CefQueryCallback callback) {
                try {
                    String screen = browser != null
                            ? land.webgui.screen.WorldScreens.screenOfNative(browser.getIdentifier()) : null;
                    if (screen != null) {
                        dispatchFromScreen(screen, request, callback);
                    } else {
                        dispatch(browser != null ? browser.getIdentifier() : -1, frame, request, callback);
                    }
                } catch (Throwable t) {
                    WebGUIMod.LOGGER.warn("[webgui page→game] handler error", t);
                    callback.failure(-1, t.getMessage() != null ? t.getMessage() : "error");
                }
                return true;
            }
        }, true);
        // Additive, unlike the display and load handlers: java-cef keeps a list of routers,
        // so this one sits beside the engine's own plumbing rather than on top of it.
        WebBrowser.client().addMessageRouter(router);
    }

    private static void dispatch(int browserId, CefFrame frame, String request, CefQueryCallback callback) {
        if (request == null || request.isBlank()) {
            callback.failure(-2, "empty request");
            return;
        }

        JsonObject obj = tryParseObject(request);

        if (obj == null) {
            WebGUIMod.LOGGER.debug("[webgui page→game] {}", request);
            callback.success("{\"ok\":true}");
            return;
        }

        String channel = obj.has("channel") && !obj.get("channel").isJsonNull()
                ? obj.get("channel").getAsString()
                : "message";

        switch (channel) {
            case "log" -> {
                String level = obj.has("level") ? obj.get("level").getAsString() : "info";
                String msg   = obj.has("message") ? obj.get("message").getAsString() : request;
                log(level, msg);
            }
            // A toast belongs to the game, not to the page, so it never reaches the server
            // and outlives the page that asked for it. Rate limited in WebToast.
            case "toast" -> {
                final JsonObject spec = obj;
                Minecraft.getInstance().execute(() -> WebToast.show(spec, true));
            }
            // Played by the game under the player's own volume settings; never reaches the
            // server. Rate limited in WebSound.
            case "sound" -> {
                final JsonObject spec = obj;
                Minecraft.getInstance().execute(() -> WebSound.play(spec));
            }
            // The vanilla HUD elements this page draws for itself. Only ever hides parts of
            // the player's own screen, and only while this page is on it; see WebVanillaHud.
            // Which page asked is told by its browser, not by what the page says it is.
            case "vanilla" -> {
                var names = obj.has("hide") && obj.get("hide").isJsonArray() ? obj.getAsJsonArray("hide") : null;
                Minecraft.getInstance().execute(() -> WebVanillaHud.set(browserId, names));
            }
            // Spoken as the player, so only from where commands are allowed from too.
            case "chat" -> {
                if (frame == null || !frame.isMain() || !WebGUITrustedOrigins.isTrusted(frame.getURL())) {
                    WebGUIMod.LOGGER.warn("[webgui] blocked chat from untrusted origin: {}",
                            frame != null ? frame.getURL() : "?");
                    callback.failure(-4, "untrusted origin");
                    return;
                }
                String message = obj.has("message") && !obj.get("message").isJsonNull()
                        ? obj.get("message").getAsString() : null;
                String refused = WebviewChatBridge.send(message);
                if (refused != null) {
                    callback.failure(-6, refused);
                    return;
                }
            }
            // Keys the HUD page listens for while it does not have the keyboard. Answered
            // here, with whether the key was taken, rather than forwarded anywhere.
            case "hotkey" -> {
                String op = string(obj, "op");
                String id = string(obj, "id");
                if ("unregister".equals(op)) {
                    PageHotkeys.unregister(browserId, id);
                    callback.success("true");
                } else {
                    String refused = PageHotkeys.register(browserId, id, string(obj, "key"));
                    if (refused != null) {
                        WebGUIMod.LOGGER.debug("[webgui] hotkey {} refused: {}", id, refused);
                    }
                    callback.success(refused == null ? "true" : "false");
                }
                return;
            }
            // Closes the page that asked: a HUD layer closes itself and leaves a full-screen
            // page, or the other layers, where they are.
            case "close" -> {
                Minecraft mc = Minecraft.getInstance();
                mc.execute(() -> {
                    HudLayers.Layer layer = HudLayers.byNativeId(browserId);
                    WebBrowser hud = WebSession.hudBrowser();
                    if (layer != null) {
                        HudLayers.close(layer.name);
                    } else if (hud != null && hud.nativeId() == browserId) {
                        if (WebHudOverlay.isHudVisible()) {
                            WebHudOverlay.closeHud(mc);
                        }
                    } else if (Mc.screen(mc) instanceof WebViewScreen) {
                        Mc.screen(mc).onClose();
                    }
                });
            }
            // Replacing the death screen takes away the vanilla Respawn button, so
            // the page has to be able to press it. Only honoured while our screen is
            // actually standing in for the death screen — otherwise any page could
            // respawn a living player.
            // Replacing the death screen takes away the vanilla Respawn button, so
            // the page has to be able to press it. Only honoured while our screen is
            // actually standing in for the death screen — otherwise any page could
            // respawn a living player.
            case "respawn" -> {
                Minecraft mc = Minecraft.getInstance();
                mc.execute(() -> {
                    if (!WebGUIDeathScreen.active() || mc.player == null) {
                        return;
                    }
                    WebGUIDeathScreen.setActive(false);
                    // Respawn first, and never clear the screen ourselves. The
                    // client still counts as dead until the server answers, so
                    // setScreen(null) makes vanilla reopen the death screen right
                    // away — which this very interceptor then replaces with a
                    // second browser nothing closes. Vanilla closes the screen on
                    // its own once the respawn lands.
                    mc.player.respawn();
                    // Only the death page goes. dispose() closed the parked HUD with it,
                    // so a player who respawned from a web death page had no overlay
                    // until they rejoined.
                    WebSession.closeGuiAndRestoreHud();
                    WebHudOverlay.onGuiClosed(mc);
                });
            }
            case "command" -> {
                String cmd = obj.has("command") && !obj.get("command").isJsonNull()
                        ? obj.get("command").getAsString() : null;
                if (cmd == null || cmd.isBlank()) {
                    callback.failure(-3, "empty command");
                    return;
                }
                // Only the main frame of a server-declared trusted origin may run commands.
                if (frame == null || !frame.isMain() || !WebGUITrustedOrigins.isTrusted(frame.getURL())) {
                    WebGUIMod.LOGGER.warn("[webgui] blocked command from untrusted origin: {}",
                            frame != null ? frame.getURL() : "?");
                    callback.failure(-4, "untrusted origin");
                    return;
                }
                String raw = cmd.startsWith("/") ? cmd.substring(1) : cmd;
                if (raw.length() > WebviewPayloads.MAX_EVENT_DATA_LENGTH) {
                    callback.failure(-5, "command too long");
                    return;
                }
                Minecraft mc = Minecraft.getInstance();
                mc.execute(() -> {
                    if (mc.player != null && mc.getConnection() != null) {
                        mc.player.connection.sendCommand(raw);
                    }
                });
            }
            default -> {
                if (request.length() > WebviewPayloads.MAX_EVENT_DATA_LENGTH) {
                    WebGUIMod.LOGGER.warn("[webgui page→game] [{}] payload too large ({} bytes), dropping", channel, request.length());
                    break;
                }
                Minecraft mc = Minecraft.getInstance();
                if (mc.getConnection() != null) {
                    String ch  = channel;
                    String pay = request;
                    mc.execute(() -> sendToServer(ch, pay));
                } else {
                    WebGUIMod.LOGGER.debug("[webgui page→game] [{}] {}", channel, request);
                }
            }
        }

        callback.success("{\"ok\":true}");
    }

    /**
     * A message from a page on a screen in the world.
     *
     * <p>Such a page is something the player walked past, not something they opened, so it
     * gets far less than a page they are looking at: it may log, play a sound while the player
     * stands near it, and send events to the server — marked with the screen they came from,
     * so the server knows which of its screens was used. Closing screens, hiding the HUD,
     * toasts, chat and commands all act on the player's own screen and are refused.
     */
    private static void dispatchFromScreen(String screen, String request, CefQueryCallback callback) {
        JsonObject obj = tryParseObject(request);
        if (obj == null) {
            callback.success("{\"ok\":true}");
            return;
        }
        String channel = obj.has("channel") && !obj.get("channel").isJsonNull()
                ? obj.get("channel").getAsString() : "message";
        Minecraft mc = Minecraft.getInstance();
        switch (channel) {
            case "log" -> {
                String level = obj.has("level") ? obj.get("level").getAsString() : "info";
                String msg   = obj.has("message") ? obj.get("message").getAsString() : request;
                log(level, "[screen " + screen + "] " + msg);
            }
            case "sound" -> mc.execute(() -> {
                if (land.webgui.screen.WorldScreens.distanceTo(screen) <= SCREEN_SOUND_RANGE) {
                    WebSound.play(obj);
                }
            });
            case "close", "toast", "vanilla", "chat", "command", "respawn" -> {
                callback.failure(-7, "not available to a page on a screen in the world");
                return;
            }
            // Only the HUD page gets keys; a screen's registerHotkey resolves to false.
            case "hotkey" -> {
                callback.success("false");
                return;
            }
            default -> {
                // Set here, whatever the page put there: the server must be able to trust it.
                obj.addProperty("screen", screen);
                String payload = obj.toString();
                if (payload.length() > WebviewPayloads.MAX_EVENT_DATA_LENGTH) {
                    callback.failure(-5, "payload too large");
                    return;
                }
                if (mc.getConnection() != null) {
                    mc.execute(() -> sendToServer(channel, payload));
                }
            }
        }
        callback.success("{\"ok\":true}");
    }

    /** How near a screen the player must be to hear the sounds its page plays. */
    private static final double SCREEN_SOUND_RANGE = 16;

    private static String string(JsonObject obj, String name) {
        var value = obj.get(name);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
    }

    private static JsonObject tryParseObject(String text) {
        try {
            JsonElement el = JsonParser.parseString(text);
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (JsonSyntaxException e) {
            return null;
        }
    }

    /** A page event, to the server; call on the client thread. */
    public static void sendToServer(String channel, String jsonPayload) {
        //? if fabric {
        //? if >=1.20.5 {
        if (ClientPlayNetworking.canSend(WebviewPayloads.WebviewPageEventC2SPayload.TYPE)) {
            ClientPlayNetworking.send(new WebviewPayloads.WebviewPageEventC2SPayload(channel, jsonPayload));
        }
        //? } else {
        /*net.minecraft.network.FriendlyByteBuf buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
        buf.writeUtf(channel, WebviewPayloads.MAX_EVENT_NAME_LENGTH);
        buf.writeUtf(jsonPayload, WebviewPayloads.MAX_EVENT_DATA_LENGTH);
        ClientPlayNetworking.send(WebviewPayloads.PAGE_EVENT_CHANNEL, buf);*/
        //? }
        //? } else {
        /*//? if >=1.21.5 {
        ClientPacketDistributor.sendToServer(new WebviewPayloads.WebviewPageEventC2SPayload(channel, jsonPayload));
        //? } else {
        PacketDistributor.sendToServer(new WebviewPayloads.WebviewPageEventC2SPayload(channel, jsonPayload));
        //? }*/
        //? }
    }

    private static void log(String level, String msg) {
        String line = "[webgui page→game] " + msg;
        switch (level.toLowerCase()) {
            case "warn", "warning" -> WebGUIMod.LOGGER.warn(line);
            case "error"           -> WebGUIMod.LOGGER.error(line);
            case "debug"           -> WebGUIMod.LOGGER.debug(line);
            default                -> WebGUIMod.LOGGER.info(line);
        }
    }
}
