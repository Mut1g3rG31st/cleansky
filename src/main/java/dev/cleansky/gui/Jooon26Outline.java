package dev.cleansky.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 1px rectangle outline. GuiGraphicsExtractor in 26.2 has no public outline helper we rely on
 * without compiling, so this is built from four fill() calls, which is confirmed-safe API.
 */
public final class Jooon26Outline {
    private Jooon26Outline() {}

    public static void draw(GuiGraphicsExtractor context, int x, int y, int w, int h, int color) {
        context.fill(x, y, x + w, y + 1, color);
        context.fill(x, y + h - 1, x + w, y + h, color);
        context.fill(x, y, x + 1, y + h, color);
        context.fill(x + w - 1, y, x + w, y + h, color);
    }
}
