package dev.cleansky.features;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Shows a 5-second countdown in the top-middle of the screen after a Wither Shield is used, so you
 * know when it runs out. The trigger (detecting that the shield sound just played) lives in
 * ClientPacketListenerMixin / SoundManagerMixin - both copied from the reference mod, including their
 * exact sound/volume/pitch checks. This class only holds the timer and draws it; it doesn't touch
 * mixins, the network, or any files.
 *
 * Simplification vs. the reference mod: the label is drawn at a fixed spot rather than being
 * drag-to-reposition (that needs a whole separate "movable overlay" system this project doesn't have).
 */
public final class WitherShieldOverlay {
    private static final long DURATION_MS = 5000L;
    private static long endAt;

    private WitherShieldOverlay() {}

    public static void init() {
        dev.cleansky.gui.MovableHud.register("wither_shield", "Wither Shield", (gw, gh) -> new int[] {gw / 2 - 40, 3, 80, 11},
                WitherShieldOverlay::render);
    }

    /** Called from the mixins when the Wither Shield sound is detected. */
    public static void trigger() {
        if (Config.get().witherShieldOverlay) {
            endAt = System.currentTimeMillis() + DURATION_MS;
        }
    }

    private static void render(GuiGraphicsExtractor context, DeltaTracker deltaTracker) {
        if (!Config.get().witherShieldOverlay) {
            return;
        }
        long remainingMs = endAt - System.currentTimeMillis();
        if (remainingMs <= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        double seconds = remainingMs / 1000.0;
        String text = String.format("\u00a7bWither Shield \u00a7f%.1fs", seconds);
        int width = mc.getWindow().getGuiScaledWidth();
        int textWidth = mc.font.width(text);
        context.text(mc.font, text, width / 2 - textWidth / 2, 4, 0xFFFFFFFF);
    }
}
