package dev.cleansky.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleansky.features.CustomSkin;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purely visual (user request, not in the original): while your own player is drawn, the renderer uses the chosen 3D model
 * ({@link CustomSkin}) instead of the vanilla one, then gets its own back. Reads only the entity id, sends nothing.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererModelMixin {
    @Shadow
    protected EntityModel<?> model;
    @Unique
    private EntityModel<?> cleanSky$vanilla;

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"))
    private void cleanSky$useModel(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera,
                                   CallbackInfo ci) {
        CustomSkin.Model custom = state instanceof AvatarRenderState avatar ? CustomSkin.modelFor(avatar.id) : null;
        if (custom != null) {
            cleanSky$vanilla = model;
            model = custom.player();
        }
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("RETURN"))
    private void cleanSky$giveBack(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera,
                                   CallbackInfo ci) {
        if (cleanSky$vanilla != null) {
            model = cleanSky$vanilla;
            cleanSky$vanilla = null;
        }
    }
}
