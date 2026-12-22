package dev.cleansky.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleansky.Config;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purely visual (user request, not in the original): Held item position and size.
 * <ul>
 *   <li>Position: at the start of the hand, the whole hand (with or without item, incl. swing and walk bob)
 *       is moved by the X/Y/Z offsets of the "Held Item" settings (X mirrored for the left hand).</li>
 *   <li>Size: applied right before the item itself is drawn, so it scales around the grip. Position, swing
 *       and bobbing keep their normal size and don't drift when the size changes.</li>
 * </ul>
 * Only the local pose stack of the first-person view; reads/sends nothing.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {

    @Inject(method = "submitArmWithItem", at = @At("HEAD"))
    private void cleanSky$pushOffset(AbstractClientPlayer player, float frameInterp, float xRot, InteractionHand hand,
                                     float swing, ItemStack stack, float equip, PoseStack pose,
                                     SubmitNodeCollector collector, int light, CallbackInfo ci) {
        pose.pushPose();
        Config c = Config.get();
        if (!c.heldItemCustom) {
            return;
        }
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        float side = arm == HumanoidArm.RIGHT ? 1F : -1F;
        pose.translate(side * c.heldItemX / 100F, c.heldItemY / 100F, c.heldItemZ / 100F);
    }

    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
    private void cleanSky$scaleItem(AbstractClientPlayer player, float frameInterp, float xRot, InteractionHand hand,
                                    float swing, ItemStack stack, float equip, PoseStack pose,
                                    SubmitNodeCollector collector, int light, CallbackInfo ci) {
        Config c = Config.get();
        if (c.heldItemCustom && c.heldItemScale != 100) {
            float s = Math.max(10, c.heldItemScale) / 100F;
            pose.scale(s, s, s);
        }
    }

    @Inject(method = "submitArmWithItem", at = @At("RETURN"))
    private void cleanSky$popOffset(AbstractClientPlayer player, float frameInterp, float xRot, InteractionHand hand,
                                    float swing, ItemStack stack, float equip, PoseStack pose,
                                    SubmitNodeCollector collector, int light, CallbackInfo ci) {
        pose.popPose();
    }
}
