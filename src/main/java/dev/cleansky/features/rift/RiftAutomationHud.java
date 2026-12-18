package dev.cleansky.features.rift;

import dev.cleansky.Config;
import dev.cleansky.util.AutomationPauseHud;

/** Rift Automation HUD (port of the reference mod's RiftAutomationHud): pause panel at 12/160. */
public final class RiftAutomationHud {
    private static AutomationPauseHud controller;

    private RiftAutomationHud() {}

    public static void init() {
        controller = new AutomationPauseHud("rift_automation_hud", "Rift Automation", 12, 160,
                () -> Config.get().riftAutomationHudEnabled);
    }

    public static boolean activate(String owner, String mode) {
        return controller.activate(owner, mode);
    }

    public static boolean isPaused(String owner) {
        return controller.isPaused(owner);
    }

    public static void deactivate(String owner) {
        controller.deactivate(owner);
    }
}
