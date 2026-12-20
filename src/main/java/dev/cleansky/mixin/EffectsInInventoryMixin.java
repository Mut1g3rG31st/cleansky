package dev.cleansky.mixin;

import dev.cleansky.Config;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purely visual (user request, not in the original): "Hide effects in inventory" skips drawing the potion
 * effect list next to inventory screens ({@link dev.cleansky.features.EffectHider}). Reads/sends nothing.
 */
@Mixin(EffectsInInventory.class)
public abstract class EffectsInInventoryMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void cleanSky$hideInventoryEffects(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        if (Config.get().hideInventoryEffects) {
            ci.cancel();
        }
    }
}
