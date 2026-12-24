package dev.cleansky.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleansky.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purely visual (user request, not in the original): Hide own armor. Your own armor pieces are not drawn on your
 * player model (third person / inventory). Other players still see your armor; reads/sends nothing.
 */
@Mixin(HumanoidArmorLayer.class)
public abstract class HideArmorMixin {

    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
            at = @At("HEAD"), cancellable = true)
    private void cleanSky$hideOwnArmor(PoseStack pose, SubmitNodeCollector collector, int light, HumanoidRenderState state,
                                       float yRot, float xRot, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (Config.get().hideOwnArmor && mc.player != null
                && state instanceof AvatarRenderState avatar && avatar.id == mc.player.getId()) {
            ci.cancel();
        }
    }
}
