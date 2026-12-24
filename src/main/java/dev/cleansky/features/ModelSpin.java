package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;

/**
 * Spin (user request, <b>not in the original</b>): your own model spins quickly, <b>only on your screen</b> (F5). It changes
 * the renderer's copy of the angles ({@link dev.cleansky.mixin.AvatarRendererSpinMixin}), never the player's real yaw or pitch, so the
 * server gets nothing, others see you normally, and aiming, walking and the camera stay as they are.
 */
public final class ModelSpin {
    private ModelSpin() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (KeyBinds.MODEL_SPIN.consumeClick()) {
                toggle();
            }
        });
    }

    public static void toggle() {
        Config c = Config.get();
        c.modelSpin = !c.modelSpin;
        Config.save();
        Chat.info("\u00a77Spin: " + (c.modelSpin ? "\u00a7aON \u00a77(only you see it, F5)" : "\u00a7cOFF"));
    }

    /** Degrees the drawn model is turned by right now, for things drawn at its back. */
    public static float turn() {
        Config c = Config.get();
        if (!c.modelSpin) {
            return 0;
        }
        double seconds = System.nanoTime() / 1.0E9;
        double turned = seconds * c.modelSpinSpeed % 360.0;
        return (float) (c.modelSpinJitter ? Math.floor(turned / 90.0) * 90.0 + ((long) (seconds * 20) % 2 == 0 ? 35.0 : -35.0) : turned);
    }

    public static void apply(AvatarRenderState state) {
        Config c = Config.get();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || state.id != mc.player.getId() || state.bedOrientation != null || state.isFallFlying) {
            return;
        }
        state.bodyRot = Mth.wrapDegrees(state.bodyRot + turn() + dev.cleansky.features.camo.Emotes.turn());
        if (c.modelSpin && c.modelSpinLookDown) {
            state.xRot = 89.0F;
        }
    }
}
