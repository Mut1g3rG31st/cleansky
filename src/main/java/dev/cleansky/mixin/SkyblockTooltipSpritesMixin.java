package dev.cleansky.mixin;

import dev.cleansky.features.skyblockpack.SkyblockPack;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skyblock Pack "Use Minecraft Tooltip": the pack also re-textures the default tooltip sprites, so
 * while it is loaded the default style uses CleanSky's bundled vanilla-look copies (from the
 * reference mod's assets). Visual only.
 */
@Mixin(TooltipRenderUtil.class)
public class SkyblockTooltipSpritesMixin {
    @Inject(method = "getBackgroundSprite", at = @At("HEAD"), cancellable = true)
    private static void cleansky$background(Identifier style, CallbackInfoReturnable<Identifier> cir) {
        if (style == null && SkyblockPack.vanillaTooltip() && SkyblockPack.hasServerPack()) {
            cir.setReturnValue(Identifier.fromNamespaceAndPath("cleansky", "skyblock_pack/tooltip/background"));
        }
    }

    @Inject(method = "getFrameSprite", at = @At("HEAD"), cancellable = true)
    private static void cleansky$frame(Identifier style, CallbackInfoReturnable<Identifier> cir) {
        if (style == null && SkyblockPack.vanillaTooltip() && SkyblockPack.hasServerPack()) {
            cir.setReturnValue(Identifier.fromNamespaceAndPath("cleansky", "skyblock_pack/tooltip/frame"));
        }
    }
}
