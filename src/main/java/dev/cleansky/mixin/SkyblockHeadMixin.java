package dev.cleansky.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cleansky.features.skyblockpack.SkyblockPack;
import net.minecraft.client.renderer.special.PlayerHeadSpecialRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Skyblock Pack Disabler: gives replaced SkyBlock heads their old skin texture (visual only). */
@Mixin(PlayerHeadSpecialRenderer.class)
public abstract class SkyblockHeadMixin {
    @ModifyExpressionValue(method = "extractArgument(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/client/renderer/PlayerSkinRenderCache$RenderInfo;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
    private Object cleansky$profile(Object original, @Local(argsOnly = true) ItemStack stack) {
        return SkyblockPack.profile(original, stack);
    }
}
