package dev.cleansky.mixin;

import dev.cleansky.features.slayers.SlayerFocus;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Purely visual: skips drawing other mobs while a slayer boss is focused ({@link SlayerFocus}) and other
 * players for Hide other players ({@link dev.cleansky.features.PlayerHider})
 * and mobs flying as a ragdoll ({@link dev.cleansky.features.camo.Ragdolls})
 * and Tia the Fairy ({@link dev.cleansky.features.TiaHider}). Same hook as the reference mod's EntityRendererMixin ({@code shouldRender} at HEAD). Reads nothing, sends nothing.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void cleanSky$hideForSlayerFocus(Entity entity, Frustum frustum, double x, double y, double z,
                                            CallbackInfoReturnable<Boolean> cir) {
        if (SlayerFocus.shouldHide(entity) || dev.cleansky.features.PlayerHider.shouldHide(entity)
                || dev.cleansky.features.TiaHider.shouldHide(entity)
                || dev.cleansky.features.camo.Ragdolls.hides(entity)) {
            cir.setReturnValue(false);
        }
    }
}
