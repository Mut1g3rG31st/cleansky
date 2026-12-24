package dev.cleansky.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleansky.features.CustomSkin;
import dev.cleansky.features.camo.ModelSwap;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purely visual (user request, not in the original): while your own player is drawn, the renderer uses the chosen 3D model
 * ({@link CustomSkin}) instead of the vanilla one, then gets its own back. Swapped mobs and pets ({@link ModelSwap})
 * are drawn as the model instead of their own renderer. Only reads, sends nothing.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererModelMixin<T extends LivingEntity, S extends LivingEntityRenderState> extends EntityRenderer<T, S> {
    private LivingEntityRendererModelMixin(EntityRendererProvider.Context context) {
        super(context);
    }

    @Shadow
    protected EntityModel<?> model;
    @Unique
    private EntityModel<?> cleanSky$vanilla;

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"), cancellable = true)
    private void cleanSky$useModel(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera,
                                   CallbackInfo ci) {
        CustomSkin.Model custom = ModelSwap.modelOf(state);
        if (custom != null && !(state instanceof AvatarRenderState)) {
            ModelSwap.draw(custom, state, pose, collector);
            @SuppressWarnings("unchecked")
            S own = (S) state;
            submitNameDisplay(own, pose, collector, camera);
            ci.cancel();
        } else if (custom != null) {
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

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"))
    private void cleanSky$markSwap(LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo ci) {
        if (!(state instanceof AvatarRenderState)) {
            ModelSwap.mark(entity, state);
        }
    }
}
