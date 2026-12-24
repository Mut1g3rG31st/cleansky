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
 * Modeled on the reference mod's Mastery.java: targets come from block-update packets (yellow wool
 * appears = new target, turns red 3 s later; anything else removes it), first-come first-served. The
 * bow is drawn and released once it is fully charged (BowItem power 1.0), the target turns red in
 * the time the arrow needs plus a small reserve, and the view has settled on it. <b>Different from the original</b>
 * (user request): that one always lets go 330 ms before red, so far shots landed after it. Aim point (block centre + 0.92
 * up) and rotation values (95 ms, 720 deg/s, 0.15 deg) are the original's.
 * Simplified: the release is not confirmed by the server (the original waits for its packet receipt
 * and pauses if it never comes); the target is dropped right after the release instead.
 */
public final class Mastery {
    private static final double AIM_OFFSET_Y = 0.92;
    private static final long TURNS_RED_MS = 3000L;
    /** The arrow should land this long before red; covers the tick it takes to let go and a slow frame. */
    private static final long LAND_BEFORE_RED_MS = 150L;

    private record Target(BlockPos pos, long turnsRedAtMs) {}

    private static final PlayerController.Feature feature =
            PlayerController.feature("Mastery", Mastery::isMasteryActive, 10);
    private static final ArrayDeque<Target> targets = new ArrayDeque<>();
    private static final Set<BlockPos> seen = new HashSet<>();

    private static boolean isPaused;
    private static boolean isActive;

    private Mastery() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(Mastery::tick);
        dev.cleansky.util.BlockUpdates.register(Mastery::onBlockUpdate);
    }

    /** Same as the original's onBlockUpdate. */
    private static void onBlockUpdate(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        if (!isMasteryActive()) {
            return;
        }
        if (state.is(Blocks.WOOL.yellow())) {
            if (seen.add(pos)) {
                targets.addLast(new Target(pos, System.currentTimeMillis() + TURNS_RED_MS));
            }
        } else if (!state.is(Blocks.WOOL.red())) {
            seen.remove(pos);
            targets.removeIf(t -> t.pos().equals(pos));
        }
    }

    private static boolean isMasteryActive() {
        return Config.get().fullyAutomaticMastery && AutoDojo.isChallengeActive(AutoDojo.Challenge.MASTERY);
    }

    private static void reset() {
        feature.cancel();
        targets.clear();
        seen.clear();
        isPaused = false;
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
                AutoDojo.setSubtitle("\u00a77[\u00a7cPAUSED\u00a77]");
            } else {
                AutoDojo.setSubtitle("\u00a77[\u00a7cSneak to pause\u00a77]");
            }
        }
        if (isPaused) {
            feature.pressUse(false);
            return;
        }

        pruneChangedTargets(mc);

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
            feature.clearAim();
            return;
        }

        boolean settled = feature.rotateTo(aimYaw(player, target.pos()), aimPitch(player, target.pos()), 95, 720.0F, 0.15F, 0.0F);

        if (!player.isUsingItem()) {
            feature.pressUse(true);
            return;
        }
        float power = net.minecraft.world.item.BowItem.getPowerForTime(player.getTicksUsingItem());
        long untilRed = target.turnsRedAtMs() - System.currentTimeMillis();
        if (power >= 1.0F && untilRed < releaseBeforeRed(player, target.pos()) && settled) {
            feature.pressUse(false);
            targets.pollFirst();
            seen.remove(target.pos());
            feature.clearAim();
        }
    }

    /** Flight time of a full-power arrow (3 blocks per tick, 1% drag) plus your ping and the reserve. */
    static long releaseBeforeRed(LocalPlayer player, BlockPos pos) {
        double distance = player.getEyePosition().distanceTo(targetPoint(pos));
        int ticks = 0;
        for (double speed = 3.0, way = 0; way < distance && ticks < 60; speed *= 0.99) {
            way += speed;
            ticks++;
        }
        return ticks * 50L + Math.clamp(AutoDojo.ping(), 0, 500) + LAND_BEFORE_RED_MS;
    }

    private static int findBowSlot(LocalPlayer player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.BOW)) {
                return i;
            }
        }
        return -1;
    }

    /** Like the original's queue head check: drop targets that are no longer yellow or red wool. */
    private static void pruneChangedTargets(Minecraft mc) {
        targets.removeIf(t -> {
            boolean stillValid = mc.level.getBlockState(t.pos()).is(Blocks.WOOL.yellow())
                    || mc.level.getBlockState(t.pos()).is(Blocks.WOOL.red());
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
