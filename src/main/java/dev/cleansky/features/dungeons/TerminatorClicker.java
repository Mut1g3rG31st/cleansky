package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.util.ClickCadence;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

import java.util.Locale;

/**
 * Terminator Clicker: while you hold right click with a Terminator (a bow named "...Terminator..."),
 * it left-clicks at the configured CPS (5-20, default 5) to fire the Salvation ability. Same
 * conditions as the reference mod's TerminatorClicker: alive, window focused, mouse grabbed,
 * no screen open.
 *
 * <p>Simplification: a click counts as delivered as soon as it is made (no network receipt).
 */
public final class TerminatorClicker {
    private static final PlayerController.Feature feature =
            PlayerController.feature("TerminatorClicker", TerminatorClicker::eligible, 0);
    private static final ClickCadence cadence = new ClickCadence();

    private TerminatorClicker() {}

    public static void init() {
        ClientTickEvents.START_CLIENT_TICK.register(TerminatorClicker::tick);
    }

    private static boolean eligible() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !Config.get().terminatorClickerEnabled || !player.isAlive() || !mc.isWindowActive()
                || mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) {
            return false;
        }
        ItemStack stack = player.getMainHandItem();
        return !stack.isEmpty() && stack.getItem() instanceof BowItem
                && stack.getHoverName().getString().replaceAll("(?i)\u00a7[0-9A-FK-OR]", "").toLowerCase(Locale.ROOT).contains("terminator");
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || !eligible() || !mc.options.keyUse.isDown()) {
            feature.cancel();
            cadence.reset();
            return;
        }
        cadence.tick(Math.max(5, Math.min(20, Config.get().terminatorClickerCps)));
        if (!cadence.ready()) {
            return;
        }
        feature.capture();
        if (!feature.getOwnsInput()) {
            return;
        }
        Entity target = mc.hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;
        if (target != null && target.isAlive() && !target.isRemoved()) {
            feature.attack(target);
        } else {
            player.resetAttackStrengthTicker();
            player.swing(InteractionHand.MAIN_HAND);
        }
        cadence.delivered();
    }
}
