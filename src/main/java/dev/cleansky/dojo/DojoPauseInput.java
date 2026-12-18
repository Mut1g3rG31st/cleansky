package dev.cleansky.dojo;

import net.minecraft.client.Minecraft;

/** Detects a single sneak-key tap, used to pause/resume a running Dojo automation. */
public final class DojoPauseInput {
    private static boolean previousDown;

    private DojoPauseInput() {}

    /** True exactly once, the tick the sneak key goes from up to down. */
    public static boolean consumeSneakTap() {
        boolean down = Minecraft.getInstance().options.keyShift.isDown();
        boolean tapped = down && !previousDown;
        previousDown = down;
        return tapped;
    }

    public static void reset() {
        previousDown = false;
    }
}
