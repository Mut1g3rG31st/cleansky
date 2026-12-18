package dev.cleansky.features.dojo;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.dojo.DojoPauseInput;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Mastery discipline: aim at the yellow-wool target that appears, draw the bow, release, repeat.
 * Modeled on the reference mod's Mastery.java, with two deliberate simplifications (both explained to
 * the user before this was built):
 *  - Target detection polls nearby blocks every few ticks instead of reacting to block-update packets
 *    via a mixin (same 3-second target lifetime, same yellow/red wool check).
 *  - Draw/release uses a simple "hold until fully charged, then release" timer instead of the
 *    reference mod's nanosecond-precise, network-packet-confirmed release timing.
 * Aim target point (block center + 0.92 up) and the rotateTo tuning (95ms, 720deg/s, 0.15 tolerance)
 * are copied as-is from the reference mod.
 */
public final class Mastery {
    private static final double AIM_OFFSET_Y = 0.92;
    private static final int SCAN_RADIUS = 10;
    private static final int SCAN_INTERVAL_TICKS = 4;
    private static final long TARGET_LIFETIME_MS = 3000L;
    /** Vanilla full bow charge is ~20 ticks; this is deliberately not sub-tick precise (see class doc). */
    private static final int FULL_DRAW_TICKS = 20;

    private record Target(BlockPos pos, long expiresAtMs) {}

    private static final PlayerController.Feature feature =
            PlayerController.feature("Mastery", Mastery::isMasteryActive, 10);
    private static final ArrayDeque<Target> targets = new ArrayDeque<>();
    private static final Set<BlockPos> seen = new HashSet<>();

    private static boolean isPaused;
    private static boolean isActive;
    private static int scanCooldown;
    private static int drawStartTick = -1;

    private Mastery() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(Mastery::tick);
    }

    private static boolean isMasteryActive() {
        return Config.get().fullyAutomaticMastery && AutoDojo.isChallengeActive(AutoDojo.Challenge.MASTERY);
    }

    private static void reset() {
        feature.cancel();
        targets.clear();
        seen.clear();
        isPaused = false;
        drawStartTick = -1;
        if (isActive) {
            AutoDojo.setSubtitle("");
        }
        isActive = false;
        DojoPauseInput.reset();
    }

    private static void tick(Minecraft mc) {
        if (!isMasteryActive()) {
            if (isActive) {
                reset();
            }
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            reset();
            return;
        }
        isActive = true;
        feature.capture();

        if (AutoDojo.isAutomationBlockedByScreen()) {
            feature.pressUse(false);
            return;
        }

        if (AutoDojo.getSubtitle().isEmpty() && !isPaused) {
            AutoDojo.setSubtitle("\u00a77[\u00a7cSneak to pause\u00a77]");
        }
        if (DojoPauseInput.consumeSneakTap()) {
            isPaused = !isPaused;
            if (isPaused) {
                feature.pressUse(false);
                drawStartTick = -1;
                AutoDojo.setSubtitle("\u00a77[\u00a7cPAUSED\u00a77]");
            } else {
                AutoDojo.setSubtitle("\u00a77[\u00a7cSneak to pause\u00a77]");
            }
        }
        if (isPaused) {
            feature.pressUse(false);
            return;
        }

        scanForTargets(mc, player);
        pruneExpiredTargets(mc);

        PlayerController.HotbarResult hotbar = feature.selectHotbar(findBowSlot(player));
        if (hotbar == PlayerController.HotbarResult.BLOCKED) {
            feature.pressUse(false);
            return;
        }
        if (hotbar == PlayerController.HotbarResult.SWAPPED) {
            return; // give the client a tick to reflect the new selected slot
        }

        Target target = targets.peekFirst();
        if (target == null) {
            feature.pressUse(false);
            drawStartTick = -1;
            feature.clearAim();
            return;
        }

        feature.rotateTo(aimYaw(player, target.pos()), aimPitch(player, target.pos()), 95, 720.0F, 0.15F, 0.0F);

        if (!player.isUsingItem()) {
            feature.pressUse(true);
            drawStartTick = player.tickCount;
            return;
        }
        if (drawStartTick >= 0 && player.tickCount - drawStartTick >= FULL_DRAW_TICKS) {
            feature.pressUse(false);
            drawStartTick = -1;
            targets.pollFirst();
            seen.remove(target.pos());
            feature.clearAim();
        }
    }

    private static int findBowSlot(LocalPlayer player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.BOW)) {
                return i;
            }
        }
        return -1;
    }

    private static void scanForTargets(Minecraft mc, LocalPlayer player) {
        if (scanCooldown-- > 0) {
            return;
        }
        scanCooldown = SCAN_INTERVAL_TICKS;
        BlockPos center = player.blockPosition();
        long expiresAt = System.currentTimeMillis() + TARGET_LIFETIME_MS;
        for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx++) {
            for (int dy = -SCAN_RADIUS; dy <= SCAN_RADIUS; dy++) {
                for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (seen.contains(pos)) {
                        continue;
                    }
                    if (mc.level.getBlockState(pos).is(Blocks.WOOL.yellow())) {
                        seen.add(pos);
                        targets.addLast(new Target(pos, expiresAt));
                    }
                }
            }
        }
    }

    private static void pruneExpiredTargets(Minecraft mc) {
        long now = System.currentTimeMillis();
        targets.removeIf(t -> {
            boolean stillValid = (mc.level.getBlockState(t.pos()).is(Blocks.WOOL.yellow())
                    || mc.level.getBlockState(t.pos()).is(Blocks.WOOL.red())) && now < t.expiresAtMs();
            if (!stillValid) {
                seen.remove(t.pos());
            }
            return !stillValid;
        });
    }

    private static Vec3 targetPoint(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + AIM_OFFSET_Y, pos.getZ() + 0.5);
    }

    private static float aimYaw(LocalPlayer player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        Vec3 target = targetPoint(pos);
        double dx = target.x - eye.x;
        double dz = target.z - eye.z;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private static float aimPitch(LocalPlayer player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        Vec3 target = targetPoint(pos);
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        return (float) Math.toDegrees(-Math.atan2(dy, dist));
    }
}
