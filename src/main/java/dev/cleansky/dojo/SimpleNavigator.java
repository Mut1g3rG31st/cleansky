package dev.cleansky.dojo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Walks the player toward a target position: turns to face it, holds forward (and sprint, if far
 * enough away), and jumps if it hasn't made progress in a while. This replaces the reference mod's
 * WalkingPathfinder/GroundTerrain/MeleeSession/WalkToController subsystem (7,864 lines of tuned corner
 * recovery, stuck detection, connector-jump logic and ground-material path costs) with a plain
 * straight-line walk. It reaches the same practical goal (get to the target) for the open, mostly flat
 * Dojo arenas, but has none of that tuning, so it won't navigate tricky terrain as gracefully.
 */
public final class SimpleNavigator {
    private static final double ARRIVE_DISTANCE = 2.2;
    private static final double SPRINT_DISTANCE = 4.0;
    private static final double STUCK_DISTANCE_SQ = 0.03 * 0.03;
    private static final long STUCK_CHECK_MS = 600L;
    private static final long JUMP_COOLDOWN_MS = 800L;

    private Vec3 lastPos;
    private long lastStuckCheckAt;
    private long nextJumpAllowedAt;

    public void reset() {
        lastPos = null;
        lastStuckCheckAt = 0L;
        nextJumpAllowedAt = 0L;
    }

    /** Call every tick while walking. Returns true once close enough to the target to stop and act. */
    public boolean walkToward(PlayerController.Feature feature, Vec3 target) {
        return walkToward(feature, target, ARRIVE_DISTANCE, false);
    }

    /**
     * Like walkToward(feature, target), with a custom arrival distance and an optional edge guard:
     * with edgeSafe on, it refuses to step forward if there's no floor in the next ~0.9 blocks
     * (checks one and two blocks down), so it won't walk you off a platform. Returns true when
     * arrived, false while walking or while blocked by an edge.
     */
    public boolean walkToward(PlayerController.Feature feature, Vec3 target, double arriveDistance, boolean edgeSafe) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !feature.getOwnsInput()) {
            return false;
        }

        Vec3 pos = player.position();
        double dx = target.x - pos.x;
        double dz = target.z - pos.z;
        double distance = Math.sqrt(dx * dx + dz * dz);

        if (distance <= arriveDistance) {
            stop(feature);
            return true;
        }

        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        feature.rotateTo(yaw, player.getXRot(), 100, 360.0F, 2.0F, 0.0F);
        if (edgeSafe && !hasFloorAhead(mc.level, pos, dx / distance, dz / distance)) {
            stop(feature);
            return false;
        }
        feature.setKeyDown(mc.options.keyUp, true);
        feature.setKeyDown(mc.options.keySprint, distance > SPRINT_DISTANCE);

        long now = System.currentTimeMillis();
        if (lastPos == null || now - lastStuckCheckAt >= STUCK_CHECK_MS) {
            if (lastPos != null && lastPos.distanceToSqr(pos) < STUCK_DISTANCE_SQ && now >= nextJumpAllowedAt) {
                feature.setKeyDown(mc.options.keyJump, true);
                nextJumpAllowedAt = now + JUMP_COOLDOWN_MS;
            } else {
                feature.setKeyDown(mc.options.keyJump, false);
            }
            lastPos = pos;
            lastStuckCheckAt = now;
        }
        return false;
    }

    /** True if there's a solid block under the spot ~0.9 blocks ahead (one or two blocks down). */
    public static boolean hasFloorAhead(ClientLevel level, Vec3 pos, double dirX, double dirZ) {
        if (level == null) {
            return false;
        }
        BlockPos ahead = BlockPos.containing(pos.x + dirX * 0.9, pos.y - 0.5, pos.z + dirZ * 0.9);
        return isSolid(level, ahead) || isSolid(level, ahead.below());
    }

    private static boolean isSolid(ClientLevel level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos, CollisionContext.empty()).isEmpty();
    }

    public void stop(PlayerController.Feature feature) {
        Minecraft mc = Minecraft.getInstance();
        feature.setKeyDown(mc.options.keyUp, false);
        feature.setKeyDown(mc.options.keySprint, false);
        feature.setKeyDown(mc.options.keyJump, false);
    }
}
