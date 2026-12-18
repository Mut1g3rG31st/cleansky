package dev.cleansky.features;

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
 * Adds a toggle button to any Hypixel menu whose title contains the word "fusion" (Rune Fusion,
 * Attribute Fusion, etc.), modeled on the reference mod's AutomaticFusion/AutomaticFusionRules. While
 * on, it repeatedly clicks the "Repeat Previous Fusion" item if present, otherwise plain "Fusion",
 * with a cooldown so it doesn't double-click the same action before the menu updates.
 *
 * UAYOR: this repeatedly clicks on its own while toggled on, same category as the Bazaar automations.
 *
 * Unlike the original, which reads the menu's exact pixel layout via reflection on protected fields
 * (with several possible field names tried as a fallback chain) to place the button flush above the
 * inventory, this places the button at a fixed spot near the top of the screen. Less precise, but it
 * avoids reflection entirely.
 */
public final class AutoFusion {
    private static final Pattern FUSION_TITLE = Pattern.compile("(?i)\\bfusion\\b");
    private static final String REPEAT_ACTION = "repeat previous fusion";
    private static final String FUSION_ACTION = "fusion";
    private static final long STALE_ACTION_RETRY_MS = 1500L;

    private static boolean active;
    private static long nextClickAt;
    private static long lastClickAt;
    private static String lastClickedAction;
    private static ThemedButton button;

    private AutoFusion() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register(AutoFusion::onScreenInit);
        ClientTickEvents.END_CLIENT_TICK.register(AutoFusion::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> reset());
    }

    private static void onScreenInit(Minecraft mc, Screen screen, int width, int height) {
        if (!Config.get().autoFusion || !(screen instanceof AbstractContainerScreen<?> container)) {
            return;
        }
        if (!FUSION_TITLE.matcher(container.getTitle().getString()).find()) {
            return;
        }
        ThemedButton widget = ThemedButton.of(screen.width / 2 - 86, 20, 172, 20, label(), btn -> toggle(container));
        widget.risky();
        button = widget;
        Screens.getWidgets(screen).add(widget);
    }

    private static void toggle(AbstractContainerScreen<?> screen) {
        if (active) {
            stop();
        } else if (isValidScreen(screen)) {
            active = true;
            nextClickAt = 0L;
            lastClickAt = 0L;
            lastClickedAction = null;
            updateButton();
        }
    }

    private static boolean isValidScreen(AbstractContainerScreen<?> screen) {
        return FUSION_TITLE.matcher(screen.getTitle().getString()).find();
    }

    private static void stop() {
        active = false;
        lastClickedAction = null;
        updateButton();
    }

    private static void reset() {
        stop();
        button = null;
    }

    private static void updateButton() {
        if (button != null) {
            button.setMessage(net.minecraft.network.chat.Component.literal(label()));
        }
    }

    private static String label() {
        return active ? "\u00a7cStop Auto Fusion" : "Auto Fusion";
    }

    private static void tick(Minecraft mc) {
        if (!active) {
            return;
        }
        Screen screen = mc.gui.screen();
        if (mc.player == null || mc.gameMode == null
                || !(screen instanceof AbstractContainerScreen<?> container) || !isValidScreen(container)) {
            stop();
            return;
        }
        long now = System.currentTimeMillis();
        if (now < nextClickAt) {
            return;
        }
        AbstractContainerMenu menu = container.getMenu();

        Integer repeatSlot = findSlot(menu, REPEAT_ACTION);
        Integer slot = repeatSlot != null ? repeatSlot : findSlot(menu, FUSION_ACTION);
        String actionName = repeatSlot != null ? REPEAT_ACTION : FUSION_ACTION;

        if (slot == null) {
            lastClickedAction = null;
            lastClickAt = 0L;
            return;
        }
        if (actionName.equals(lastClickedAction) && now - lastClickAt < STALE_ACTION_RETRY_MS) {
            return;
        }
        mc.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.PICKUP, mc.player);
        lastClickedAction = actionName;
        lastClickAt = now;
        int delay = Math.max(50, Math.min(500, Config.get().autoFusionDelayMs));
        nextClickAt = now + delay;
    }

    private static Integer findSlot(AbstractContainerMenu menu, String wantedName) {
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            if (slot.getItem().isEmpty()) {
                continue;
            }
            if (MenuText.normalize(slot.getItem().getHoverName().getString()).equals(wantedName)) {
                return i;
            }
        }
        return null;
    }
}
