package dev.cleansky.mixin;

import dev.cleansky.features.ParticleFilter;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Purely visual (user request, not in the original): skips particles turned off in the Particle Filter
 * ({@link ParticleFilter}). {@code createParticle} returning null is what vanilla does for particles without
 * a provider; {@code add} covers block-break particles. Reads nothing, sends nothing.
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {

    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void cleanSky$filterParticle(ParticleOptions options, double x, double y, double z, double dx, double dy,
                                         double dz, CallbackInfoReturnable<Particle> cir) {
        if (!ParticleFilter.allow(options)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void cleanSky$filterAddedParticle(Particle particle, CallbackInfo ci) {
        if (!ParticleFilter.allow(particle)) {
            ci.cancel();
        }
    }
}
