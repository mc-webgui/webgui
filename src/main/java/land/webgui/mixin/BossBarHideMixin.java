package land.webgui.mixin;

import land.webgui.WebVanillaHud;
import net.minecraft.client.gui.components.BossHealthOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Leaves out the vanilla boss bars when a page draws its own; see {@link WebVanillaHud}.
 *
 * <p>Hooked on the overlay itself rather than on the HUD, which on some versions draws it
 * from a lambda with no method of its own.
 */
@Mixin(BossHealthOverlay.class)
public abstract class BossBarHideMixin {

    //? if >=26 {
    /*@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    *///? } else {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    //? }
    private void webgui$hideBossBars(CallbackInfo ci) {
        if (WebVanillaHud.hidden(WebVanillaHud.Element.BOSSBAR)) {
            ci.cancel();
        }
    }
}
