package dev.cleansky.features;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** Keeps a hidden, very long Night Vision effect on the local player. */
public final class Fullbright {
    private static final int DURATION = 600_000_000;
    /** Only remove effects that are clearly ours (a real potion never lasts this long). */
    private static final int OURS_ABOVE = 500_000_000;

    private Fullbright() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(Fullbright::tick);
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        MobEffectInstance current = player.getEffect(MobEffects.NIGHT_VISION);
        if (Config.get().fullbright) {
            if (current != null && current.getDuration() >= 220) {
                return;
            }
            player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, DURATION, 0, false, false, false));
        } else if (current != null && current.getDuration() > OURS_ABOVE) {
            player.removeEffect(MobEffects.NIGHT_VISION);
        }
    }
}
