package dev.cleansky.features.jerry;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

import java.util.regex.Pattern;

/**
 * Jerry Box Opener: while toggled on (key J by default), right-clicks the Jerry Box in your hand,
 * clicks the "open" button (slot 22) in the box menu and closes it again, repeatedly. Timings copied
 * from the reference mod's JerryBoxOpener / JerryBoxSession: one open request per 1.5 s, 200 ms wait
 * before clicking slot 22, same box-name and menu-title rules.
 */
public final class JerryBoxOpener {
    private static final Pattern COLOR = Pattern.compile("(?i)\u00a7[0-9A-FK-OR]");
    private static final Pattern BOX = Pattern.compile("(?:Green|Blue|Purple|Golden) Jerry Box", Pattern.CASE_INSENSITIVE);

    private static boolean active;

    private static final PlayerController.Feature feature =
            PlayerController.feature("JerryBoxOpener", () -> Config.get().jerryBoxOpenerEnabled && active, 20);

    private static long requestUntil;
    private static long readyAt;
    private static AbstractContainerMenu seenMenu;
    private static boolean useHeld;

    private JerryBoxOpener() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(JerryBoxOpener::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> {
            active = false;
            reset();
        });
    }

    /** Starts/stops opening (key J or /cs jerryopener, like the original's /jerryopener). */
    public static void toggle() {
        active = !active;
        reset();
        Chat.info("\u00a7aJerry Box Opener: " + (active ? "\u00a7aEnabled!" : "\u00a7cDisabled!"));
    }

    private static void reset() {
        requestUntil = 0;
        readyAt = 0;
        seenMenu = null;
        if (useHeld) {
            feature.pressUse(false);
            useHeld = false;
        }
        feature.cancel();
    }

    private static boolean isBox(String name) {
        return BOX.matcher(COLOR.matcher(name).replaceAll("").trim()).matches();
    }

    private static boolean isMenu(String title) {
        String t = COLOR.matcher(title).replaceAll("").trim();
        return t.equalsIgnoreCase("Open a Jerry Box") || t.equalsIgnoreCase("Jerry Box") || BOX.matcher(t).matches();
    }

    private static void tick(Minecraft mc) {
        while (KeyBinds.JERRY_BOX_OPENER.consumeClick()) {
            if (Config.get().jerryBoxOpenerEnabled) {
                toggle();
            }
        }
        LocalPlayer player = mc.player;
        if (!Config.get().jerryBoxOpenerEnabled || !active || player == null || mc.level == null || !mc.isWindowActive()) {
            if (seenMenu != null || useHeld) {
                reset();
            }
            return;
        }
        if (useHeld) {
            // release the one-tick right-click from last tick
            feature.pressUse(false);
            useHeld = false;
        }
        long now = System.currentTimeMillis();
        Screen screen = mc.gui.screen();
        if (screen == null) {
            seenMenu = null;
            if (now >= requestUntil && !player.getMainHandItem().isEmpty()
                    && isBox(player.getMainHandItem().getHoverName().getString())) {
                feature.capture();
                feature.pressUse(true);
                useHeld = true;
                requestUntil = now + 1500L;
            }
            return;
        }
        if (!(screen instanceof AbstractContainerScreen<?> container)
                || !(container.getMenu() instanceof ChestMenu menu)
                || player.containerMenu != menu
                || !isMenu(container.getTitle().getString())) {
            seenMenu = null;
            return;
        }
        if (seenMenu != menu) {
            seenMenu = menu;
            readyAt = now + 200L;
        }
        requestUntil = 0;
        if (now < readyAt || mc.gameMode == null || menu.slots.size() <= 22) {
            return;
        }
        Slot button = menu.slots.get(22);
        if (button.container == player.getInventory() || button.getItem().isEmpty() || !menu.getCarried().isEmpty()) {
            return;
        }
        mc.gameMode.handleContainerInput(menu.containerId, 22, 0, ContainerInput.PICKUP, player);
        player.closeContainer();
        seenMenu = null;
    }
}
