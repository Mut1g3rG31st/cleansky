package dev.cleansky.mixin;

import dev.cleansky.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Purely visual (user request, not in the original): Swing speed. Changes how long the arm-swing animation of
 * your own player takes on your screen. The swing packet is sent by LocalPlayer.swing exactly as before, attack
 * speed and cooldowns are untouched; other players are not affected. Reads/sends nothing.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySwingMixin {

    @Inject(method = "getCurrentSwingDuration", at = @At("RETURN"), cancellable = true)
    private void cleanSky$swingSpeed(CallbackInfoReturnable<Integer> cir) {
        int speed = Config.get().swingSpeed;
        if (speed == 100 || (Object) this != Minecraft.getInstance().player) {
            return;
        }
        cir.setReturnValue(Math.max(1, Math.round(cir.getReturnValue() * 100F / Math.max(10, speed))));
    }
}
