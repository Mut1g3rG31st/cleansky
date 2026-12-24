package dev.cleansky.mixin;

import dev.cleansky.features.CustomSkin;
import dev.cleansky.features.ModelSpin;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Purely visual (user requests, not in the original), for your own model and swapped players ({@link dev.cleansky.features.camo.ModelSwap}): turns the renderer's copy of the angles
 * ({@link ModelSpin}) and uses the texture and arms of a chosen 3D model ({@link CustomSkin}). The real
 * player, hitbox and rotation packets are untouched; sends nothing.
 */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererSpinMixin {
    private static final String HAND = "renderHand";

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void cleanSky$spin(Avatar entity, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        dev.cleansky.features.camo.ModelSwap.mark((net.minecraft.world.entity.LivingEntity) entity, state);
        ModelSpin.apply(state);
    }

    @Inject(method = "getTextureLocation(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)Lnet/minecraft/resources/Identifier;",
            at = @At("HEAD"), cancellable = true)
    private void cleanSky$modelTexture(AvatarRenderState state, CallbackInfoReturnable<Identifier> cir) {
        CustomSkin.Model model = dev.cleansky.features.camo.ModelSwap.modelOf(state);
        if (model != null) {
            cir.setReturnValue(model.texture());
        }
    }

    /** First-person hands are always your own. */
    @ModifyVariable(method = HAND, at = @At("HEAD"), argsOnly = true)
    private Identifier cleanSky$handTexture(Identifier texture) {
        CustomSkin.Model model = CustomSkin.model();
        return model != null && model.leftArm() != null && model.rightArm() != null ? model.texture() : texture;
    }

    @ModifyVariable(method = HAND, at = @At("HEAD"), argsOnly = true)
    private ModelPart cleanSky$handModel(ModelPart arm) {
        CustomSkin.Model model = CustomSkin.model();
        if (model == null || model.leftArm() == null || model.rightArm() == null) {
            return arm;
        }
        PlayerModel vanilla = (PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
        return arm == vanilla.leftArm ? model.leftArm() : model.rightArm();
    }
}
