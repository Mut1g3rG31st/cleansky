package dev.cleansky.features.carnival;

import dev.cleansky.Config;
import dev.cleansky.util.AutomationPauseHud;

/** Carnival HUD (port of the reference mod's CarnivalAutomationHud): pause panel at 12/116. */
public final class CarnivalAutomationHud {
    private static AutomationPauseHud controller;

    private CarnivalAutomationHud() {}

    public static void init() {
        controller = new AutomationPauseHud("carnival_hud", "Carnival HUD", 12, 116, () -> Config.get().carnivalHudEnabled);
    }

    public static boolean activate(String owner, String mode) {
        return controller.activate(owner, mode);
    }

    public static void deactivate(String owner) {
        controller.deactivate(owner);
    }
}
