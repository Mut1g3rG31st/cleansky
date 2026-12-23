package dev.cleansky.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleansky.Config;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purely visual (user request, not in the original): No Hurt Cam and No View Bobbing. Skips the camera/hand tilt
 * when taking damage (and the tilt while dead, which the game does in the same method) and the sway while walking.
 * Only the local camera; reads/sends nothing.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererBobMixin {

    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void cleanSky$noHurtCam(CameraRenderState camera, PoseStack pose, CallbackInfo ci) {
        if (Config.get().noHurtCam) {
            ci.cancel();
        }
    }

    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void cleanSky$noViewBobbing(CameraRenderState camera, PoseStack pose, CallbackInfo ci) {
        if (Config.get().noViewBobbing) {
            ci.cancel();
        }
    }
}
