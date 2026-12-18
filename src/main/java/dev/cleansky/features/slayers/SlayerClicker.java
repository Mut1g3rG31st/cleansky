package dev.cleansky.features.slayers;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.util.ClickCadence;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Slayer Clicker: while you hold left click with a slayer weapon (see {@link SlayerWeapons}), it
 * clicks for you at the configured CPS (5-20, default 10). Same conditions as the reference mod:
 * player alive, window focused, no screen open; paused briefly while Auto Soulcry right-clicks.
 *
 * <p>Simplification: like the Dojo clicker, a click counts as delivered as soon as it is made
 * (the original waits for a network receipt).
 */
public final class SlayerClicker {
    private static long suppressUntilNs;
    private static final PlayerController.Feature feature =
            PlayerController.feature("SlayerClicker", SlayerClicker::eligible, 0);
    private static final ClickCadence cadence = new ClickCadence();

    private SlayerClicker() {}

    public static void init() {
        ClientTickEvents.START_CLIENT_TICK.register(SlayerClicker::tick);
    }

    /** Pauses the clicker (Auto Soulcry uses this for 160 ms around its right-click). */
    public static void suppressForMs(long ms) {
        suppressUntilNs = Math.max(suppressUntilNs, System.nanoTime() + Math.max(0, ms) * 1_000_000L);
        feature.cancel();
    }

    private static boolean eligible() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !Config.get().slayerClickerEnabled || !player.isAlive() || !mc.isWindowActive()
                || mc.gui.screen() != null) {
            return false;
        }
        ItemStack stack = player.getMainHandItem();
        return !stack.isEmpty() && System.nanoTime() >= suppressUntilNs && SlayerWeapons.matches(stack.getHoverName().getString());
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || !eligible() || !mc.options.keyAttack.isDown()) {
            feature.cancel();
            cadence.reset();
            return;
        }
        cadence.tick(Math.max(5, Math.min(20, Config.get().slayerClickerCps)));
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
