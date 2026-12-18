package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;

import java.util.regex.Pattern;

/**
 * One keypress: send /wardrobe, wait until the menu has loaded, click the chosen armor set, close the menu.
 * Wardrobe slots 1-9 live in menu slots 36-44 (page 1).
 */
public final class WardrobeKeybinds {
    private static final Pattern TITLE = Pattern.compile(
            "^(?:\\(\\d+/\\d+\\)\\s*)?(?:Armor Sets|Wardrobe)(?:\\s*\\(\\d+/\\d+\\))?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern COLOR_CODES = Pattern.compile("\u00a7.");
    private static final int FIRST_MENU_SLOT = 36;
    private static final int TIMEOUT_TICKS = 100;

    private static int targetSlot = -1;
    private static int ticksWaiting;
    private static int readyTicks;

    private WardrobeKeybinds() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(WardrobeKeybinds::tick);
    }

    private static void reset() {
        targetSlot = -1;
        ticksWaiting = 0;
        readyTicks = 0;
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            reset();
            return;
        }

        // 1) Read key presses (always drain the click counters).
        for (int i = 0; i < KeyBinds.WARDROBE.length; i++) {
            while (KeyBinds.WARDROBE[i].consumeClick()) {
                if (Config.get().wardrobeKeybinds && targetSlot < 0 && mc.gui.screen() == null) {
                    targetSlot = FIRST_MENU_SLOT + i;
                    ticksWaiting = 0;
                    readyTicks = 0;
                    mc.getConnection().sendCommand("wardrobe");
                }
            }
        }
        if (targetSlot < 0) {
            return;
        }

        // 2) Wait for the wardrobe menu and its items.
        if (++ticksWaiting > TIMEOUT_TICKS) {
            Chat.info("\u00a7cWardrobe menu did not open in time.");
            reset();
            return;
        }
        Screen screen = mc.gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?> container)) {
            return;
        }
        String title = COLOR_CODES.matcher(container.getTitle().getString()).replaceAll("").trim();
        if (!TITLE.matcher(title).matches()) {
            return;
        }
        AbstractContainerMenu menu = container.getMenu();
        if (targetSlot >= menu.slots.size() || menu.slots.get(targetSlot).getItem().isEmpty()) {
            readyTicks = 0;
            return;
        }
        if (++readyTicks < Config.get().wardrobeClickDelayTicks) {
            return;
        }

        // 3) Click, report, close.
        if (mc.gameMode != null) {
            mc.gameMode.handleContainerInput(menu.containerId, targetSlot, 0, ContainerInput.PICKUP, mc.player);
            Chat.info("\u00a7aEquipping wardrobe slot \u00a7l" + (targetSlot - FIRST_MENU_SLOT + 1) + "\u00a7a!");
        }
        container.onClose();
        reset();
    }
}
