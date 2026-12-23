package dev.cleansky.features.inventory;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/**
 * Scroll long tooltips (user request, <b>not in the original</b>): a tooltip taller than the screen starts at its top
 * (the game cuts the top off) and moves with the mouse wheel. Shorter tooltips are untouched. Drawing only.
 */
public final class TooltipScroll {
    private static final int MARGIN = 6;
    private static int offset;
    private static int lastHeight;
    private static long lastDrawn;

    private TooltipScroll() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?>) {
                ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, sx, sy) -> {
                    if (System.currentTimeMillis() - lastDrawn > 200 || sy == 0 || ItemList.over(s, mx, my)) {
                        return true;
                    }
                    offset -= (int) Math.round(sy * 20);
                    return false;
                });
            }
        });
    }

    public static boolean tooTall(int screenHeight, int height) {
        return Config.get().tooltipScroll && height + 2 * MARGIN > screenHeight;
    }

    /** Y of the tooltip; back to the top for another tooltip. */
    public static int top(int screenHeight, int height) {
        long now = System.currentTimeMillis();
        if (now - lastDrawn > 200 || height != lastHeight) {
            offset = 0;
        }
        lastDrawn = now;
        lastHeight = height;
        offset = Math.max(0, Math.min(offset, height + 2 * MARGIN - screenHeight));
        return MARGIN - offset;
    }
}
