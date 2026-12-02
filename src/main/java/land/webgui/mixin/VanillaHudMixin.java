package land.webgui.mixin;

import land.webgui.WebVanillaHud;
import land.webgui.WebVanillaHud.Element;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Leaves out the vanilla HUD elements a page draws for itself; see {@link WebVanillaHud}.
 *
 * <p>Each element has a method of its own, cancelled at its head. The methods are called
 * render* up to 1.21.11 and extract* from 26.1, and live in Gui up to 26.1.2 and in Hud from
 * 26.2, where the game moved the in-game HUD. NeoForge draws health, armor, food and air as
 * layers of their own, so it is hooked there rather than at the vanilla method that draws
 * them all. The boss bars are in {@link BossBarHideMixin}.
 *
 * <p>On 1.20.1 the title and the action bar are drawn inline in Gui.render, with no method of
 * their own, so they are not hooked there.
 */
//? if >26.1.2 {
/*@Mixin(net.minecraft.client.gui.Hud.class)
*///? } else {
@Mixin(net.minecraft.client.gui.Gui.class)
//? }
public abstract class VanillaHudMixin {

    //? if >=26 {
    /*@Unique
    private static final String DRAW = "extract";
    *///? } else {
    @Unique
    private static final String DRAW = "render";
    //? }

    //? if >=1.21 {
    @Inject(method = DRAW + "ItemHotbar", at = @At("HEAD"), cancellable = true)
    //? } else {
    /*@Inject(method = "renderHotbar", at = @At("HEAD"), cancellable = true)
    *///? }
    private void webgui$hideHotbar(CallbackInfo ci) {
        hide(Element.HOTBAR, ci);
    }

    //? if fabric {
    @Inject(method = DRAW + "PlayerHealth", at = @At("HEAD"), cancellable = true)
    //? } else {
    /*@Inject(method = {DRAW + "HealthLevel", DRAW + "ArmorLevel", DRAW + "FoodLevel", DRAW + "AirLevel"},
            at = @At("HEAD"), cancellable = true, require = 4)
    *///? }
    private void webgui$hideHealth(CallbackInfo ci) {
        hide(Element.HEALTH, ci);
    }

    @Inject(method = DRAW + "Effects", at = @At("HEAD"), cancellable = true)
    private void webgui$hideEffects(CallbackInfo ci) {
        hide(Element.EFFECTS, ci);
    }

    @Inject(method = DRAW + "Crosshair", at = @At("HEAD"), cancellable = true)
    private void webgui$hideCrosshair(CallbackInfo ci) {
        hide(Element.CROSSHAIR, ci);
    }

    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void webgui$hideSidebar(CallbackInfo ci) {
        hide(Element.SIDEBAR, ci);
    }

    //? if >=1.21 {
    @Inject(method = DRAW + "Title", at = @At("HEAD"), cancellable = true)
    private void webgui$hideTitle(CallbackInfo ci) {
        hide(Element.TITLE, ci);
    }

    @Inject(method = DRAW + "OverlayMessage", at = @At("HEAD"), cancellable = true)
    private void webgui$hideActionBar(CallbackInfo ci) {
        hide(Element.ACTIONBAR, ci);
    }
    //? }

    @Unique
    private static void hide(Element element, CallbackInfo ci) {
        if (WebVanillaHud.hidden(element)) {
            ci.cancel();
        }
    }
}
