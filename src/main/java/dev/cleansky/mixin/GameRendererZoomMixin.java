package dev.cleansky.mixin;

import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Purely visual (user request, not in the original): Zoom. While the "Zoom" key is held (C by default, like
 * OptiFine) the field of view is divided by the zoom factor. Only the local camera; reads/sends nothing.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererZoomMixin {

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void cleanSky$zoom(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (KeyBinds.ZOOM.isDown() && Minecraft.getInstance().gui.screen() == null) {
            cir.setReturnValue(cir.getReturnValue() / Math.max(1, Config.get().zoomFactor));
        }
    }
}
