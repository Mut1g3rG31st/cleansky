package dev.cleansky.gui;

import dev.cleansky.KeyBinds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * Opens the screen one tick later. Needed because a command is executed while the chat screen is still open,
 * and the chat would otherwise replace our screen again.
 */
public final class GuiOpener {
    private static boolean pending;
    private static boolean pendingHuds;

    private GuiOpener() {}

    public static void request() {
        pending = true;
    }

    /** Opens the HUD editor next tick (for /cs huds). */
    public static void requestHudEditor() {
        pendingHuds = true;
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (KeyBinds.OPEN_GUI.consumeClick()) {
                if (mc.gui.screen() == null) {
                    pending = true;
                }
            }
            if (pendingHuds) {
                pendingHuds = false;
                if (mc.player != null && mc.isWindowActive()) {
                    mc.gui.setScreen(new HudEditorScreen(null));
                }
            }
            if (pending) {
                pending = false;
                if (mc.player != null && mc.isWindowActive()) {
                    mc.gui.setScreen(CleanSkyScreen.home());
                }
            }
        });
    }
}
