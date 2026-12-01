package land.webgui;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
//? if >=1.20.5 {
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.network.chat.ComponentSerialization;
//? }

/**
 * The chat, for pages: what arrives, as {@code webgui:chat} events, and what a page sends.
 *
 * <p>Both directions are limited to pages from a trusted origin, the list the server keeps for
 * {@code runCommand}. Chat is the player's conversation, private messages included; a page
 * from just anywhere has no business reading it, nor speaking in the player's name.
 */
public final class WebviewChatBridge {

    /** The event a page listens for. */
    static final String EVENT = "chat";
    /** What the server accepts in one chat message. */
    static final int MAX_MESSAGE = 256;

    /** At most this many messages from pages in {@link #WINDOW_MILLIS}; servers kick for less. */
    private static final int SEND_LIMIT = 5;
    private static final long WINDOW_MILLIS = 10_000;
    private static final Deque<Long> SENT = new ArrayDeque<>();

    private WebviewChatBridge() {}

    /**
     * Something arrived in the chat. Called on the client thread, by each loader's event.
     *
     * @param type   {@code chat} for a player's message, {@code system} for the server's
     * @param sender the player who sent it, or null for a system message
     */
    public static void onMessage(Component message, String type, UUID sender, String senderName) {
        if (message == null) {
            return;
        }
        JsonObject detail = new JsonObject();
        detail.addProperty("text", message.getString());
        detail.add("json", toJson(message));
        detail.addProperty("type", type);
        if (sender != null && !sender.equals(new UUID(0L, 0L))) {
            JsonObject from = new JsonObject();
            from.addProperty("uuid", sender.toString());
            if (senderName != null) {
                from.addProperty("name", senderName);
            }
            detail.add("sender", from);
        }
        WebviewClientEmit.dispatchToTrusted(EVENT, detail.toString());
    }

    /**
     * Sends a chat message as the player, for a page.
     *
     * @return null when sent, otherwise why not
     */
    static String send(String message) {
        if (message == null || message.isBlank()) {
            return "empty message";
        }
        // Commands have their own way in, with their own check; this is not a second one.
        if (message.startsWith("/")) {
            return "commands go through runCommand";
        }
        if (message.length() > MAX_MESSAGE) {
            return "longer than " + MAX_MESSAGE + " characters";
        }
        if (!allowSend()) {
            return "more than " + SEND_LIMIT + " messages in " + (WINDOW_MILLIS / 1000) + " seconds";
        }
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            // Through the ordinary path, so it is signed like a message the player typed.
            if (mc.player != null && mc.getConnection() != null) {
                mc.getConnection().sendChat(message);
            }
        });
        return null;
    }

    private static synchronized boolean allowSend() {
        long now = System.currentTimeMillis();
        while (!SENT.isEmpty() && now - SENT.peekFirst() > WINDOW_MILLIS) {
            SENT.pollFirst();
        }
        if (SENT.size() >= SEND_LIMIT) {
            return false;
        }
        SENT.addLast(now);
        return true;
    }

    /** The message as the game's own JSON text format, so a page can keep its colours. */
    static JsonElement toJson(Component message) {
        try {
            //? if >=1.20.5 {
            var level = Minecraft.getInstance().level;
            DynamicOps<JsonElement> ops = level != null
                    ? level.registryAccess().createSerializationContext(JsonOps.INSTANCE)
                    : JsonOps.INSTANCE;
            return ComponentSerialization.CODEC.encodeStart(ops, message).result().orElse(JsonNull.INSTANCE);
            //? } else {
            /*return Component.Serializer.toJsonTree(message);
            *///? }
        } catch (RuntimeException e) {
            // A component some mod built in a shape the codec refuses: the text still arrives.
            return JsonNull.INSTANCE;
        }
    }
}
