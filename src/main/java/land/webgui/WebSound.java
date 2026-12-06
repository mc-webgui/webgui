package land.webgui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
//? if >=1.21.5 {
import net.minecraft.resources.Identifier;
//? } else {
/*import net.minecraft.resources.ResourceLocation;
*///? }

/**
 * A game sound played for a page, such as {@code minecraft:ui.button.click}, so a page's
 * buttons can sound like the game's own.
 *
 * <p>Played the way the game plays its menu sounds: not positional, and under the Master
 * slider, so the player's volume settings apply, unlike an {@code <audio>} element. Any sound
 * the game knows works, including those a server resource pack adds.
 */
public final class WebSound {

    /** At most this many sounds from pages in {@link #WINDOW_MILLIS}; the rest are dropped. */
    private static final int PAGE_LIMIT = 20;
    private static final long WINDOW_MILLIS = 1_000;
    private static final Deque<Long> RECENT = new ArrayDeque<>();

    private WebSound() {
    }

    /**
     * Plays a sound described as {@code {id, volume?, pitch?}}. Volume is 0–1, 1 by default;
     * pitch is 0.5–2, 1 by default. An unknown id is ignored.
     *
     * <p>Must be called on the client thread.
     *
     * @return whether it was played
     */
    public static boolean play(JsonObject spec) {
        String id = text(spec, "id");
        if (id == null || id.isBlank()) {
            return false;
        }
        //? if >=1.21.5 {
        Identifier key = Identifier.tryParse(id);
        //? } else {
        /*ResourceLocation key = ResourceLocation.tryParse(id);
        *///? }
        Minecraft mc = Minecraft.getInstance();
        if (key == null || mc.getSoundManager().getSoundEvent(key) == null) {
            WebGUIMod.LOGGER.debug("webgui: unknown sound {}", id);
            return false;
        }
        if (!allow()) {
            WebGUIMod.LOGGER.debug("webgui: sound dropped, more than {} in {} ms", PAGE_LIMIT, WINDOW_MILLIS);
            return false;
        }
        float volume = number(spec, "volume", 1f, 0f, 1f);
        float pitch = number(spec, "pitch", 1f, 0.5f, 2f);
        //? if >26.3 {
        /*mc.getSoundManager().play(SimpleSoundInstance.forUI(
                net.minecraft.core.Holder.direct(SoundEvent.createVariableRangeEvent(key)), pitch, volume));
        *///? } else {
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(key), pitch, volume));
        //? }
        return true;
    }

    private static synchronized boolean allow() {
        long now = System.currentTimeMillis();
        while (!RECENT.isEmpty() && now - RECENT.peekFirst() > WINDOW_MILLIS) {
            RECENT.pollFirst();
        }
        if (RECENT.size() >= PAGE_LIMIT) {
            return false;
        }
        RECENT.addLast(now);
        return true;
    }

    private static String text(JsonObject spec, String key) {
        JsonElement value = spec.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
    }

    private static float number(JsonObject spec, String key, float fallback, float min, float max) {
        JsonElement value = spec.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            return fallback;
        }
        float f = value.getAsFloat();
        return Float.isFinite(f) ? Math.max(min, Math.min(max, f)) : fallback;
    }
}
