package dev.cleansky.mixin;

import dev.cleansky.Config;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purely visual (user request, not in the original): No Weather. Rain and snow are simply not drawn.
 * Reads/sends nothing.
 */
@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherEffectRendererMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void cleanSky$noWeather(Vec3 camera, WeatherRenderState state, CallbackInfo ci) {
        if (Config.get().noWeather) {
            ci.cancel();
        }
    }
}
