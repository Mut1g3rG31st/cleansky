package dev.cleansky.util;

import dev.cleansky.gui.MovableHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/**
 * A big title + subtitle in the middle of the screen for alerts (Boss / Miniboss alert), with a ping sound.
 * Our own HUD instead of vanilla titles; movable in the HUD editor ("Alerts").
 */
public final class AlertBanner {
    private static final long SHOW_MS = 2_500L;
    private static String title = "";
    private static String subtitle = "";
    private static long shownAt;

    private AlertBanner() {}

    public static void init() {
        MovableHud.register("alert_banner", "Alerts", (gw, gh) -> new int[] {gw / 2 - 90, gh / 2 - 60, 180, 32},
                (ctx, delta) -> render(ctx));
    }

    public static void show(String newTitle, String newSubtitle, float pitch) {
        title = newTitle;
        subtitle = newSubtitle;
        shownAt = System.currentTimeMillis();
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, pitch));
    }

    private static void render(GuiGraphicsExtractor ctx) {
        long age = System.currentTimeMillis() - shownAt;
        if (shownAt == 0 || age > SHOW_MS) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int cx = ctx.guiWidth() / 2;
        int y = ctx.guiHeight() / 2 - 60;
        ctx.pose().pushMatrix();
        ctx.pose().translate(cx, y);
        ctx.pose().scale(2.0F, 2.0F);
        ctx.text(font, title, -font.width(title) / 2, 0, 0xFFFFFFFF);
        ctx.pose().popMatrix();
        if (!subtitle.isEmpty()) {
            ctx.text(font, subtitle, cx - font.width(subtitle) / 2, y + 22, 0xFFFFFFFF);
        }
    }
}
