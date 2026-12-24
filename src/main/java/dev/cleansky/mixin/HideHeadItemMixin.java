package dev.cleansky.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleansky.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purely visual (user request, not in the original): part of Hide own armor. SkyBlock helmets are often heads,
 * which the game draws with the head layer instead of the armor layer; those are hidden too, only on you.
 */
@Mixin(CustomHeadLayer.class)
public abstract class HideHeadItemMixin {

    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;FF)V",
            at = @At("HEAD"), cancellable = true)
    private void cleanSky$hideOwnHead(PoseStack pose, SubmitNodeCollector collector, int light, LivingEntityRenderState state,
                                      float yRot, float xRot, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (Config.get().hideOwnArmor && mc.player != null
                && state instanceof AvatarRenderState avatar && avatar.id == mc.player.getId()) {
            ci.cancel();
        }
    }
}
