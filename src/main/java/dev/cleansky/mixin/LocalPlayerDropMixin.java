package dev.cleansky.mixin;

import dev.cleansky.features.inventory.ContainerOverlays;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Slot lock (user request, not in the original): Q doesn't drop the item of a locked hotbar slot, and
 * valuable items only on the second press ({@code features/prices/ItemProtection}). Sends nothing. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerDropMixin {

    @Inject(method = "drop", at = @At("HEAD"), cancellable = true)
    private void cleanSky$lockedDrop(boolean fullStack, CallbackInfoReturnable<Boolean> cir) {
        if (ContainerOverlays.blockDrop() || dev.cleansky.features.prices.ItemProtection.blockDrop()) {
            cir.setReturnValue(false);
        }
    }
}
