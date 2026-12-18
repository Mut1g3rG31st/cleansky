package dev.cleansky.mixin;

import dev.cleansky.features.skyblockpack.SkyblockPack;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Skyblock Pack "Use Minecraft Tooltip": drops the hypixel_skyblock tooltip style (visual only). */
@Mixin(GuiGraphicsExtractor.class)
public abstract class SkyblockTooltipMixin {
    @ModifyVariable(method = "tooltip", at = @At("HEAD"), argsOnly = true)
    private Identifier cleansky$tooltip(Identifier style) {
        return style != null && style.getNamespace().equals("hypixel_skyblock") && SkyblockPack.vanillaTooltip() ? null : style;
    }
}
