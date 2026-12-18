package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.component.ItemLore;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Inside the Loadouts menu ("(n/n) Loadouts"), number keys 1-9 equip loadout slots 1-9 (modeled on
 * the reference mod's LoadoutKeybinds/LoadoutKeybindsRules; its menu title regex and the 12 fixed
 * slot IDs are copied as-is from there, both plain data with nothing to do with the stealer code).
 * Keys/mouse buttons for slots 10-12 are not implemented; only the 9 number-key slots are.
 */
public final class LoadoutKeybinds {
    private static final Pattern MENU_TITLE = Pattern.compile("^\\(\\d+/\\d+\\) Loadouts$");
    private static final List<Integer> SLOT_IDS = List.of(14, 15, 16, 23, 24, 25, 32, 33, 34, 41, 42, 43);
    private static final String EQUIP_LORE = "Left-click to equip!";
    private static final long COOLDOWN_MS = 300L;

    private static long lastClickAt;
    private static long closeMenuAt;

    private LoadoutKeybinds() {}

    public static void init() {
        ScreenEvents.BEFORE_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> container && isLoadoutMenu(container.getTitle().getString())) {
                ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) -> onKey(container, event));
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(LoadoutKeybinds::tick);
    }

    private static boolean isLoadoutMenu(String title) {
        return MENU_TITLE.matcher(title).matches();
    }

    private static boolean onKey(AbstractContainerScreen<?> screen, KeyEvent event) {
        if (!Config.get().loadoutKeybinds || event.isEscape()) {
            return true;
        }
        int index = event.key() - GLFW.GLFW_KEY_1;
        if (index < 0 || index >= SLOT_IDS.size()) {
            return true;
        }
        tryEquip(screen, index);
        return false;
    }

    private static void tryEquip(AbstractContainerScreen<?> screen, int index) {
        long now = System.currentTimeMillis();
        if (now - lastClickAt < COOLDOWN_MS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) {
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        int slotId = SLOT_IDS.get(index);
        if (slotId >= menu.slots.size()) {
            return;
        }
        Slot slot = menu.slots.get(slotId);
        if (!isEquipable(slot)) {
            return;
        }
        mc.gameMode.handleContainerInput(menu.containerId, slotId, 0, ContainerInput.PICKUP, mc.player);
        lastClickAt = now;
        Chat.info("\u00a7dEquipping loadout \u00a7l" + (index + 1) + "\u00a7d!");
        if (Config.get().loadoutCloseAfterUse) {
            closeMenuAt = now + 3000L;
        }
    }

    private static boolean isEquipable(Slot slot) {
        ItemLore lore = slot.getItem().get(DataComponents.LORE);
        if (lore == null) {
            return false;
        }
        for (Component line : lore.lines()) {
            if (line.getString().contains(EQUIP_LORE)) {
                return true;
            }
        }
        return false;
    }

    private static void tick(Minecraft mc) {
        if (closeMenuAt == 0L) {
            return;
        }
        if (System.currentTimeMillis() >= closeMenuAt) {
            closeMenuAt = 0L;
            if (mc.gui.screen() instanceof AbstractContainerScreen<?> container) {
                container.onClose();
            }
        }
    }
}
