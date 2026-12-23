package dev.cleansky.mixin;

import dev.cleansky.features.camo.Emotes;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Purely visual (user request, not in the original): poses your own drawn model for {@link Emotes}. Sends nothing. */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelEmoteMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void cleanSky$emote(HumanoidRenderState state, CallbackInfo ci) {
        Emotes.pose((HumanoidModel<?>) (Object) this, state);
    }
}
