package dev.cleansky.features.dojo;

import dev.cleansky.Config;
import dev.cleansky.dojo.DojoPauseInput;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fully automatic Control: keeps the crosshair on the Wither Skeleton (with ping/jump lead), stays in
 * the middle of the chiseled-stone platform and fends off zombies that get too close with the wooden
 * sword. Port of the reference mod's Control: same constants, the same 11 aim probes, the same
 * score-feedback probe selection (points/time deltas read from the sidebar with the same regexes),
 * the same built-in tuning defaults, the same target ordering. Sneak to pause/resume.
 *
 * <p>Deliberate differences:
 * <ul>
 *   <li>Ping: the original sends its own ping packets to the server every 10 ticks. CleanSky sends
 *       nothing itself, so it uses util/Ping, else the tab-list latency (the original's own fallback). With the original's
 *       430 ms minimum lead this rarely changes the result.</li>
 *   <li>Turning uses CleanSky's simpler PlayerController turner (max 720 deg/s like the original),
 *       which ignores the original's per-tier response times (10-58 ms).</li>
 *   <li>Attacks count as delivered immediately (no network receipt).</li>
 * </ul>
 */
public final class Control {
    private static boolean isPaused;
    private static final PlayerController.Feature feature =
            PlayerController.feature("DojoControl", () -> isAutomationActive() && !isPaused, 10);

    // Constants copied from the original.
    private static final double SKELETON_SEARCH_RADIUS_SQ = 36.0 * 36.0;
    private static final int PLATFORM_SCAN_RADIUS = 7;
    private static final double CENTER_DEADZONE = 0.18;
    private static final double CENTER_SPRINT_DISTANCE = 2.4;
    private static final double CENTER_EMERGENCY_DISTANCE = 0.72;
    private static final double CENTER_ULTRA_EMERGENCY_DISTANCE = 0.45;
    private static final double CENTER_EMERGENCY_DEADZONE = 0.08;
    private static final double CENTER_EMERGENCY_SPRINT_DISTANCE = 0.24;
    private static final double CENTER_WALK_DEADZONE = 0.04;
    private static final double ZOMBIE_SEARCH_RADIUS_SQ = 2.7 * 2.7;
    private static final double ZOMBIE_ENGAGE_DISTANCE = 2.25;
    private static final double ZOMBIE_ENGAGE_HORIZONTAL = 1.95;
    private static final double ZOMBIE_ATTACK_MOVE_DIST = 3.15;
    private static final double ZOMBIE_ATTACK_REACH_PAD = 0.15;
    private static final int ATTACK_COOLDOWN_TICKS = 2;
    private static final int CONTROL_LEAD_MIN_MS = 80;
    private static final int CONTROL_LEAD_MAX_MS = 500;
    private static final double JUMP_VERTICAL_THRESHOLD = 0.045;
    private static final double JUMP_UP_VERTICAL_LEAD_TICKS = 2.2;
    private static final double JUMP_DOWN_VERTICAL_LEAD_TICKS = 2.8;
    private static final double JUMP_VERTICAL_LEAD_MIN = -0.85;
    private static final double JUMP_VERTICAL_LEAD_MAX = 0.95;
    private static final int ULTRA_SPEEDUP_POINTS = 700;
    private static final int SPEEDUP_POINTS = 500;
    private static final int ULTRA_SPEEDUP_PREARM_POINTS = 680;
    private static final int SPEEDUP_PREARM_POINTS = 450;
    private static final int LOW_TIME_FAST_AIM_SECONDS = 14;
    private static final int CRITICAL_TIME_ULTRA_AIM_SECONDS = 4;
    private static final double HORIZONTAL_LEAD_MAX_TICKS = 10.5;
    private static final double HORIZONTAL_PREDICTION_MAX_BLOCKS = 3.25;
    private static final double ULTRA_HORIZONTAL_PREDICTION_MAX_BLOCKS = 3.85;
    private static final int CORE_AIM_PROBE_COUNT = 3;
    private static final int JUMP_PRESSURE_AIM_PROBE_COUNT = 9;
    private static final int CALIBRATION_PROBE_FAILURE_TICKS = 14;
    private static final int PRESSURE_PROBE_FAILURE_TICKS = 8;

    // The original's ControlTuning defaults (its tuning store always returns these).
    private static final boolean AUTO_DIAMOND_SEEK = true;
    private static final int DIAMOND_SEEK_POINTS = 650;
    private static final int DIAMOND_SEEK_TIME_SECONDS = 5;
    private static final int CONTROL_LEAD_BIAS_MS = 220;
    private static final int CONTROL_LEAD_MIN_TUNED_MS = 430;
    private static final int DIAMOND_HOLD_TICKS = 45;
    private static final int NORMAL_GOOD_HOLD_TICKS = 10;
    private static final int ULTRA_GOOD_HOLD_TICKS = 4;
    private static final int DIAMOND_SEEK_GOOD_HOLD_TICKS = 1;
    private static final int DIAMOND_SEEK_RECENT_LOCK_TICKS = 12;
    private static final int DIAMOND_SEEK_PROBE_FAILURE_TICKS = 14;
    private static final double BAD_POINT_PENALTY = -4.0;
    private static final double DIAMOND_SEEK_GOOD_POINT_PENALTY = -2.0;
    private static final double DIAMOND_SEEK_ACCEPT_POINT_PENALTY = -5.0;

    private record AimProbe(String label, double leadOffsetTicks, double verticalOffset) {}

    private static final AimProbe[] AIM_PROBES = {
            new AimProbe("C", 0, 0), new AimProbe("L-1", -1, 0), new AimProbe("L+1", 1, 0),
            new AimProbe("UP", 0, 0.18), new AimProbe("DN", 0, -0.18),
            new AimProbe("L-1U", -1, 0.16), new AimProbe("L-1D", -1, -0.16),
            new AimProbe("L+1U", 1, 0.16), new AimProbe("L+1D", 1, -0.16),
            new AimProbe("L-2", -2, 0), new AimProbe("L+2", 2, 0)};

    private enum Speed { NORMAL, FAST, ULTRA }

    private enum Jump { GROUND, JUMP_UP, JUMP_DOWN }

    private static final class AimState {
        final double[] scores = new double[AIM_PROBES.length];
        int activeIndex;
        int lastAppliedIndex;
        int cursor;
        Integer lockedIndex;
        int failureTicks;
        int holdTicks;
        int lowQualityTicks;

        void reset() {
            Arrays.fill(scores, 0);
            activeIndex = lastAppliedIndex = cursor = 0;
            lockedIndex = null;
            failureTicks = holdTicks = lowQualityTicks = 0;
        }
    }

    /** Skeleton helmet: diamond block = 3 (very good), gold = 2, iron = 1, anything else = 0. */
    private record Quality(int score) {}

    private record Score(Integer points, Integer pointDelta, Integer timeSeconds, Integer timeDelta) {}

    private static final Pattern POINTS = Pattern.compile("Points:\\s*(-?\\d+)(?:\\s*\\(([+-]?\\d+)\\))?");
    private static final Pattern TIME = Pattern.compile("Time:\\s*(-?\\d+)s?(?:\\s*\\(([+-]?\\d+)s?\\))?");

    private static final AimState[] aimStates = {new AimState(), new AimState(), new AimState()};
    private static Jump lastAppliedPhase = Jump.GROUND;

    private static boolean active;
    private static int scanTick;
    private static WitherSkeleton skeleton;
    private static Vec3 platformCenter;
    private static Integer platformFeetY;
    private static Integer meleeTargetId;
    private static int lastClickTick = -100;
    private static int swappedAtTick = -100;

    private Control() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(Control::tick);
    }

    private static boolean isAutomationActive() {
        return Config.get().fullyAutomaticControl && AutoDojo.isChallengeActive(AutoDojo.Challenge.CONTROL);
    }

    // ---------------------------------------------------------------- main loop

    private static void tick(Minecraft mc) {
        if (!isAutomationActive()) {
            feature.cancel();
            if (active) {
                reset();
            }
            return;
        }
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || AutoDojo.isAutomationBlockedByScreen()) {
            feature.cancel();
            stopMotion();
            return;
        }
        if (!active) {
            active = true;
            AutoDojo.setSubtitle("\u00a77[\u00a7cSneak to pause\u00a77]");
        }
        if (DojoPauseInput.consumeSneakTap()) {
            isPaused = !isPaused;
            if (isPaused) {
                stopMotion();
                feature.cancel();
                AutoDojo.setSubtitle("\u00a77[\u00a7cPAUSED\u00a77]");
                skeleton = null;
                meleeTargetId = null;
            } else {
                AutoDojo.setSubtitle("\u00a77[\u00a7cSneak to pause\u00a77]");
            }
        }
        if (isPaused) {
            return;
        }
        String subtitle = AutoDojo.getSubtitle();
        if (subtitle.isEmpty() || subtitle.contains("PAUSED")) {
            AutoDojo.setSubtitle("\u00a77[\u00a7cSneak to pause\u00a77]");
        }

        feature.capture();
        if (!feature.getOwnsInput()) {
            return;
        }

        if (scanTick++ % 5 == 0 || platformCenter == null) {
            updatePlatformCenter(level, player);
        }
        updateSkeletonTarget(level, player);
        Score score = readScore();
        Zombie melee = pickMeleeZombie(level, player);
        Quality quality = skeleton != null && isValidSkeleton(skeleton) ? targetQuality(skeleton) : null;
        updateAimProbeFeedback(quality, score, melee == null);

        Speed aimSpeed = null;
        if (melee != null) {
            meleeTargetId = melee.getId();
            boolean swordReady = ensureWoodenSword(player);
            aimAtZombie(player, melee);
            if (swordReady && canAttemptAttack(player, melee)) {
                tryAttack(player, melee);
            }
        } else {
            meleeTargetId = null;
            aimSpeed = aimAtControlBox(level, player, score, quality);
        }
        boolean urgent = melee == null && isEmergencyRecenterNeeded(player, aimSpeed != null ? aimSpeed : Speed.NORMAL);
        moveToPlatformCenter(player, urgent);
    }

    // ---------------------------------------------------------------- skeleton aiming

    private static boolean isValidSkeleton(WitherSkeleton entity) {
        return entity.isAlive() && !entity.isRemoved()
                && entity.getItemBySlot(EquipmentSlot.HEAD).getItem() != Items.REDSTONE_BLOCK;
    }

    private static void updateSkeletonTarget(ClientLevel level, LocalPlayer player) {
        if (skeleton == null || !isValidSkeleton(skeleton) || player.distanceToSqr(skeleton) > SKELETON_SEARCH_RADIUS_SQ) {
            WitherSkeleton best = null;
            for (Entity e : level.entitiesForRendering()) {
                if (e instanceof WitherSkeleton ws && isValidSkeleton(ws) && player.distanceToSqr(ws) <= SKELETON_SEARCH_RADIUS_SQ) {
                    // Oldest (highest tickCount) first, then lowest id, like the original.
                    if (best == null || ws.tickCount > best.tickCount
                            || (ws.tickCount == best.tickCount && ws.getId() < best.getId())) {
                        best = ws;
                    }
                }
            }
            skeleton = best;
        }
    }

    private static Quality targetQuality(WitherSkeleton s) {
        Item item = s.getItemBySlot(EquipmentSlot.HEAD).getItem();
        if (item == Items.DIAMOND_BLOCK) return new Quality(3);
        if (item == Items.GOLD_BLOCK) return new Quality(2);
        if (item == Items.IRON_BLOCK) return new Quality(1);
        return new Quality(0);
    }

    private static Speed aimAtControlBox(ClientLevel level, LocalPlayer player, Score score, Quality quality) {
        if (skeleton == null || !isValidSkeleton(skeleton)) {
            feature.clearAim();
            return null;
        }
        Speed speed = speedTier(score);
        Jump jump = jumpMode(skeleton.getY() - skeleton.yo);
        int probeIndex = selectAimProbe(quality, score, speed, jump);
        Vec3 aim = pingAimPos(level, skeleton, speed, AIM_PROBES[probeIndex]);
        aimStates[jump.ordinal()].lastAppliedIndex = probeIndex;
        lastAppliedPhase = jump;
        float[] angles = aimAngles(player, aim);
        boolean jumping = jump != Jump.GROUND;
        int response = speed == Speed.ULTRA && jumping ? 10 : jumping && speed == Speed.FAST ? 14
                : jumping ? 22 : speed == Speed.ULTRA ? 22 : speed == Speed.FAST ? 34 : 58;
        feature.rotateTo(angles[0], angles[1], response, 720.0F, 0.15F, 0.0F);
        return speed;
    }

    private static int controlLeadPing() {
        Minecraft mc = Minecraft.getInstance();
        int latency = 0;
        if (mc.getConnection() != null && mc.player != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            if (info != null) {
                latency = Math.max(info.getLatency(), dev.cleansky.util.Ping.ms()); // Hypixel's tab list says about 1 ms
            }
        }
        return Mth.clamp(latency, CONTROL_LEAD_MIN_MS, CONTROL_LEAD_MAX_MS);
    }

    /** Predicts where the skeleton's eyes will be after ping + probe offset ticks. */
    private static Vec3 pingAimPos(ClientLevel level, WitherSkeleton s, Speed speed, AimProbe probe) {
        int dynamicPing = Mth.clamp(Math.max(controlLeadPing() + CONTROL_LEAD_BIAS_MS, CONTROL_LEAD_MIN_TUNED_MS),
                CONTROL_LEAD_MIN_MS, CONTROL_LEAD_MAX_MS);
        double baseLeadTicks = dynamicPing / 1000.0 * 20.0;
        double motionX = s.getX() - s.xo;
        double motionZ = s.getZ() - s.zo;
        double horizontalVelocity = Math.hypot(motionX, motionZ);
        double rawLeadTicks = Mth.clamp(baseLeadTicks + probe.leadOffsetTicks(), 0.5, HORIZONTAL_LEAD_MAX_TICKS);
        double limit = speed == Speed.ULTRA ? ULTRA_HORIZONTAL_PREDICTION_MAX_BLOCKS : HORIZONTAL_PREDICTION_MAX_BLOCKS;
        double maxLeadFromMotion = horizontalVelocity > 0.05 ? Math.max(limit / horizontalVelocity, 0.5) : HORIZONTAL_LEAD_MAX_TICKS;
        double leadTicks = Math.min(rawLeadTicks, maxLeadFromMotion);

        double x = s.getX() + motionX * leadTicks;
        double z = s.getZ() + motionZ * leadTicks;
        double verticalVelocity = s.getY() - s.yo;
        Jump jump = jumpMode(verticalVelocity);
        double verticalLead = switch (jump) {
            case JUMP_UP -> Math.max(verticalVelocity * JUMP_UP_VERTICAL_LEAD_TICKS, 0.0);
            case JUMP_DOWN -> Math.min(verticalVelocity * JUMP_DOWN_VERTICAL_LEAD_TICKS, 0.0);
            case GROUND -> verticalVelocity * Math.min(leadTicks, 1.0) * 0.1;
        };
        verticalLead = Mth.clamp(verticalLead + probe.verticalOffset(), JUMP_VERTICAL_LEAD_MIN, JUMP_VERTICAL_LEAD_MAX);
        double y = s.getY() + verticalLead + s.getEyeHeight();
        for (int lifts = 0; lifts < 12 && !level.getBlockState(BlockPos.containing(x, y, z)).isAir(); lifts++) {
            y += 0.2;
        }
        return new Vec3(x, y, z);
    }

    // ---------------------------------------------------------------- probe selection (learning)

    private static Speed speedTier(Score score) {
        int points = score.points() != null ? score.points() : 0;
        int time = score.timeSeconds() != null ? score.timeSeconds() : Integer.MAX_VALUE;
        if (points >= ULTRA_SPEEDUP_POINTS || points >= ULTRA_SPEEDUP_PREARM_POINTS || time <= CRITICAL_TIME_ULTRA_AIM_SECONDS) {
            return Speed.ULTRA;
        }
        if (points >= SPEEDUP_POINTS || points >= SPEEDUP_PREARM_POINTS || time <= LOW_TIME_FAST_AIM_SECONDS) {
            return Speed.FAST;
        }
        return Speed.NORMAL;
    }

    private static boolean isAimPressure(Score score, Speed speed) {
        int points = score.points() != null ? score.points() : 0;
        int time = score.timeSeconds() != null ? score.timeSeconds() : Integer.MAX_VALUE;
        return speed != Speed.NORMAL || points >= SPEEDUP_PREARM_POINTS || time <= LOW_TIME_FAST_AIM_SECONDS;
    }

    private static boolean isDiamondSeek(Score score) {
        if (!AUTO_DIAMOND_SEEK) return false;
        int points = score.points() != null ? score.points() : 0;
        int time = score.timeSeconds() != null ? score.timeSeconds() : Integer.MAX_VALUE;
        return points >= DIAMOND_SEEK_POINTS || time <= DIAMOND_SEEK_TIME_SECONDS;
    }

    private static int goodHoldLimit(Score score, boolean diamondSeek) {
        if (diamondSeek) return DIAMOND_SEEK_GOOD_HOLD_TICKS;
        int points = score.points() != null ? score.points() : 0;
        int time = score.timeSeconds() != null ? score.timeSeconds() : Integer.MAX_VALUE;
        return points < ULTRA_SPEEDUP_PREARM_POINTS && time > LOW_TIME_FAST_AIM_SECONDS ? NORMAL_GOOD_HOLD_TICKS : ULTRA_GOOD_HOLD_TICKS;
    }

    private static double pointReward(Quality q, Integer pointDelta, boolean diamondSeek) {
        if (diamondSeek && q.score() == 2) return DIAMOND_SEEK_GOOD_POINT_PENALTY;
        if (diamondSeek && q.score() == 1) return DIAMOND_SEEK_ACCEPT_POINT_PENALTY;
        if (q.score() < 2) return pointDelta == null ? 0 : BAD_POINT_PENALTY;
        if (pointDelta == null) return 0;
        return pointDelta >= 10 ? 4.0 : pointDelta >= 6 ? 2.5 : pointDelta >= 3 ? 0.8 : BAD_POINT_PENALTY;
    }

    private static Jump jumpMode(double verticalVelocity) {
        return verticalVelocity > JUMP_VERTICAL_THRESHOLD ? Jump.JUMP_UP
                : verticalVelocity < -JUMP_VERTICAL_THRESHOLD ? Jump.JUMP_DOWN : Jump.GROUND;
    }

    private static int probeLimit(Jump jump, boolean pressure) {
        return pressure && jump != Jump.GROUND ? JUMP_PRESSURE_AIM_PROBE_COUNT : CORE_AIM_PROBE_COUNT;
    }

    private static int failureLimit(boolean pressure, boolean diamondSeek) {
        return !pressure ? CALIBRATION_PROBE_FAILURE_TICKS : diamondSeek ? DIAMOND_SEEK_PROBE_FAILURE_TICKS : PRESSURE_PROBE_FAILURE_TICKS;
    }

    private static int bestProbe(AimState state, int limit) {
        int best = 0;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < Math.min(limit, AIM_PROBES.length); i++) {
            if (state.scores[i] > bestScore) {
                bestScore = state.scores[i];
                best = i;
            }
        }
        return best;
    }

    private static int normalizedProbe(int index, int limit, AimState state) {
        int bounded = Mth.clamp(index, 0, AIM_PROBES.length - 1);
        int boundedLimit = Mth.clamp(limit, 1, AIM_PROBES.length);
        return bounded < boundedLimit ? bounded : bestProbe(state, boundedLimit);
    }

    private static void lockProbe(AimState state, int index, Jump jump, boolean pressure) {
        int n = normalizedProbe(index, probeLimit(jump, pressure), state);
        state.lockedIndex = n;
        state.cursor = n;
    }

    private static int nextPressureProbe(AimState state, Integer exclude, int limit, Jump jump) {
        int[] order = jump == Jump.GROUND ? new int[]{0, 1, 2} : new int[]{0, 1, 2, 3, 5, 7, 4, 6, 8};
        List<Integer> candidates = new ArrayList<>();
        for (int i : order) {
            if (i < Math.min(limit, AIM_PROBES.length)) candidates.add(i);
        }
        if (candidates.isEmpty()) return bestProbe(state, limit);
        if (exclude != null && candidates.contains(exclude)) {
            return candidates.get((candidates.indexOf(exclude) + 1) % candidates.size());
        }
        int best = candidates.get(0);
        for (int c : candidates) {
            if (state.scores[c] > state.scores[best]) best = c;
        }
        return exclude != null && best == exclude ? candidates.get(0) : best;
    }

    private static void updateAimProbeFeedback(Quality quality, Score score, boolean allowAdjustment) {
        if (!allowAdjustment || quality == null) return;
        boolean pressure = isAimPressure(score, speedTier(score));
        Jump jump = lastAppliedPhase;
        AimState state = aimStates[jump.ordinal()];
        boolean diamondSeek = isDiamondSeek(score);
        int idx = normalizedProbe(state.lastAppliedIndex, probeLimit(jump, pressure), state);
        Integer pointDelta = score.pointDelta();
        Integer timeDelta = score.timeDelta();
        boolean productive = pointDelta != null && pointDelta >= 6 && (timeDelta == null || timeDelta >= 0);
        boolean timeDropping = timeDelta != null && timeDelta < 0;
        boolean jumping = jump != Jump.GROUND;
        int stable = diamondSeek ? 3 : 2;
        boolean goodEnough = quality.score() >= stable && pointDelta != null && pointDelta != 0 && !timeDropping;
        double reward = quality.score() * 5.0 + pointReward(quality, pointDelta, diamondSeek) + (timeDropping ? -3.0 : 0.0);
        state.scores[idx] = state.scores[idx] * 0.72 + reward * 0.28;

        if (quality.score() >= 3 && !timeDropping) {
            lockProbe(state, idx, jump, pressure);
            state.holdTicks = Math.min(state.holdTicks + 2, DIAMOND_HOLD_TICKS);
            state.lowQualityTicks = 0;
            state.failureTicks = 0;
        } else if (goodEnough) {
            if (pressure || productive) lockProbe(state, idx, jump, pressure);
            state.holdTicks = Math.min(state.holdTicks + 1, goodHoldLimit(score, diamondSeek));
            state.lowQualityTicks = 0;
            state.failureTicks = 0;
        } else {
            state.holdTicks = Math.max(state.holdTicks - 1, 0);
            state.lowQualityTicks = Math.min(state.lowQualityTicks + 1, 200);
            boolean failing = quality.score() < 2 || (pointDelta != null && pointDelta == 0) || timeDropping;
            if (pressure && failing) {
                int step = jumping && quality.score() < 2 ? 2 : 1;
                state.failureTicks = Math.min(state.failureTicks + step, failureLimit(pressure, diamondSeek));
                return;
            }
            state.failureTicks = Math.max(state.failureTicks - 1, 0);
        }
    }

    private static int selectAimProbe(Quality quality, Score score, Speed speed, Jump jump) {
        boolean pressure = isAimPressure(score, speed);
        AimState state = aimStates[jump.ordinal()];
        boolean diamondSeek = isDiamondSeek(score);
        int stable = diamondSeek ? 3 : 2;
        int limit = probeLimit(jump, pressure);
        state.lockedIndex = state.lockedIndex != null ? normalizedProbe(state.lockedIndex, limit, state) : null;

        Integer pd = score.pointDelta();
        Integer td = score.timeDelta();
        boolean positivePoints = pd != null && pd > 0;
        boolean noTimeLoss = td == null || td >= 0;
        boolean productive = pd != null && pd >= 6 && noTimeLoss;
        boolean timeDropping = td != null && td < 0;
        boolean lowQuality = quality == null || quality.score() < stable;
        boolean goldHold = diamondSeek && quality != null && quality.score() == 2 && positivePoints && noTimeLoss && state.holdTicks > 0;
        boolean recentLock = diamondSeek && quality != null && quality.score() >= 1 && positivePoints && noTimeLoss
                && state.holdTicks >= DIAMOND_SEEK_RECENT_LOCK_TICKS;
        boolean lowQualityBlocksLock = lowQuality && !goldHold && !recentLock;
        boolean jumpRescue = pressure && jump != Jump.GROUND
                && (lowQualityBlocksLock || (pd != null && pd == 0) || timeDropping);
        int failLimit = failureLimit(pressure, diamondSeek);
        Integer locked = state.lockedIndex;

        if (locked != null && !jumpRescue && !lowQualityBlocksLock && state.failureTicks < failLimit
                && (pressure || state.holdTicks > 0 || productive)) {
            state.activeIndex = locked;
            return locked;
        }
        if (pressure) {
            int selected = !jumpRescue && (locked == null || state.failureTicks < failLimit)
                    ? bestProbe(state, limit) : nextPressureProbe(state, locked, limit, jump);
            lockProbe(state, selected, jump, true);
            state.failureTicks = 0;
            state.activeIndex = selected;
            return selected;
        }
        if (!lowQuality && productive && state.holdTicks > 0) {
            state.activeIndex = normalizedProbe(state.lastAppliedIndex, limit, state);
            return state.activeIndex;
        }
        if (quality != null && quality.score() == 3 && state.holdTicks > 0 && (td == null || td >= 0)) {
            state.activeIndex = normalizedProbe(state.lastAppliedIndex, limit, state);
            return state.activeIndex;
        }
        if (quality != null && quality.score() == 2 && state.holdTicks > 0 && pd != null && pd != 0 && noTimeLoss) {
            state.activeIndex = normalizedProbe(state.lastAppliedIndex, limit, state);
            return state.activeIndex;
        }
        boolean shouldExplore = quality == null || quality.score() < 2
                || (!productive && quality.score() < 3 && pd != null && pd == 0)
                || timeDropping;
        if (!shouldExplore && state.lowQualityTicks <= 0) {
            state.activeIndex = quality.score() >= 3 ? normalizedProbe(state.lastAppliedIndex, limit, state) : bestProbe(state, limit);
            return state.activeIndex;
        }
        if (state.lowQualityTicks >= 14) {
            state.cursor = (state.cursor + 1) % limit;
            state.activeIndex = state.cursor;
        } else {
            state.activeIndex = bestProbe(state, limit);
        }
        return state.activeIndex;
    }

    // ---------------------------------------------------------------- platform centering

    private static void updatePlatformCenter(ClientLevel level, LocalPlayer player) {
        int feetY = Mth.floor(player.getY());
        int baseX = Mth.floor(player.getX());
        int baseZ = Mth.floor(player.getZ());
        Integer bestY = null;
        int bestCount = 0, bestMinX = baseX, bestMaxX = baseX, bestMinZ = baseZ, bestMaxZ = baseZ;
        for (int floorY = feetY - 2; floorY <= feetY; floorY++) {
            int count = 0;
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (int dx = -PLATFORM_SCAN_RADIUS; dx <= PLATFORM_SCAN_RADIUS; dx++) {
                for (int dz = -PLATFORM_SCAN_RADIUS; dz <= PLATFORM_SCAN_RADIUS; dz++) {
                    BlockPos pos = new BlockPos(baseX + dx, floorY, baseZ + dz);
                    if (level.getBlockState(pos).getBlock() == Blocks.CHISELED_STONE_BRICKS) {
                        count++;
                        minX = Math.min(minX, pos.getX());
                        maxX = Math.max(maxX, pos.getX());
                        minZ = Math.min(minZ, pos.getZ());
                        maxZ = Math.max(maxZ, pos.getZ());
                    }
                }
            }
            if (count > bestCount) {
                bestY = floorY + 1;
                bestCount = count;
                bestMinX = minX;
                bestMaxX = maxX;
                bestMinZ = minZ;
                bestMaxZ = maxZ;
            }
        }
        if (bestY != null && bestCount >= 4) {
            platformFeetY = bestY;
            platformCenter = new Vec3((bestMinX + bestMaxX + 1) * 0.5, bestY, (bestMinZ + bestMaxZ + 1) * 0.5);
        } else {
            BlockPos below = player.blockPosition().below();
            if (level.getBlockState(below).getBlock() == Blocks.CHISELED_STONE_BRICKS) {
                platformFeetY = below.getY() + 1;
                platformCenter = Vec3.atCenterOf(below).add(0, 0.5, 0);
            }
        }
    }

    private static boolean isEmergencyRecenterNeeded(LocalPlayer player, Speed speed) {
        if (platformCenter == null) return false;
        double threshold = speed == Speed.ULTRA ? CENTER_ULTRA_EMERGENCY_DISTANCE : CENTER_EMERGENCY_DISTANCE;
        return Math.hypot(player.getX() - platformCenter.x, player.getZ() - platformCenter.z) >= threshold;
    }

    private static void moveToPlatformCenter(LocalPlayer player, boolean urgent) {
        if (platformCenter == null) {
            stopMotion();
            return;
        }
        double dx = platformCenter.x - player.getX();
        double dz = platformCenter.z - player.getZ();
        double dist = Math.hypot(dx, dz);
        var o = Minecraft.getInstance().options;
        if (dist <= (urgent ? CENTER_EMERGENCY_DEADZONE : CENTER_DEADZONE)) {
            feature.setKeyDown(o.keyUp, false);
            feature.setKeyDown(o.keyDown, false);
            feature.setKeyDown(o.keyLeft, false);
            feature.setKeyDown(o.keyRight, false);
            feature.setKeyDown(o.keySprint, false);
            player.setSprinting(false);
            return;
        }
        double yawRad = Math.toRadians(player.getYRot());
        double forward = Mth.clamp(dx * -Math.sin(yawRad) + dz * Math.cos(yawRad), -1, 1);
        double strafe = Mth.clamp(dx * Math.cos(yawRad) + dz * Math.sin(yawRad), -1, 1);
        boolean sprint = dist > (urgent ? CENTER_EMERGENCY_SPRINT_DISTANCE : CENTER_SPRINT_DISTANCE);
        feature.setKeyDown(o.keyUp, forward > CENTER_WALK_DEADZONE);
        feature.setKeyDown(o.keyDown, forward < -CENTER_WALK_DEADZONE);
        feature.setKeyDown(o.keyLeft, strafe > CENTER_WALK_DEADZONE);
        feature.setKeyDown(o.keyRight, strafe < -CENTER_WALK_DEADZONE);
        feature.setKeyDown(o.keySprint, sprint);
        player.setSprinting(sprint);
    }

    // ---------------------------------------------------------------- zombie defence

    private static boolean isDangerouslyClose(LocalPlayer player, Zombie z) {
        double horizontal = Math.hypot(z.getX() - player.getX(), z.getZ() - player.getZ());
        return player.distanceTo(z) <= ZOMBIE_ENGAGE_DISTANCE || horizontal <= ZOMBIE_ENGAGE_HORIZONTAL
                || player.isWithinAttackRange(player.getMainHandItem(), z.getBoundingBox(), ZOMBIE_ATTACK_REACH_PAD);
    }

    private static Zombie pickMeleeZombie(ClientLevel level, LocalPlayer player) {
        int centerY = platformFeetY != null ? platformFeetY : Mth.floor(player.getY());
        List<Zombie> candidates = new ArrayList<>();
        for (Entity e : level.entitiesForRendering()) {
            if (e instanceof Zombie z && z.isAlive() && !z.isRemoved()
                    && Math.abs(z.getY() - centerY) <= 2.0
                    && player.distanceToSqr(z) <= ZOMBIE_SEARCH_RADIUS_SQ
                    && isDangerouslyClose(player, z)) {
                candidates.add(z);
            }
        }
        // Current target first, then nearest, then lowest id (same order as the original).
        candidates.sort(Comparator.<Zombie>comparingInt(z -> meleeTargetId != null && z.getId() == meleeTargetId ? 0 : 1)
                .thenComparingDouble(player::distanceToSqr)
                .thenComparingInt(Entity::getId));
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    private static boolean ensureWoodenSword(LocalPlayer player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).getItem() == Items.WOODEN_SWORD) {
                PlayerController.HotbarResult r = feature.selectHotbar(i);
                if (r == PlayerController.HotbarResult.SWAPPED) {
                    swappedAtTick = player.tickCount;
                }
                return r == PlayerController.HotbarResult.READY;
            }
        }
        return false;
    }

    private static void aimAtZombie(LocalPlayer player, Zombie target) {
        float[] a = aimAngles(player, new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.62, target.getZ()));
        feature.rotateTo(a[0], a[1], 42, 720.0F, 0.15F, 0.0F);
    }

    private static boolean isCrosshairOn(Zombie target) {
        return Minecraft.getInstance().hitResult instanceof EntityHitResult hit && hit.getEntity().getId() == target.getId();
    }

    private static boolean canAttemptAttack(LocalPlayer player, Zombie target) {
        return player.isWithinAttackRange(player.getMainHandItem(), target.getBoundingBox(), ZOMBIE_ATTACK_REACH_PAD)
                && player.distanceTo(target) <= ZOMBIE_ATTACK_MOVE_DIST && isCrosshairOn(target);
    }

    private static void tryAttack(LocalPlayer player, Zombie target) {
        if (player.tickCount - swappedAtTick <= 1 || player.tickCount - lastClickTick < ATTACK_COOLDOWN_TICKS) return;
        if (player.getMainHandItem().getItem() != Items.WOODEN_SWORD || !isCrosshairOn(target)) return;
        feature.attack(target);
        lastClickTick = player.tickCount;
    }

    // ---------------------------------------------------------------- helpers

    private static float[] aimAngles(LocalPlayer player, Vec3 target) {
        double dx = target.x - player.getX();
        double dy = target.y - player.getEyeY();
        double dz = target.z - player.getZ();
        double flat = Math.max(Math.sqrt(dx * dx + dz * dz), 0.001);
        return new float[]{(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) Math.toDegrees(-Math.atan2(dy, flat))};
    }

    private static Score readScore() {
        Integer points = null, pointDelta = null, time = null, timeDelta = null;
        for (String line : ScoreboardUtil.getSidebarLines()) {
            Matcher m = POINTS.matcher(line);
            if (m.find()) {
                points = parse(m.group(1));
                pointDelta = parse(m.group(2));
            }
            m = TIME.matcher(line);
            if (m.find()) {
                time = parse(m.group(1));
                timeDelta = parse(m.group(2));
            }
        }
        return new Score(points, pointDelta, time, timeDelta);
    }

    private static Integer parse(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void stopMotion() {
        var o = Minecraft.getInstance().options;
        feature.setKeyDown(o.keyUp, false);
        feature.setKeyDown(o.keyDown, false);
        feature.setKeyDown(o.keyLeft, false);
        feature.setKeyDown(o.keyRight, false);
        feature.setKeyDown(o.keyJump, false);
        feature.setKeyDown(o.keyShift, false);
        feature.setKeyDown(o.keySprint, false);
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) {
            p.setSprinting(false);
        }
    }

    private static void reset() {
        stopMotion();
        feature.cancel();
        active = false;
        isPaused = false;
        DojoPauseInput.reset();
        scanTick = 0;
        skeleton = null;
        meleeTargetId = null;
        platformCenter = null;
        platformFeetY = null;
        lastClickTick = -100;
        swappedAtTick = -100;
        for (AimState s : aimStates) {
            s.reset();
        }
        lastAppliedPhase = Jump.GROUND;
        AutoDojo.setSubtitle("");
        feature.clearAim();
    }
}
