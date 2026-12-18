package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.ThemedButton;
import dev.cleansky.util.MenuText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

import java.util.regex.Pattern;

/**
 * Adds an "Auto Rune Combine" button to the "Runic Pedestal" menu. Modeled closely on the reference
 * mod's AutoRuneCombine/RuneCombineRules/RuneCombineSequence: fixed slots and timings copied as-is,
 * since they're plain Hypixel menu layout data with nothing to do with the stealer code.
 *
 * Flow per combine (FIND -> SECOND -> COMBINE -> WAIT -> COLLECT):
 *  1) Find an inventory stack whose name (color codes stripped) contains "Rune", not "III" (max
 *     tier), with count > 1. Shift-click it into the input slot (19).
 *  2) Shift-click the same stack again (its second copy).
 *  3) Click the Combine button (slot 13).
 *  4) Poll (up to 31 times, 200ms apart) until the input slot empties, meaning the combine finished.
 *  5) Shift-click the result slot (31) to collect the upgraded rune, then look for the next one.
 * Stops on its own after 10 seconds without a successful click (stuck menu / nothing left to combine),
 * and whenever the menu or player changes. UAYOR: repeats on its own while toggled on.
 */
public final class AutoRuneCombine {
    private static final String MENU_TITLE = "Runic Pedestal";
    private static final int COMBINE_SLOT = 13;
    private static final int INPUT_SLOT = 19;
    private static final int RESULT_SLOT = 31;
    private static final long STEP_DELAY_MS = 200L;
    private static final long COLLECT_DELAY_MS = 500L;
    private static final int MAX_INPUT_POLLS = 31;
    private static final long STALL_TIMEOUT_MS = 10_000L;
    private static final Pattern RUNE_WORD = Pattern.compile("rune");

    private enum Phase { FIND, SECOND, COMBINE, WAIT, COLLECT }

    private record RuneCandidate(int slot, String name) {}

    private static boolean active;
    private static Phase phase = Phase.FIND;
    private static int selectedSlot = -1;
    private static int pollsLeft;
    private static long nextAt;
    private static long lastClickAt;
    private static ThemedButton button;

    private AutoRuneCombine() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register(AutoRuneCombine::onScreenInit);
        ClientTickEvents.END_CLIENT_TICK.register(AutoRuneCombine::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> stop());
    }

    private static void onScreenInit(Minecraft mc, Screen screen, int width, int height) {
        if (!Config.get().autoRuneCombine || !(screen instanceof AbstractContainerScreen<?> container)) {
            return;
        }
        if (!isValidMenu(container)) {
            return;
        }
        ThemedButton widget = ThemedButton.of(screen.width / 2 - 86, 20, 172, 20, label(), btn -> toggle(container));
        widget.risky();
        button = widget;
        Screens.getWidgets(screen).add(widget);
    }

    private static boolean isValidMenu(AbstractContainerScreen<?> screen) {
        return MENU_TITLE.equals(screen.getTitle().getString()) && screen.getMenu().slots.size() >= 90;
    }

    private static void toggle(AbstractContainerScreen<?> screen) {
        if (active) {
            stop();
            return;
        }
        if (!isValidMenu(screen) || !screen.getMenu().getCarried().isEmpty()) {
            Chat.warn("Clear your cursor before starting Rune Combining.");
            return;
        }
        active = true;
        phase = Phase.FIND;
        selectedSlot = -1;
        pollsLeft = 0;
        nextAt = 0L;
        lastClickAt = System.currentTimeMillis();
        updateButton();
        Chat.info("\u00a7aStarting Rune Combining!");
    }

    private static void stop() {
        active = false;
        phase = Phase.FIND;
        selectedSlot = -1;
        updateButton();
    }

    private static void updateButton() {
        if (button != null) {
            button.setMessage(net.minecraft.network.chat.Component.literal(label()));
        }
    }

    private static String label() {
        return active ? "\u00a7cStop Auto Rune Combine" : "Auto Rune Combine";
    }

    private static void tick(Minecraft mc) {
        if (!active) {
            return;
        }
        Screen screen = mc.gui.screen();
        if (mc.player == null || mc.gameMode == null || !(screen instanceof AbstractContainerScreen<?> container)
                || !isValidMenu(container) || !container.getMenu().getCarried().isEmpty()) {
            stop();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastClickAt >= STALL_TIMEOUT_MS) {
            Chat.warn("Stopped Rune Combining (nothing happened for 10s).");
            stop();
            return;
        }
        if (now < nextAt) {
            return;
        }

        AbstractContainerMenu menu = container.getMenu();
        int extra = Math.max(0, Math.min(200, Config.get().autoRuneCombineExtraDelayMs));

        switch (phase) {
            case FIND -> {
                RuneCandidate candidate = findNextRune(menu);
                if (candidate == null) {
                    Chat.info("\u00a7aFinished Rune Combining!");
                    stop();
                    return;
                }
                if (click(mc, menu, candidate.slot(), true)) {
                    selectedSlot = candidate.slot();
                    phase = Phase.SECOND;
                    nextAt = now + STEP_DELAY_MS + extra;
                    lastClickAt = now;
                }
            }
            case SECOND -> {
                if (click(mc, menu, selectedSlot, true)) {
                    phase = Phase.COMBINE;
                    nextAt = now + STEP_DELAY_MS + extra;
                    lastClickAt = now;
                }
            }
            case COMBINE -> {
                if (click(mc, menu, COMBINE_SLOT, false)) {
                    phase = Phase.WAIT;
                    pollsLeft = MAX_INPUT_POLLS;
                    nextAt = now + STEP_DELAY_MS + extra;
                    lastClickAt = now;
                }
            }
            case WAIT -> {
                boolean stillCombining = INPUT_SLOT < menu.slots.size() && menu.slots.get(INPUT_SLOT).hasItem();
                if (stillCombining && pollsLeft > 0) {
                    pollsLeft--;
                    nextAt = now + STEP_DELAY_MS;
                    return;
                }
                phase = Phase.COLLECT;
                if (click(mc, menu, RESULT_SLOT, true)) {
                    phase = Phase.FIND;
                    nextAt = now + COLLECT_DELAY_MS + extra;
                    lastClickAt = now;
                }
            }
            case COLLECT -> {
                // Only reached if the slot-31 click above didn't go through; retry next tick.
                if (click(mc, menu, RESULT_SLOT, true)) {
                    phase = Phase.FIND;
                    nextAt = now + COLLECT_DELAY_MS + extra;
                    lastClickAt = now;
                }
            }
        }
    }

    /** First inventory stack whose stripped name contains "rune" but not "iii", with 2+ copies. */
    private static RuneCandidate findNextRune(AbstractContainerMenu menu) {
        for (Slot slot : menu.slots) {
            if (slot.getItem().getCount() <= 1) {
                continue;
            }
            String name = MenuText.normalize(slot.getItem().getHoverName().getString());
            if (RUNE_WORD.matcher(name).find() && !name.contains("iii")) {
                return new RuneCandidate(slot.index, name);
            }
        }
        return null;
    }

    private static boolean click(Minecraft mc, AbstractContainerMenu menu, int slot, boolean shift) {
        if (mc.gameMode == null || mc.player == null) {
            return false;
        }
        mc.gameMode.handleContainerInput(menu.containerId, slot,
                0, shift ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP, mc.player);
        return true;
    }
}
