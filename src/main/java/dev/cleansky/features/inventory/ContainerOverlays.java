package dev.cleansky.features.inventory;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.features.dungeons.LeapOverlay;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/**
 * Inventory extras (user request, <b>not in the original</b>), drawn per slot by
 * {@code mixin/AbstractContainerScreenMixin}:
 * <ul>
 *   <li>Rarity background: a coloured square behind each item by its SkyBlock rarity.</li>
 *   <li>Item numbers: book enchant level, pet level, minion tier, "Tier N" in the slot corner.</li>
 *   <li>Item search: a field at the top of every container screen; non-matching slots are dimmed, matching
 *       ones outlined (name and lore are searched).</li>
 *   <li>Slot lock: locked hotbar slots ({@code /cs lock <1-9>} or the "Lock slot" key for the held slot)
 *       can't be dropped with Q or moved in menus; shown with a red frame. In an inventory the key locks the
 *       slot under the mouse instead, any slot of your own inventory: armor (e.g. the head slot), offhand and
 *       the main inventory too.</li>
 * </ul>
 * Only changes what you see and blocks your own clicks on locked slots; nothing is sent.
 */
public final class ContainerOverlays {
    static String search = "";
    private static long lastLockMessage;

    private ContainerOverlays() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> && Config.get().inventorySearch && !ItemList.enabled(screen)) {
                EditBox box = new EditBox(mc.font, w / 2 - 70, 4, 140, 14, Component.literal("Search items"));
                box.setMaxLength(40);
                box.setHint(Component.literal("\u00a78Search items..."));
                box.setValue(search);
                box.setResponder(v -> search = v);
                Screens.getWidgets(screen).add(box);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (KeyBinds.LOCK_SLOT.consumeClick()) {
                if (mc.player != null) {
                    toggleLock(mc.player.getInventory().getSelectedSlot() + 1);
                }
            }
        });
    }

    // ---- hooks from the mixin (coordinates are relative to the container, like slot.x / slot.y) ----

    public static void beforeSlot(GuiGraphicsExtractor g, Screen screen, Slot slot) {
        ItemStack stack = slot.getItem();
        int leap = LeapOverlay.slotColor(screen, stack);
        if (leap != -1) {
            g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0xA0000000 | leap);
            return;
        }
        int croesus = dev.cleansky.features.dungeons.CroesusHelper.slotColor(screen, slot);
        if (croesus != 0) {
            g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, croesus);
            return;
        }
        if (Config.get().rarityBackground && !stack.isEmpty()) {
            int rgb = ItemInfo.rarityColor(stack);
            if (rgb != -1) {
                g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x70000000 | rgb);
            }
        }
    }

    public static void afterSlot(GuiGraphicsExtractor g, Screen screen, Slot slot) {
        Minecraft mc = Minecraft.getInstance();
        ItemStack stack = slot.getItem();
        String leap = LeapOverlay.slotLabel(screen, stack);
        if (leap != null) {
            g.text(mc.font, leap, slot.x + 1, slot.y + 1, 0xFFFFFFFF);
        } else if (Config.get().itemNumbers && !stack.isEmpty()) {
            String n = ItemInfo.levelNumber(stack);
            if (n != null) {
                g.text(mc.font, n, slot.x + 1, slot.y, 0xFFFFFF55);
            }
        }
        if (isLocked(slot)) {
            frame(g, slot.x, slot.y, 0xFFFF3333);
        }
        SlotBinds.draw(g, screen, slot);
        if ((Config.get().inventorySearch || ItemList.enabled(screen)) && !search.isBlank()) {
            boolean match = !stack.isEmpty() && ItemInfo.searchText(stack).contains(search.trim().toLowerCase(Locale.ROOT));
            if (match) {
                frame(g, slot.x, slot.y, 0xFF55FF55);
            } else {
                g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0xC0101010);
            }
        }
    }

    private static void frame(GuiGraphicsExtractor g, int x, int y, int c) {
        g.fill(x, y, x + 16, y + 1, c);
        g.fill(x, y + 15, x + 16, y + 16, c);
        g.fill(x, y, x + 1, y + 16, c);
        g.fill(x + 15, y, x + 16, y + 16, c);
    }

    /** True = cancel this click (it would move a locked hotbar slot). */
    public static boolean blockClick(Slot slot, int button, ContainerInput input) {
        if (slot != null && isLocked(slot)) {
            lockMessage();
            return true;
        }
        if (input == ContainerInput.SWAP && button >= 0 && button < 9 && locked(button + 1)) {
            lockMessage();
            return true;
        }
        return false;
    }

    /** True = don't drop the held item (Q). */
    public static boolean blockDrop() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && locked(mc.player.getInventory().getSelectedSlot() + 1)) {
            lockMessage();
            return true;
        }
        return false;
    }

    private static boolean isLocked(Slot slot) {
        if (!(slot.container instanceof Inventory)) {
            return false;
        }
        int i = slot.getContainerSlot();
        return i < 9 ? locked(i + 1) : Config.get().lockedInvSlots != null && Config.get().lockedInvSlots.contains(i);
    }

    /** "Lock slot" key over a slot of your own inventory: hotbar slots use the hotbar lock, others (armor too) their own list. */
    public static boolean toggleHovered(Slot slot) {
        if (slot == null || !(slot.container instanceof Inventory)) {
            return false;
        }
        int i = slot.getContainerSlot();
        if (i < 9) {
            toggleLock(i + 1);
            return true;
        }
        Config cfg = Config.get();
        if (cfg.lockedInvSlots == null) {
            cfg.lockedInvSlots = new java.util.ArrayList<>();
        }
        String name = slotName(i);
        if (cfg.lockedInvSlots.remove((Integer) i)) {
            Chat.info("\u00a77" + name + " unlocked.");
        } else {
            cfg.lockedInvSlots.add(i);
            Chat.info("\u00a7a" + name + " locked \u00a77(can't be moved; key again to unlock).");
        }
        Config.save();
        return true;
    }

    private static String slotName(int i) {
        return switch (i) {
            case 39 -> "Head slot";
            case 38 -> "Chest slot";
            case 37 -> "Legs slot";
            case 36 -> "Feet slot";
            case 40 -> "Offhand slot";
            default -> "Inventory slot " + i;
        };
    }

    private static boolean locked(int hotbarSlot) {
        return Config.get().lockedSlots != null && Config.get().lockedSlots.contains(hotbarSlot);
    }

    private static void lockMessage() {
        long now = System.currentTimeMillis();
        if (now - lastLockMessage > 1500) {
            lastLockMessage = now;
            Chat.info("\u00a7cThis slot is locked. \u00a77\"Lock slot\" key over it (or /cs lock <1-9>) to unlock.");
        }
    }

    public static void toggleLock(int hotbarSlot) {
        Config cfg = Config.get();
        if (cfg.lockedSlots == null) {
            cfg.lockedSlots = new java.util.ArrayList<>();
        }
        if (cfg.lockedSlots.remove((Integer) hotbarSlot)) {
            Chat.info("\u00a77Hotbar slot " + hotbarSlot + " unlocked.");
        } else {
            cfg.lockedSlots.add(hotbarSlot);
            Chat.info("\u00a7aHotbar slot " + hotbarSlot + " locked \u00a77(no Q-drop, can't be moved).");
        }
        Config.save();
    }

    public static void listLocks() {
        var l = Config.get().lockedSlots;
        Chat.info(l == null || l.isEmpty() ? "\u00a77No locked hotbar slots." : "\u00a77Locked hotbar slots: \u00a7f" + l);
        var inv = Config.get().lockedInvSlots;
        if (inv != null && !inv.isEmpty()) {
            Chat.info("\u00a77Other locked slots: \u00a7f" + inv.stream().map(ContainerOverlays::slotName).toList());
        }
    }
}
