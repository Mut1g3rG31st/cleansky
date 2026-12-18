package dev.cleansky.mixin;

import dev.cleansky.features.WitherShieldOverlay;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fallback trigger for when the Wither Shield sound is played locally rather than arriving as a
 * server sound packet. Same scope note as ClientPacketListenerMixin: reads one locally-played sound's
 * id/volume/pitch, nothing else. Copied as-is from the reference mod's SoundManagerMixin.
 */
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {

    @Inject(method = "play", at = @At("HEAD"))
    private void cleanSky$onPlaySound(SoundInstance soundInstance, CallbackInfoReturnable<?> ci) {
        Sound sound = soundInstance.getSound();
        if (sound.getLocation().equals(SoundEvents.GENERIC_EXPLODE.value().location())
                && soundInstance.getVolume() == 1.0F
                && soundInstance.getPitch() == 1.0F) {
            WitherShieldOverlay.trigger();
        }
    }
}
