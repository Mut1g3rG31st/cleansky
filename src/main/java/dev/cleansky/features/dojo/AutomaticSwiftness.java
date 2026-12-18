package dev.cleansky.features.dojo;

import dev.cleansky.Config;
import dev.cleansky.dojo.DojoPauseInput;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Fully Automatic Swiftness (Dojo; simplified port of the reference mod's AutomaticSwiftness): routes
 * to the latest lime wool target, including 1–3 block gap jumps.
 *
 * <p>Taken from the original: target = the wool block that most recently turned lime within 8 blocks
 * horizontally and 4 blocks vertically; the lime/chiseled-stone block under your feet at the start is
 * ignored for 100 ticks (the nearest other live lime block replaces it); a target is dropped when it
 * stops being lime/orange/red wool or 200 ticks after it turned lime; reached = within 0.26 blocks of
 * the block centre and slower than 0.16; sprint only while facing within 38°; recovery sneak for 5 ticks
 * after a missed jump (more than 1.55 blocks off after 34 ticks in the air); sneak-to-pause with the
 * Dojo subtitle.
 *
 * <p>Simplified (honestly): the original plans routes over the wool grid with a 2,200-line movement
 * planner (jump tuning per gap length, angled steps, overrun projection, backstep). This version walks
 * straight at the target and decides each tick: sprint-jump when the floor ahead ends or the target is
 * higher, brake by sneaking when close. Lime blocks are found by scanning around you each tick instead
 * of from the block-update packets. Expect it to be less precise than the original, especially on long
 * diagonal gaps.
 */
public final class AutomaticSwiftness {
    private static final double REACHED_DISTANCE = 0.26;
    private static final double SETTLED_SPEED = 0.16;
    private static final double SPRINT_YAW_LIMIT = 38.0;
    private static final double WALK_YAW_LIMIT = 18.0;
    private static final double MAX_TARGET_DISTANCE = 8.0;
    private static final double MAX_TARGET_DY = 4.0;
    private static final int STARTUP_IGNORE_TICKS = 100;
    private static final int TARGET_EXPIRE_TICKS = 200;
    private static final int JUMP_TIMEOUT_TICKS = 34;
    private static final double JUMP_MISSED_DISTANCE = 1.55;
    private static final int RECOVERY_SNEAK_TICKS = 5;

    private static final PlayerController.Feature feature =
            PlayerController.feature("AutomaticSwiftness", AutomaticSwiftness::isActive, 10);

    private static boolean running;
    private static boolean isPaused;
    private static ClientLevel observedLevel;
    private static final Set<BlockPos> limeLastTick = new HashSet<>();
    private static final Map<BlockPos, Integer> limeSince = new HashMap<>();
    private static BlockPos target;
    private static BlockPos startupIgnored;
    private static int startupIgnoreUntil;
    private static int airborneTicks;
    private static int recoverySneak;
    private static boolean waitForGround;

    private AutomaticSwiftness() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(AutomaticSwiftness::tick);
    }

    private static boolean isActive() {
        return Config.get().fullyAutomaticSwiftness && AutoDojo.isChallengeActive(AutoDojo.Challenge.SWIFTNESS);
    }

    private static void reset() {
        feature.cancel();
        if (running) {
            AutoDojo.setSubtitle("");
        }
        running = false;
        isPaused = false;
        limeLastTick.clear();
        limeSince.clear();
        target = null;
        startupIgnored = null;
        airborneTicks = 0;
        recoverySneak = 0;
        waitForGround = false;
        DojoPauseInput.reset();
    }

    private static boolean isSwiftnessWool(Block b) {
        return b == Blocks.WOOL.lime() || b == Blocks.WOOL.orange() || b == Blocks.WOOL.red();
    }

    private static boolean plausible(BlockPos pos, LocalPlayer p) {
        return Math.abs(p.getY() - (pos.getY() + 1.0)) <= MAX_TARGET_DY
                && Math.hypot(pos.getX() + 0.5 - p.getX(), pos.getZ() + 0.5 - p.getZ()) <= MAX_TARGET_DISTANCE;
    }

    private static void tick(Minecraft mc) {
        if (!isActive()) {
            if (running) {
                reset();
            }
            return;
        }
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null) {
            reset();
            return;
        }
        if (level != observedLevel) {
            reset();
            observedLevel = level;
        }
        if (!running) {
            running = true;
            BlockPos under = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
            Block b = level.getBlockState(under).getBlock();
            startupIgnored = b == Blocks.CHISELED_STONE_BRICKS || b == Blocks.WOOL.lime() ? under.immutable() : null;
            startupIgnoreUntil = p.tickCount + STARTUP_IGNORE_TICKS;
            AutoDojo.setSubtitle("§7[§cSneak to pause§7]");
        }
        feature.capture();
        scanTargets(level, p);
        if (AutoDojo.isAutomationBlockedByScreen()) {
            release(mc);
            return;
        }
        if (DojoPauseInput.consumeSneakTap()) {
            isPaused = !isPaused;
            AutoDojo.setSubtitle(isPaused ? "§7[§cPAUSED§7]" : "§7[§cSneak to pause§7]");
        }
        if (isPaused) {
            release(mc);
            return;
        }
        if (recoverySneak > 0) {
            recoverySneak--;
            stopMotion(mc);
            feature.setKeyDown(mc.options.keyShift, true);
            if (recoverySneak == 0 && !waitForGround) {
                feature.setKeyDown(mc.options.keyShift, false);
            }
            return;
        }
        if (waitForGround) {
            stopMotion(mc);
            feature.setKeyDown(mc.options.keyShift, true);
            if (p.onGround()) {
                waitForGround = false;
                feature.setKeyDown(mc.options.keyShift, false);
            }
            return;
        }
        if (target == null) {
            release(mc);
            return;
        }
        move(mc, level, p);
    }

    /** Finds wool that turned lime this tick (newest wins), drops dead/expired targets. */
    private static void scanTargets(ClientLevel level, LocalPlayer p) {
        Set<BlockPos> now = new HashSet<>();
        BlockPos base = p.blockPosition();
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                for (int dy = -5; dy <= 3; dy++) {
                    BlockPos pos = base.offset(dx, dy, dz);
                    if (level.getBlockState(pos).getBlock() == Blocks.WOOL.lime() && plausible(pos, p)) {
                        now.add(pos.immutable());
                    }
                }
            }
        }
        boolean ignoreStart = startupIgnored != null && p.tickCount <= startupIgnoreUntil;
        if (!ignoreStart) {
            startupIgnored = null;
        }
        BlockPos newest = null;
        for (BlockPos pos : now) {
            if (!limeLastTick.contains(pos)) {
                limeSince.put(pos, p.tickCount);
                if (!(ignoreStart && pos.equals(startupIgnored))) {
                    newest = pos;
                }
            }
        }
        limeSince.keySet().retainAll(now);
        boolean firstScan = limeLastTick.isEmpty();
        limeLastTick.clear();
        limeLastTick.addAll(now);
        if (newest != null && !firstScan) {
            target = newest;
        }
        if (target == null && firstScan) {
            // startup replacement: nearest live lime block that isn't the one under your feet
            double best = Double.MAX_VALUE;
            for (BlockPos pos : now) {
                if (ignoreStart && pos.equals(startupIgnored)) {
                    continue;
                }
                double d = Math.hypot(pos.getX() + 0.5 - p.getX(), pos.getZ() + 0.5 - p.getZ());
                if (d < best) {
                    best = d;
                    target = pos;
                }
            }
        }
        if (target != null) {
            Block b = level.getBlockState(target).getBlock();
            Integer since = limeSince.get(target);
            boolean expired = since != null && (p.tickCount < since || p.tickCount - since > TARGET_EXPIRE_TICKS);
            if (!isSwiftnessWool(b) || expired || !plausible(target, p)) {
                target = null;
            }
        }
    }

    private static boolean solid(ClientLevel level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos, CollisionContext.empty()).isEmpty();
    }

    private static void move(Minecraft mc, ClientLevel level, LocalPlayer p) {
        Vec3 goal = new Vec3(target.getX() + 0.5, target.getY() + 1.0, target.getZ() + 0.5);
        double dx = goal.x - p.getX();
        double dz = goal.z - p.getZ();
        double dist = Math.hypot(dx, dz);
        double speed = p.getDeltaMovement().horizontalDistance();
        if (dist <= REACHED_DISTANCE && Math.abs(p.getY() - goal.y) < 0.6) {
            stopMotion(mc);
            feature.setKeyDown(mc.options.keyShift, speed > SETTLED_SPEED);
            airborneTicks = 0;
            return;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        feature.rotateTo(yaw, 25.0F, 80, 900.0F, 2.0F, 0.0F);
        double yawError = Math.abs(Mth.wrapDegrees(yaw - p.getYRot()));

        if (!p.onGround()) {
            airborneTicks++;
            if (airborneTicks > JUMP_TIMEOUT_TICKS && dist > JUMP_MISSED_DISTANCE) {
                airborneTicks = 0;
                recoverySneak = RECOVERY_SNEAK_TICKS;
                waitForGround = true;
                stopMotion(mc);
                return;
            }
            // keep pushing toward the landing; brake in the air when about to overshoot
            feature.setKeyDown(mc.options.keyUp, dist > 0.5);
            feature.setKeyDown(mc.options.keyJump, false);
            return;
        }
        airborneTicks = 0;
        feature.setKeyDown(mc.options.keyJump, false);
        if (yawError > WALK_YAW_LIMIT && dist > 0.6) {
            stopMotion(mc);
            return;
        }
        double nx = dx / Math.max(dist, 1.0E-6);
        double nz = dz / Math.max(dist, 1.0E-6);
        BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.5, p.getZ());
        BlockPos ahead = BlockPos.containing(p.getX() + nx * 0.92, p.getY() - 0.5, p.getZ() + nz * 0.92);
        boolean floorAhead = solid(level, ahead) || solid(level, ahead.below());
        boolean higher = goal.y - p.getY() >= 0.5;
        boolean gap = !floorAhead && dist > 1.18 && !ahead.equals(below);
        boolean close = dist < 0.9;
        feature.setKeyDown(mc.options.keyShift, close && speed > SETTLED_SPEED);
        feature.setKeyDown(mc.options.keyUp, true);
        feature.setKeyDown(mc.options.keySprint, yawError < SPRINT_YAW_LIMIT && dist > 1.2 && !close);
        if (gap || (higher && dist < 2.0)) {
            feature.setKeyDown(mc.options.keySprint, gap && dist > 2.0);
            feature.setKeyDown(mc.options.keyShift, false);
            feature.setKeyDown(mc.options.keyJump, true);
        }
    }

    private static void stopMotion(Minecraft mc) {
        feature.setKeyDown(mc.options.keyUp, false);
        feature.setKeyDown(mc.options.keyDown, false);
        feature.setKeyDown(mc.options.keyLeft, false);
        feature.setKeyDown(mc.options.keyRight, false);
        feature.setKeyDown(mc.options.keySprint, false);
        feature.setKeyDown(mc.options.keyJump, false);
    }

    private static void release(Minecraft mc) {
        stopMotion(mc);
        feature.setKeyDown(mc.options.keyShift, false);
        feature.clearAim();
    }
}
