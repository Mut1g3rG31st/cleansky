package dev.cleansky.dojo;

import dev.cleansky.util.PhysicalKeys;

/**
 * Detects a single sneak-key tap, used to pause/resume a running Dojo automation. Reads the physical key like
 * the original: the automations brake by holding sneak themselves, which must not count as a tap.
 */
public final class DojoPauseInput {
    private static boolean previousDown;

    private DojoPauseInput() {}

    /** True exactly once, the tick the sneak key goes from up to down. */
    public static boolean consumeSneakTap() {
        boolean down = PhysicalKeys.sneak();
        boolean tapped = down && !previousDown;
        previousDown = down;
        return tapped;
    }

    public static void reset() {
        previousDown = false;
    }
}
