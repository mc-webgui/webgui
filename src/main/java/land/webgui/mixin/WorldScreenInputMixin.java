package land.webgui.mixin;

import land.webgui.screen.WorldScreens;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A click with the crosshair on a screen in the world clicks the page, and does nothing else:
 * no swing at whatever stands behind it, no block broken, no item used.
 */
@Mixin(Minecraft.class)
public abstract class WorldScreenInputMixin {

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void webgui$attackScreen(CallbackInfoReturnable<Boolean> cir) {
        if (WorldScreens.click()) {
            cir.setReturnValue(false);
        }
    }

    /** Holding the button down breaks blocks; not through a screen. */
    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void webgui$holdOnScreen(boolean attacking, CallbackInfo ci) {
        if (WorldScreens.pointingAtScreen()) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void webgui$useScreen(CallbackInfo ci) {
        if (WorldScreens.click()) {
            ci.cancel();
        }
    }
}
