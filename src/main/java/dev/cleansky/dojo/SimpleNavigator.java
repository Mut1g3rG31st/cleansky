package dev.cleansky.dojo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Walks a feature's player to a target: turns toward the next point of the way, holds forward and sprint, jumps where the
 * way needs it. The way comes from {@link PathWalker} (around walls, over slabs, stairs and gaps), the counterpart of
 * the reference mod's WalkToController / MeleeNavigator; those are tuned further for fighting. With the
 * edge guard on, it stays off edges, doesn't jump gaps and doesn't step where there's no floor. If there is no way,
 * it walks straight at the target like before.
 */
public final class SimpleNavigator {
    private static final double ARRIVE_DISTANCE = 2.2;
    private static final double SPRINT_DISTANCE = 4.0;
    private static final float TURN_FIRST = 55.0F;

    private final PathWalker walker = new PathWalker();

    public void reset() {
        walker.reset();
    }

    public PathWalker walker() {
        return walker;
    }

    /** Call every tick while walking. Returns true once close enough to the target to stop and act. */
    public boolean walkToward(PlayerController.Feature feature, Vec3 target) {
        return walkToward(feature, target, ARRIVE_DISTANCE, false);
    }

    /** Like walkToward(feature, target), with a custom arrival distance and an optional edge guard. */
    public boolean walkToward(PlayerController.Feature feature, Vec3 target, double arriveDistance, boolean edgeSafe) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !feature.getOwnsInput()) {
            return false;
        }
        PathWalker.Step step = walker.steer(target, arriveDistance,
                edgeSafe ? PathFinder.Options.EDGE_SAFE : PathFinder.Options.NORMAL);
        switch (step.status()) {
            case ARRIVED -> {
                stop(feature);
                return true;
            }
            case SEARCHING -> stop(feature);
            case MOVING -> press(feature, step.aim(), step.forward(), step.jump(), target, edgeSafe, player.getXRot());
            case FAILED -> press(feature, target, true, false, target, edgeSafe, player.getXRot());
        }
        return false;
    }

    /** Turns to the point and walks. */
    public void press(PlayerController.Feature feature, Vec3 aim, boolean forward, boolean jump, Vec3 target, boolean edgeSafe,
                      float pitch) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Vec3 pos = player.position();
        double dx = aim.x - pos.x;
        double dz = aim.z - pos.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        float yaw = distance < 0.05 ? player.getYRot() : PathWalker.yawTo(pos, aim);
        feature.rotateTo(yaw, pitch, 100, 360.0F, 0.5F, 0.0F);
        float error = Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - player.getYRot()));
        boolean go = forward && (error < TURN_FIRST || !player.onGround());
        if (go && edgeSafe && player.onGround() && distance > 0.05) {
            // the way you'd really walk: where you look, not where the point is
            double look = Math.toRadians(player.getYRot());
            go = hasFloorAhead(mc.level, pos, -Math.sin(look), Math.cos(look));
        }
        double left = Math.hypot(target.x - pos.x, target.z - pos.z);
        double speed = player.getDeltaMovement().horizontalDistance();
        if (go && player.onGround() && speed > 0.3 && left < speed * 3) {
            go = false; // very fast (speed boosts): let go early instead of sliding past the target
        }
        feature.setKeyDown(mc.options.keyUp, go);
        feature.setKeyDown(mc.options.keySprint, go && left > SPRINT_DISTANCE);
        feature.setKeyDown(mc.options.keyJump, jump && (error < 35.0F || player.isInWater()));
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
