package dev.cleansky.features.slayers;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/**
 * Auto Soulcry: while you attack (hold left click) with a Voidwalker/Voidedge/Vorpal/Atomsplit
 * Katana, it right-clicks once to trigger Soulcry, at most once per second. Same timing as the
 * reference mod's AutoSoulcry: armed one tick ahead, never in the tick you switched hotbar slot,
 * and the Slayer Clicker pauses 160 ms around the right-click.
 *
 * <p>Simplification: the original waits for a network receipt before counting the use; here the
 * one-second cooldown starts when the right-click is made.
 */
public final class AutoSoulcry {
    private enum State { IDLE, PENDING }

    private static State state = State.IDLE;
    private static long pendingAtTick = -1;
    private static long lastSwapTick = -2;
    private static int lastSlot = -1;
    private static long lastArmTick = -10;
    private static long lastUseMs;
    private static ClientLevel world;
    private static final PlayerController.Feature feature =
            PlayerController.feature("AutoSoulcry", AutoSoulcry::enabled, 50);

    private AutoSoulcry() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> resetSession());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> resetSession());
        ClientTickEvents.START_CLIENT_TICK.register(AutoSoulcry::trackSlot);
        ClientTickEvents.END_CLIENT_TICK.register(AutoSoulcry::tick);
    }

    static boolean isValidKatana(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        String clean = stack.getHoverName().getString().replaceAll("(?i)\u00a7[0-9A-FK-OR]", "").toLowerCase(Locale.ROOT);
        return clean.contains("voidwalker katana") || clean.contains("voidedge katana")
                || clean.contains("vorpal katana") || clean.contains("atomsplit katana");
    }

    private static boolean enabled() {
        Minecraft mc = Minecraft.getInstance();
        return Config.get().autoSoulcryEnabled && mc.player != null && mc.player.isAlive() && mc.gui.screen() == null
                && mc.isWindowActive() && mc.options.keyAttack.isDown() && isValidKatana(mc.player.getMainHandItem());
    }

    private static void reset() {
        feature.cancel();
        state = State.IDLE;
        pendingAtTick = -1;
    }

    private static void resetSession() {
        reset();
        world = null;
        lastUseMs = 0;
        lastSlot = -1;
        lastSwapTick = -2;
        lastArmTick = -10;
    }

    private static void trackSlot(Minecraft mc) {
        ClientLevel level = mc.level;
        if (world != level) {
            resetSession();
            world = level;
        }
        LocalPlayer player = mc.player;
        if (player != null && level != null) {
            int slot = player.getInventory().getSelectedSlot();
            if (slot != lastSlot) {
                lastSlot = slot;
                lastSwapTick = level.getGameTime();
            }
        }
    }

    private static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !enabled()) {
            reset();
            return;
        }
        long tick = level.getGameTime();
        if (state == State.IDLE) {
            if (lastArmTick == tick || System.currentTimeMillis() < lastUseMs + 1000) {
                return;
            }
            feature.capture();
            if (!feature.getOwnsInput()) {
                return;
            }
            pendingAtTick = tick + 1;
            lastArmTick = tick;
            state = State.PENDING;
        }
        if (tick < pendingAtTick) {
            return;
        }
        if (lastSwapTick < tick && System.currentTimeMillis() >= lastUseMs + 1000) {
            SlayerClicker.suppressForMs(160);
            feature.capture();
            if (feature.useItem()) {
                lastUseMs = System.currentTimeMillis();
            }
        }
        reset();
    }
}
