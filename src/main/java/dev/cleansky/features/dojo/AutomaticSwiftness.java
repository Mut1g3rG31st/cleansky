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
import net.minecraft.world.entity.ai.attributes.Attributes;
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
 * stops being lime/orange/red wool or 200 ticks after it turned lime; a jump already in the air is finished
 * before a newer target counts; rotation 80 ms / 720 deg/s; recovery sneak for 5 ticks after a missed jump
 * (more than 1.55 blocks off after 34 ticks in the air); sneak-to-pause with the Dojo subtitle.
 *
 * <p>Different from the original (honestly): its 2,200-line movement planner with hand-tuned distances per gap
 * length is replaced by {@link SwiftnessPlanner}, which predicts vanilla movement and picks the keys that land on
 * the middle of the block. No routes over several blocks: a target out of reach of one jump is waited for. Lime
 * blocks are found by scanning around you each tick instead of from the block-update packets.
 */
public final class AutomaticSwiftness {
    private static final double READY_YAW_ERROR = 3.0;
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
    private static boolean scannedOnce;
    private static ClientLevel observedLevel;
    private static final Set<BlockPos> limeLastTick = new HashSet<>();
    private static final Map<BlockPos, Integer> limeSince = new HashMap<>();
    private static BlockPos target;
    private static BlockPos startupIgnored;
    private static int startupIgnoreUntil;
    /** Block the current jump was planned for; kept until landing (original: isCommittedJump). */
    private static BlockPos jumpTarget;
    private static BlockPos aimedAt;
    private static float aimYaw;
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
        scannedOnce = false;
        limeLastTick.clear();
        limeSince.clear();
        target = null;
        jumpTarget = null;
        aimedAt = null;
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
        if (target == null && p.onGround() && p.getDeltaMovement().horizontalDistance() < 0.01) {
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
        // only the very first scan: lime that appears later while no other lime is around is a normal new target
        boolean firstScan = !scannedOnce;
        scannedOnce = true;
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

    private static SwiftnessPlanner.State stateOf(LocalPlayer p) {
        SwiftnessPlanner.State s = new SwiftnessPlanner.State();
        s.x = p.getX();
        s.y = p.getY();
        s.z = p.getZ();
        Vec3 v = p.getDeltaMovement();
        s.vx = v.x;
        s.vy = v.y;
        s.vz = v.z;
        s.ground = p.onGround();
        s.sprint = p.isSprinting();
        s.crouch = p.isShiftKeyDown();
        s.speed = p.getAttributeValue(Attributes.MOVEMENT_SPEED) / (s.sprint ? 1.3 : 1.0);
        s.yaw(p.getYRot());
        return s;
    }

    /** One tick: turn toward the target, then press the keys SwiftnessPlanner predicts to land on it. */
    private static void move(Minecraft mc, ClientLevel level, LocalPlayer p) {
        SwiftnessPlanner.State s = stateOf(p);
        Map<BlockPos, Boolean> seen = new HashMap<>();
        SwiftnessPlanner.Solid world = (x, y, z) -> seen.computeIfAbsent(new BlockPos(x, y, z), pos -> solid(level, pos));

        if (!s.ground) {
            // finish the jump that is already in the air, even if a newer target appeared
            BlockPos goal = jumpTarget != null ? jumpTarget : target;
            if (goal == null) {
                stopMotion(mc);
                return;
            }
            airborneTicks++;
            if (airborneTicks > JUMP_TIMEOUT_TICKS && horizontalDistance(p, goal) > JUMP_MISSED_DISTANCE) {
                airborneTicks = 0;
                recoverySneak = RECOVERY_SNEAK_TICKS;
                waitForGround = true;
                stopMotion(mc);
                return;
            }
            press(mc, SwiftnessPlanner.steer(s, goal.getX() + 0.5, goal.getY() + 1.0, goal.getZ() + 0.5));
            return;
        }
        airborneTicks = 0;
        jumpTarget = null;
        BlockPos under = blockUnder(p, world);
        if (target == null || target.equals(under)) {
            aimedAt = null;
            feature.clearAim();
            hold(mc, s, world, under);
            return;
        }
        if (!target.equals(aimedAt)) {
            // the direction stays fixed for one target, small errors are corrected with the side keys
            aimedAt = target;
            aimYaw = (float) Math.toDegrees(Math.atan2(-(target.getX() + 0.5 - p.getX()), target.getZ() + 0.5 - p.getZ()));
        }
        BlockPos goal = target;
        boolean vanishing = floorVanishing(level, under);
        boolean adjacent = under != null && Math.abs(goal.getX() - under.getX()) <= 1 && Math.abs(goal.getZ() - under.getZ()) <= 1;
        boolean aligned = Math.abs(Mth.wrapDegrees(aimYaw - p.getYRot())) <= READY_YAW_ERROR;
        SwiftnessPlanner.Plan plan = aligned || adjacent || vanishing
                ? SwiftnessPlanner.plan(s, world, goal.getX(), goal.getY(), goal.getZ(), vanishing) : null;
        boolean go = plan != null && (plan.safe() || vanishing);
        if (go && !aligned) {
            // next block or red floor: no time to turn, use the keys for the current view (which must stay still)
            feature.clearAim();
        } else {
            feature.rotateTo(aimYaw, 25.0F, 80, 720.0F, 0.15F, 0.0F);
        }
        if (!go) {
            hold(mc, s, world, under);
            return;
        }
        if (plan.first().jump()) {
            jumpTarget = goal;
        }
        press(mc, plan.first());
    }

    private static double horizontalDistance(LocalPlayer p, BlockPos pos) {
        return Math.hypot(pos.getX() + 0.5 - p.getX(), pos.getZ() + 0.5 - p.getZ());
    }

    /** The solid block carrying the player whose middle is closest (also when standing on its edge). */
    private static BlockPos blockUnder(LocalPlayer p, SwiftnessPlanner.Solid world) {
        int y = Mth.floor(p.getY() - 0.5);
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int x = Mth.floor(p.getX() - SwiftnessPlanner.HALF_WIDTH); x <= Mth.floor(p.getX() + SwiftnessPlanner.HALF_WIDTH); x++) {
            for (int z = Mth.floor(p.getZ() - SwiftnessPlanner.HALF_WIDTH); z <= Mth.floor(p.getZ() + SwiftnessPlanner.HALF_WIDTH); z++) {
                BlockPos pos = new BlockPos(x, y, z);
                double d = horizontalDistance(p, pos);
                if (world.at(x, y, z) && d < bestDistance) {
                    best = pos;
                    bestDistance = d;
                }
            }
        }
        return best;
    }

    private static boolean floorVanishing(ClientLevel level, BlockPos under) {
        return under != null && level.getBlockState(under).getBlock() == Blocks.WOOL.red();
    }

    /** Brake and stay on the middle of the block; sneak if the slide would otherwise go over the edge. */
    private static void hold(Minecraft mc, SwiftnessPlanner.State s, SwiftnessPlanner.Solid world, BlockPos under) {
        if (under == null) {
            press(mc, SwiftnessPlanner.Keys.NONE.withSneak());
            return;
        }
        SwiftnessPlanner.Keys keys = SwiftnessPlanner.steer(s, under.getX() + 0.5, under.getY() + 1.0, under.getZ() + 0.5);
        SwiftnessPlanner.State next = s.copy();
        next.step(keys, world);
        next.step(keys, world);
        press(mc, next.ground ? keys : keys.withSneak());
    }

    private static void press(Minecraft mc, SwiftnessPlanner.Keys k) {
        feature.setKeyDown(mc.options.keyUp, k.forward() > 0);
        feature.setKeyDown(mc.options.keyDown, k.forward() < 0);
        feature.setKeyDown(mc.options.keyLeft, k.left() > 0);
        feature.setKeyDown(mc.options.keyRight, k.left() < 0);
        feature.setKeyDown(mc.options.keySprint, k.sprint());
        feature.setKeyDown(mc.options.keyJump, k.jump());
        feature.setKeyDown(mc.options.keyShift, k.sneak());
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
