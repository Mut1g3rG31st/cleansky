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
 *
 * <p>User request (not in the original): if the chosen set is already worn (its button says "Equipped"),
 * nothing is clicked – clicking it would take the armor off – and a chat line says so; after a real switch a
 * chat line confirms it. A manual click on the worn set's button in the wardrobe is ignored too (hold sneak to
 * take it off anyway).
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

    /** The wardrobe button of a worn set ("Slot 3: Equipped", lime dye). */
    private static boolean equipped(net.minecraft.world.item.ItemStack stack) {
        String name = COLOR_CODES.matcher(stack.getHoverName().getString()).replaceAll("");
        return name.contains("Equipped");
    }

    private static boolean wardrobe(Screen screen) {
        return screen != null && TITLE.matcher(COLOR_CODES.matcher(screen.getTitle().getString()).replaceAll("").trim()).matches();
    }

    /** Manual click in the wardrobe: true = ignore it (it would take off the worn set; sneak overrides). */
    public static boolean blockEquippedClick(Screen screen, int slotId) {
        if (!(screen instanceof AbstractContainerScreen<?> c) || !wardrobe(screen) || slotId < FIRST_MENU_SLOT
                || slotId > FIRST_MENU_SLOT + 8 || slotId >= c.getMenu().slots.size()
                || dev.cleansky.util.PhysicalKeys.sneak()) {
            return false;
        }
        var stack = c.getMenu().slots.get(slotId).getItem();
        if (equipped(stack)) {
            Chat.info("\u00a7eThat set is already equipped. \u00a77Sneak + click to take it off.");
            return true;
        }
        if (COLOR_CODES.matcher(stack.getHoverName().getString()).replaceAll("").contains("Ready")) {
            Chat.info("\u00a7aSwitched to wardrobe slot \u00a7l" + (slotId - FIRST_MENU_SLOT + 1) + "\u00a7a!");
        }
        return false;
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

        // 3) Click, report, close (not if that set is already worn: the click would unequip it).
        if (equipped(menu.slots.get(targetSlot).getItem())) {
            Chat.info("\u00a7eWardrobe slot \u00a7l" + (targetSlot - FIRST_MENU_SLOT + 1) + "\u00a7e is already equipped.");
            container.onClose();
            reset();
            return;
        }
        if (mc.gameMode != null) {
            mc.gameMode.handleContainerInput(menu.containerId, targetSlot, 0, ContainerInput.PICKUP, mc.player);
            Chat.info("\u00a7aSwitched to wardrobe slot \u00a7l" + (targetSlot - FIRST_MENU_SLOT + 1) + "\u00a7a!");
        }
        container.onClose();
        reset();
    }
}
