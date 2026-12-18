package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.util.MenuText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

import java.util.Set;

/**
 * /cs bz sell (or "sacks"): opens the Bazaar, clicks "Sell Inventory/Sacks Now", confirms the dialog,
 * reports what the server said. UAYOR: this clicks several menu steps on its own without further
 * input from the player, which is the kind of thing Hypixel's rules call automation.
 *
 * Button and message texts below are taken as-is from a legitimate (non-malicious) part of the
 * reference mod this project is modeled on, so they should match the current Bazaar menu exactly.
 */
public final class BazaarAutoSell {
    private static final Set<String> SELL_BUTTON = Set.of("sell inventory now", "sell inventory");
    private static final Set<String> SELL_SACKS_BUTTON = Set.of("sell sacks now", "sell sacks");
    private static final Set<String> CONFIRM_BUTTON = Set.of(
            "selling whole inventory", "sell whole inventory", "sell inventory now",
            "confirm sell inventory", "selling whole sacks", "confirm sell sacks");
    private static final String EMPTY_MESSAGE = "[bazaar] you don't have anything to sell";
    private static final int TIMEOUT_TICKS = 140;

    private static boolean active;
    private static boolean sacks;
    private static int ticksWaiting;
    private static boolean clickedMain;

    private BazaarAutoSell() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(BazaarAutoSell::tick);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> onMessage(message.getString()));
    }

    public static boolean isBusy() {
        return active;
    }

    /** Starts the flow. sellSacks selects "Sell Sacks Now" instead of "Sell Inventory Now". */
    public static void start(boolean sellSacks) {
        if (active || !Config.get().bazaarAutoSell) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) {
            return;
        }
        active = true;
        sacks = sellSacks;
        ticksWaiting = 0;
        clickedMain = false;
        mc.getConnection().sendCommand("bz");
    }

    private static void stop() {
        active = false;
    }

    private static void onMessage(String text) {
        if (!active) {
            return;
        }
        String normalized = MenuText.normalize(text).stripTrailing();
        if (normalized.endsWith("!")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.equals(EMPTY_MESSAGE)) {
            Chat.info("\u00a77Nothing to sell.");
            stop();
        } else if (normalized.equals("items sold")) {
            Chat.info("\u00a7aSold!");
            stop();
        }
    }

    private static void tick(Minecraft mc) {
        if (!active) {
            return;
        }
        if (mc.player == null || mc.getConnection() == null) {
            stop();
            return;
        }
        if (++ticksWaiting > TIMEOUT_TICKS) {
            Chat.warn("Timed out waiting for the Bazaar menu.");
            stop();
            return;
        }
        Screen screen = mc.gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?> container)) {
            return;
        }
        AbstractContainerMenu menu = container.getMenu();
        Set<String> wanted = clickedMain ? CONFIRM_BUTTON : (sacks ? SELL_SACKS_BUTTON : SELL_BUTTON);
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            if (slot.getItem().isEmpty()) {
                continue;
            }
            String name = MenuText.normalize(slot.getItem().getHoverName().getString());
            if (wanted.contains(name)) {
                if (mc.gameMode != null) {
                    mc.gameMode.handleContainerInput(menu.containerId, i, 0, ContainerInput.PICKUP, mc.player);
                }
                if (!clickedMain) {
                    clickedMain = true;
                    ticksWaiting = 0;
                } else {
                    // Confirmed. The server now either sends "items sold" or the empty-sell message;
                    // onMessage() will stop() us. Keep waiting a little in case no message arrives.
                    ticksWaiting = TIMEOUT_TICKS - 20;
                }
                return;
            }
        }
    }
}
