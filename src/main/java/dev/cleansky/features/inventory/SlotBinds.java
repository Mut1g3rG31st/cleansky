package dev.cleansky.features.inventory;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

import java.util.Map;

/**
 * Slot binds (user request, <b>not in the original</b>, like SkyHanni/Odin): in your inventory, press the
 * "Slot bind" key over an inventory slot, then over a hotbar slot, to bind them (same key on a bound slot
 * removes the bind). Shift-clicking either slot then swaps the two — one click, one swap (the same as
 * hovering the slot and pressing the hotbar number). Bound slots get a small cyan corner mark.
 */
public final class SlotBinds {
    private static Integer pending;

    private SlotBinds() {}

    private static boolean enabled() {
        return Config.get().slotBindsEnabled && !Settings.uiOnly();
    }

    private static boolean main(int idx) {
        return idx >= 9 && idx <= 35;
    }

    private static boolean hotbar(int idx) {
        return idx >= 36 && idx <= 44;
    }

    /** The bind key was pressed over {@code slot} (menu index) in the inventory. */
    public static void onKey(Screen screen, Slot slot) {
        if (!(screen instanceof InventoryScreen) || !enabled()) {
            return;
        }
        Map<Integer, Integer> binds = Config.get().slotBinds;
        if (slot == null) {
            pending = null;
            return;
        }
        int idx = slot.index;
        if (!main(idx) && !hotbar(idx)) {
            return;
        }
        if (pending == null) {
            if (main(idx) && binds.containsKey(idx)) {
                binds.remove(idx);
                Config.save();
                Chat.info("\u00a77Slot bind removed.");
                return;
            }
            if (hotbar(idx) && binds.values().removeIf(h -> h == idx - 36)) {
                Config.save();
                Chat.info("\u00a77Slot bind removed.");
                return;
            }
            pending = idx;
            Chat.info("\u00a7bNow press the key over the " + (main(idx) ? "hotbar" : "inventory") + " slot to bind.");
            return;
        }
        int a = pending;
        pending = null;
        int m = main(a) ? a : idx;
        int h = hotbar(a) ? a : idx;
        if (!main(m) || !hotbar(h)) {
            Chat.info("\u00a7cBind one inventory slot to one hotbar slot.");
            return;
        }
        binds.values().removeIf(v -> v == h - 36);
        binds.put(m, h - 36);
        Config.save();
        Chat.info("\u00a7aSlot bound to hotbar " + (h - 35) + ". \u00a77Shift-click to swap.");
    }

    /** Shift-click on a bound slot: swap instead (returns true = handled, cancel the normal shift-click). */
    public static boolean onClick(Screen screen, Slot slot, ContainerInput input) {
        if (!(screen instanceof InventoryScreen inv) || slot == null || input != ContainerInput.QUICK_MOVE || !enabled()) {
            return false;
        }
        Map<Integer, Integer> binds = Config.get().slotBinds;
        Integer mainIdx = null;
        Integer hb = null;
        if (binds.containsKey(slot.index)) {
            mainIdx = slot.index;
            hb = binds.get(slot.index);
        } else if (hotbar(slot.index)) {
            for (var e : binds.entrySet()) {
                if (e.getValue() == slot.index - 36) {
                    mainIdx = e.getKey();
                    hb = e.getValue();
                    break;
                }
            }
        }
        Minecraft mc = Minecraft.getInstance();
        if (mainIdx == null || mc.player == null || mc.gameMode == null) {
            return false;
        }
        for (Slot s : inv.getMenu().slots) {
            // the clicked slot was checked already; the other end of the bind may be locked as well
            if ((s.index == mainIdx || s.index == hb + 36) && ContainerOverlays.isLocked(inv, s)) {
                ContainerOverlays.lockMessage();
                return true;
            }
        }
        mc.gameMode.handleContainerInput(inv.getMenu().containerId, mainIdx, hb, ContainerInput.SWAP, mc.player);
        return true;
    }

    static void draw(GuiGraphicsExtractor g, Screen screen, Slot slot) {
        if (!(screen instanceof InventoryScreen) || !Config.get().slotBindsEnabled) {
            return;
        }
        Map<Integer, Integer> binds = Config.get().slotBinds;
        boolean bound = binds.containsKey(slot.index) || (hotbar(slot.index) && binds.containsValue(slot.index - 36));
        if (bound) {
            g.fill(slot.x + 13, slot.y, slot.x + 16, slot.y + 3, 0xFF55FFFF);
        }
        if (pending != null && pending == slot.index) {
            g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x6055FFFF);
        }
    }
}
