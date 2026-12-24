package dev.cleansky.mixin;

import dev.cleansky.Config;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Purely visual (user request, not in the original): No Fog. Pushes the environmental fog (air, rain, water,
 * lava, snow, blindness/darkness) far away after the game has computed it. The soft fade at the edge of your
 * render distance stays, so chunk borders don't cut off hard. Reads/sends nothing.
 */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {

    @Inject(method = "setupFog", at = @At("RETURN"))
    private void cleanSky$noFog(Camera camera, int renderDistance, DeltaTracker delta, float darken, ClientLevel level,
                                CallbackInfoReturnable<FogData> cir) {
        if (!Config.get().noFog) {
            return;
        }
        FogData data = cir.getReturnValue();
        if (data != null) {
            data.environmentalStart = 100_000F;
            data.environmentalEnd = 200_000F;
        }
    }
}
