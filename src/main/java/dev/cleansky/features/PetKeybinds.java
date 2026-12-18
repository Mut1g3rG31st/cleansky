package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.lwjgl.glfw.GLFW;

/** Inside the Pets menu, number keys 1-9 click pet slots (like the Hypixel hotbar-less shortcut). */
public final class PetKeybinds {
    /** First pet slot in the menu; key N clicks FIRST_SLOT + N - 1. */
    private static final int FIRST_SLOT = 10;
    private static boolean clickedThisWindow;

    private PetKeybinds() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> clickedThisWindow = false);
        ScreenEvents.BEFORE_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> container
                    && isPetMenu(container.getTitle().getString())) {
                ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) -> onKey(container, event));
            }
        });
    }

    private static boolean isPetMenu(String title) {
        return title.toLowerCase().contains("pets");
    }

    /** Return true = let Minecraft handle the key, false = we consumed it. */
    private static boolean onKey(AbstractContainerScreen<?> screen, KeyEvent event) {
        if (!Config.get().petKeybinds || event.isEscape()) {
            return true;
        }
        int index = event.key() - GLFW.GLFW_KEY_1;
        if (index < 0 || index > 8) {
            return true;
        }
        select(screen, index);
        return false;
    }

    private static void select(AbstractContainerScreen<?> screen, int index) {
        if (clickedThisWindow) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        AbstractContainerMenu menu = screen.getMenu();
        int slot = FIRST_SLOT + index;
        if (mc.gameMode == null || mc.player == null || slot >= menu.slots.size()) {
            return;
        }
        mc.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.PICKUP, mc.player);
        clickedThisWindow = true;
        Chat.info("\u00a7dClicking pet slot \u00a7l" + (index + 1) + "\u00a7d!");
    }
}
