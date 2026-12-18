package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * /cs rotate &lt;yaw&gt; &lt;pitch&gt; [maxStep] [deadzone]: smoothly turns your view to the given
 * direction. Same arguments, limits and messages as the reference mod's RotateCommand: speed =
 * maxStep * 60 deg/s clamped to 1-720 (default step 5), tolerance = deadzone clamped to 0.02-0.5
 * (default 0.15), only from the game or the chat screen.
 *
 * <p>Difference: the original hands the target to its input engine once. CleanSky's simpler
 * PlayerController turns a step per tick, so this keeps turning until the target is reached and
 * stops early if you move the mouse yourself, the window loses focus, a menu opens or 5 s pass.
 */
public final class RotateCommand {
    private static final PlayerController.Feature feature = PlayerController.feature("RotateCommand", () -> true, 90);

    private record Target(float yaw, float pitch, float speed, float tolerance, long startedAt) {}

    private static Target target;
    private static float lastYaw;
    private static float lastPitch;

    private RotateCommand() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(RotateCommand::tick);
    }

    public static int execute(float yaw, float pitch, float step, float deadzone) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.getConnection() == null) {
            return 0;
        }
        float speed = Mth.clamp(step * 60.0F, 1.0F, 720.0F);
        float tolerance = Mth.clamp(deadzone, 0.02F, 0.5F);
        if (step * 60.0F != speed || deadzone != tolerance) {
            Chat.info("\u00a77Controller limits: \u00a7f" + fmt(speed, 1) + "\u00b0/s \u00a77and \u00a7f"
                    + fmt(tolerance, 2) + "\u00b0 \u00a77tolerance.");
        }
        if (!mc.isWindowActive() || !(mc.gui.screen() == null || mc.gui.screen() instanceof ChatScreen)) {
            return 0;
        }
        feature.cancel();
        target = new Target(Mth.wrapDegrees(yaw), Mth.clamp(pitch, -90.0F, 90.0F), speed, tolerance,
                System.currentTimeMillis());
        lastYaw = player.getYRot();
        lastPitch = player.getXRot();
        return 1;
    }

    private static void tick(Minecraft mc) {
        if (target == null) {
            return;
        }
        LocalPlayer player = mc.player;
        boolean movedByUser = player != null
                && (Math.abs(player.getYRot() - lastYaw) > 1.0E-4F || Math.abs(player.getXRot() - lastPitch) > 1.0E-4F);
        if (player == null || !mc.isWindowActive() || movedByUser
                || System.currentTimeMillis() - target.startedAt() > 5000L) {
            stop();
            return;
        }
        if (mc.gui.screen() != null) {
            if (!(mc.gui.screen() instanceof ChatScreen)) {
                stop();
            }
            return; // wait until the chat that sent the command has closed
        }
        feature.capture();
        boolean settled = feature.rotateTo(target.yaw(), target.pitch(), 0, target.speed(), target.tolerance(), 0.0F);
        lastYaw = player.getYRot();
        lastPitch = player.getXRot();
        if (settled) {
            Chat.info("\u00a7aRotating to \u00a7l" + fmt(target.yaw(), 1) + "\u00a77, \u00a7a\u00a7l" + fmt(target.pitch(), 1));
            stop();
        }
    }

    private static void stop() {
        target = null;
        feature.cancel();
    }

    private static String fmt(float v, int digits) {
        return String.format(Locale.US, "%." + digits + "f", v);
    }
}
