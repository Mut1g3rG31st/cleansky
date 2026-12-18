package dev.cleansky.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cleansky.features.skyblockpack.SkyblockPack;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Skyblock Pack Disabler: swaps hypixel_skyblock item models for the old vanilla ones (visual only). */
@Mixin(ItemModelResolver.class)
public abstract class SkyblockItemModelMixin {
    @ModifyExpressionValue(method = {"appendItemLayers", "shouldPlaySwapAnimation", "swapAnimationScale"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
    private Object cleansky$model(Object original, @Local(argsOnly = true) ItemStack stack) {
        return SkyblockPack.model(original, stack);
    }
}
