package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.util.MenuText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

/**
 * /cs bz buy <amount> <item> and /cs bz sell <amount> <item>.
 *
 * Confirmed flow (from in-game screenshots, 2026-12-14): /bz <item> opens a search/category page,
 * clicking the item (possibly through more than one such page) reaches "<Item> -> Instant Buy/Sell",
 * which has a "Custom Amount" item. Clicking it opens a real sign-edit screen ("Enter amount to
 * order"); after the player types the number and hits Done, the game returns to a "Confirm Instant
 * Buy/Sell" page showing the SAME "Custom Amount" item, now filled in - clicking it again finalizes
 * the trade.
 *
 * This mod clicks through every page up to and including the first "Custom Amount" click (which only
 * opens the sign, nothing is bought/sold yet) and the final confirm click, but never touches the sign
 * screen itself. Typing the wrong number there would buy or sell the wrong amount for real coins, and
 * there is no confirmed API in this project for driving a sign screen, so that one step is always the
 * player's.
 */
public final class BazaarQuickTrade {
    private static final int LOADING_TIMEOUT_TICKS = 140;
    /** Generous grace period while we wait for the player to type on the sign and hit Done. */
    private static final int SIGN_TIMEOUT_TICKS = 1200;
    private static final int CLICK_COOLDOWN_TICKS = 6;

    private static boolean active;
    private static boolean selling;
    private static int amount;
    private static String item;
    private static String itemNormalized;
    private static int ticksWaiting;
    private static int cooldown;
    private static int customAmountClicks;

    private BazaarQuickTrade() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(BazaarQuickTrade::tick);
    }

    public static boolean isBusy() {
        return active;
    }

    public static void start(boolean sell, int howMany, String itemName) {
        if (active || !Config.get().bazaarQuickTrade || howMany <= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) {
            return;
        }
        active = true;
        selling = sell;
        amount = howMany;
        item = itemName;
        itemNormalized = MenuText.normalize(itemName);
        ticksWaiting = 0;
        cooldown = 0;
        customAmountClicks = 0;
        mc.getConnection().sendCommand("bz " + itemName);
    }

    private static void stop() {
        active = false;
    }

    private static void tick(Minecraft mc) {
        if (!active) {
            return;
        }
        if (mc.player == null || mc.getConnection() == null) {
            stop();
            return;
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }

        int timeout = customAmountClicks >= 1 ? SIGN_TIMEOUT_TICKS : LOADING_TIMEOUT_TICKS;
        if (++ticksWaiting > timeout) {
            Chat.warn(customAmountClicks >= 1
                    ? "Gave up waiting for the sign to be confirmed."
                    : "Timed out waiting for the Bazaar menu.");
            stop();
            return;
        }

        Screen screen = mc.gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?> container)) {
            // Likely the sign-edit screen itself, or still loading. We don't touch it, just wait.
            return;
        }
        AbstractContainerMenu menu = container.getMenu();

        // 1) "Custom Amount" exists on this page: first time opens the sign, second time confirms.
        Integer customAmountSlot = findSlot(menu, name -> name.equals("custom amount"));
        if (customAmountSlot != null) {
            click(mc, menu, customAmountSlot);
            customAmountClicks++;
            if (customAmountClicks == 1) {
                Chat.info("\u00a7eOpened the amount sign for \u00a7l" + item
                        + "\u00a7e. Type \u00a7l" + amount + "\u00a7e and hit Done.");
            } else {
                Chat.info("\u00a7aConfirmed! " + (selling ? "Sold " : "Bought ") + amount + "x " + item + ".");
                stop();
                return;
            }
            cooldown = CLICK_COOLDOWN_TICKS;
            return;
        }

        // 2) Not on the product page yet: look for the Buy/Sell Instantly entry point.
        if (customAmountClicks == 0) {
            String wantedButton = selling ? "sell instantly" : "buy instantly";
            Integer button = findSlot(menu, name -> name.equals(wantedButton));
            if (button != null) {
                click(mc, menu, button);
                cooldown = CLICK_COOLDOWN_TICKS;
                ticksWaiting = 0;
                return;
            }

            // 3) Still on a search/category page: click whatever slot matches the item name.
            Integer itemSlot = findSlot(menu, name -> name.equals(itemNormalized) || name.contains(itemNormalized));
            if (itemSlot != null) {
                click(mc, menu, itemSlot);
                cooldown = CLICK_COOLDOWN_TICKS;
                ticksWaiting = 0;
            }
        }
        // Otherwise: waiting on the "Confirm Instant Buy/Sell" page to finish loading.
    }

    private interface NameMatch {
        boolean matches(String normalizedName);
    }

    private static Integer findSlot(AbstractContainerMenu menu, NameMatch match) {
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            if (slot.getItem().isEmpty()) {
                continue;
            }
            if (match.matches(MenuText.normalize(slot.getItem().getHoverName().getString()))) {
                return i;
            }
        }
        return null;
    }

    private static void click(Minecraft mc, AbstractContainerMenu menu, int slot) {
        if (mc.gameMode != null && mc.player != null) {
            mc.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.PICKUP, mc.player);
        }
    }
}
