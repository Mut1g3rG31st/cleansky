package dev.cleansky.features;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

/**
 * Hide potion effects (user request, <b>not in the original</b>): "Hide effects in inventory" removes the
 * effect list next to the inventory ({@code mixin/EffectsInInventoryMixin}), "Hide effect icons on HUD" the
 * icons in the top right (Fabric's own HUD element replacement, no mixin). The effects themselves still work.
 */
public final class EffectHider {
    private EffectHider() {}

    public static void init() {
        HudElementRegistry.replaceElement(VanillaHudElements.MOB_EFFECTS, original -> (ctx, delta) -> {
            if (!Config.get().hideHudEffects) {
                original.extractRenderState(ctx, delta);
            }
        });
    }
}
