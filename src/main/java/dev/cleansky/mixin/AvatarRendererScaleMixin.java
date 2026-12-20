package dev.cleansky.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleansky.features.PlayerModelScale;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purely visual (user request, not in the original): after vanilla's own player scale, stretches only your
 * own player model by the Player Model settings ({@link PlayerModelScale}). Only changes the local pose
 * stack; hitbox, camera and server are untouched, other players see you normally. Reads/sends nothing.
 */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererScaleMixin {

    @Inject(method = "scale(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At("TAIL"))
    private void cleanSky$scaleOwnModel(AvatarRenderState state, PoseStack poseStack, CallbackInfo ci) {
        PlayerModelScale.apply(state.id, poseStack);
    }
}
