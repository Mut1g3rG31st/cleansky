package dev.cleansky.mixin;

import dev.cleansky.features.WitherShieldOverlay;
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
 * id/volume/pitch, nothing else.
 *
 * <p>Differences to the reference mod's SoundManagerMixin (both deliberate):
 * <ul>
 *   <li>Injects at RETURN instead of HEAD. At HEAD the instance's {@code Sound} is not resolved yet
 *       ({@code SoundEngine.play} does that), so {@code getSound()}, {@code getVolume()} and
 *       {@code getPitch()} would hit a null field and crash the game (seen on the title-screen music).</li>
 *   <li>Compares the sound-event id ({@code getIdentifier()}) instead of the original's
 *       {@code Sound == SoundEvent} comparison, which compares two different types and can never be true.</li>
 * </ul>
 */
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {

    @Inject(method = "play", at = @At("RETURN"))
    private void cleanSky$onPlaySound(SoundInstance soundInstance, CallbackInfoReturnable<?> ci) {
        if (!soundInstance.getIdentifier().equals(SoundEvents.GENERIC_EXPLODE.value().location())) return;
        if (soundInstance.getSound() == null) return; // not resolved (e.g. sound was skipped)
        if (soundInstance.getVolume() == 1.0F && soundInstance.getPitch() == 1.0F) {
            WitherShieldOverlay.trigger();
        }
    }
}
