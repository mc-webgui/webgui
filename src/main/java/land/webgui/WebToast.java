package land.webgui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
//? if >=26 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
*///? } else if >=1.21.5 {
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
//? } else {
/*import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.resources.ResourceLocation;
*///? }

/**
 * A toast in the corner of the screen, the way the game announces an advancement: the same
 * frame, an item for an icon, a title and a line below it.
 *
 * <p>Shown from a page with {@code webgui.showToast(...)}, or by the server with
 * {@code WebviewApi.showToast} and {@code /webgui toast}. It belongs to the game rather than
 * to a page, so it stays up after the page that asked for it has closed — which is the point:
 * a shop closes on a purchase and the toast confirms it.
 */
public final class WebToast implements Toast {

    /** As long as the game shows an advancement. */
    static final long DEFAULT_MILLIS = 5_000;
    /** Long enough for anything worth a toast; a page must not pin one to the screen. */
    static final long MAX_MILLIS = 30_000;
    static final int MAX_TEXT = 256;

    /** At most this many toasts from pages in {@link #WINDOW_MILLIS}; the rest are dropped. */
    private static final int PAGE_LIMIT = 5;
    private static final long WINDOW_MILLIS = 10_000;
    private static final Deque<Long> RECENT = new ArrayDeque<>();

    private static final int TITLE_COLOR = 0xFFFFFF00;
    private static final int TEXT_COLOR = 0xFFFFFFFF;

    //? if >=1.21.5 {
    private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("toast/advancement");
    //? } else if >=1.20.2 {
    /*private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("toast/advancement");
    *///? }

    private final Component title;
    private final Component description;
    private final ItemStack icon;
    private final long millis;
    //? if >=1.21.5 {
    private Visibility wanted = Visibility.SHOW;
    //? }

    private WebToast(Component title, Component description, ItemStack icon, long millis) {
        this.title = title;
        this.description = description;
        this.icon = icon;
        this.millis = millis;
    }

    /**
     * Shows a toast described as {@code {title, description?, icon?, duration?}}.
     *
     * <p>Must be called on the client thread.
     *
     * @param fromPage whether a page asked for it, which is rate limited; the server is not
     * @return whether it was shown
     */
    public static boolean show(JsonObject spec, boolean fromPage) {
        String title = text(spec, "title");
        if (title == null || title.isBlank()) {
            return false;
        }
        if (fromPage && !allowFromPage()) {
            WebGUIMod.LOGGER.debug("webgui: toast dropped, more than {} in {} ms", PAGE_LIMIT, WINDOW_MILLIS);
            return false;
        }
        String description = text(spec, "description");
        long millis = DEFAULT_MILLIS;
        if (spec.has("duration") && spec.get("duration").isJsonPrimitive()) {
            try {
                millis = Math.max(1_000, Math.min(MAX_MILLIS, spec.get("duration").getAsLong()));
            } catch (NumberFormatException ignored) {
                // Not a number: the default will do.
            }
        }
        WebToast toast = new WebToast(
                Component.literal(title),
                description == null || description.isBlank() ? null : Component.literal(description),
                item(text(spec, "icon")),
                millis);
        Minecraft mc = Minecraft.getInstance();
        // 26.2 moved the toast manager from Minecraft into Gui.
        //? if >26.1.2 {
        /*mc.gui.toastManager().addToast(toast);
        *///? } else if >=1.21.5 {
        mc.getToastManager().addToast(toast);
        //? } else {
        /*mc.getToasts().addToast(toast);
        *///? }
        return true;
    }

    private static synchronized boolean allowFromPage() {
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
        if (value == null || !value.isJsonPrimitive()) {
            return null;
        }
        String s = value.getAsString();
        return s.length() > MAX_TEXT ? s.substring(0, MAX_TEXT) : s;
    }

    /** The item named by a registry id such as {@code minecraft:diamond}, or nothing. */
    private static ItemStack item(String id) {
        if (id == null || id.isBlank()) {
            return ItemStack.EMPTY;
        }
        //? if >=1.21.5 {
        Identifier key = Identifier.tryParse(id);
        //? } else {
        /*ResourceLocation key = ResourceLocation.tryParse(id);
        *///? }
        if (key == null) {
            return ItemStack.EMPTY;
        }
        return BuiltInRegistries.ITEM.getOptional(key).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    // --- layout, shared by every version ------------------------------------------------------

    private int textX() {
        return icon.isEmpty() ? 8 : 30;
    }

    private FormattedCharSequence line(Font font, Component component) {
        var lines = font.split(component, width() - textX() - 6);
        return lines.isEmpty() ? FormattedCharSequence.EMPTY : lines.get(0);
    }

    private int titleY() {
        return description == null ? 12 : 7;
    }

    // --- drawing, which every version does differently ----------------------------------------

    //? if >=26 {
    /*@Override
    public Visibility getWantedVisibility() {
        return wanted;
    }

    @Override
    public void update(ToastManager manager, long visibleMillis) {
        wanted = visibleMillis >= millis ? Visibility.HIDE : Visibility.SHOW;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long visibleMillis) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND, 0, 0, width(), height());
        graphics.text(font, line(font, title), textX(), titleY(), TITLE_COLOR, false);
        if (description != null) {
            graphics.text(font, line(font, description), textX(), 18, TEXT_COLOR, false);
        }
        if (!icon.isEmpty()) {
            graphics.fakeItem(icon, 8, 8);
        }
    }
    *///? } else if >=1.21.5 {
    @Override
    public Visibility getWantedVisibility() {
        return wanted;
    }

    @Override
    public void update(ToastManager manager, long visibleMillis) {
        wanted = visibleMillis >= millis ? Visibility.HIDE : Visibility.SHOW;
    }

    @Override
    public void render(GuiGraphics graphics, Font font, long visibleMillis) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND, 0, 0, width(), height());
        graphics.drawString(font, line(font, title), textX(), titleY(), TITLE_COLOR, false);
        if (description != null) {
            graphics.drawString(font, line(font, description), textX(), 18, TEXT_COLOR, false);
        }
        if (!icon.isEmpty()) {
            graphics.renderFakeItem(icon, 8, 8);
        }
    }
    //? } else {
    /*@Override
    public Visibility render(GuiGraphics graphics, ToastComponent toasts, long visibleMillis) {
        Font font = toasts.getMinecraft().font;
        //? if >=1.20.2 {
        graphics.blitSprite(BACKGROUND, 0, 0, width(), height());
        //? } else {
        graphics.blit(TEXTURE, 0, 0, 0, 0, width(), height());
        //? }
        graphics.drawString(font, line(font, title), textX(), titleY(), TITLE_COLOR, false);
        if (description != null) {
            graphics.drawString(font, line(font, description), textX(), 18, TEXT_COLOR, false);
        }
        if (!icon.isEmpty()) {
            graphics.renderFakeItem(icon, 8, 8);
        }
        return visibleMillis >= millis ? Visibility.HIDE : Visibility.SHOW;
    }
    *///? }
}
