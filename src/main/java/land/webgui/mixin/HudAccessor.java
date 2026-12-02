package land.webgui.mixin;

import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The title, subtitle and action bar the game is showing right now, for the client state a
 * page receives. The game keeps them in private fields and has no getter for any of them.
 *
 * <p>They live in Gui up to 26.1.2 and moved, with the rest of the in-game HUD, to Hud in 26.2.
 */
//? if >26.1.2 {
/*@Mixin(net.minecraft.client.gui.Hud.class)
*///? } else {
@Mixin(net.minecraft.client.gui.Gui.class)
//? }
public interface HudAccessor {

    @Accessor("title")
    Component webgui$title();

    @Accessor("subtitle")
    Component webgui$subtitle();

    /** Ticks left on screen; the game clears title and subtitle when it runs out. */
    @Accessor("titleTime")
    int webgui$titleTime();

    @Accessor("overlayMessageString")
    Component webgui$actionBar();

    /** Ticks left on screen; unlike the title, the text itself is not cleared. */
    @Accessor("overlayMessageTime")
    int webgui$actionBarTime();
}
