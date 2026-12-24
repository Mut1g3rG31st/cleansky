package dev.cleansky.features.dojo;

import dev.cleansky.Config;
import dev.cleansky.dojo.DojoPauseInput;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fully automatic Force: pushes positive zombies off the platform and never swings at negative ones. Port of the
 * reference mod's AutomaticForce + ForceTargetPriority with its constants:
 * <ul>
 *   <li>Value from the zombie's name (first signed number), else the helmet: diamond 30, gold/iron 10, anything else -30.</li>
 *   <li>Every zombie gets a direction to be pushed in; on the wrong side it walks to a safe spot behind the zombie first.
 *       <b>Different from the original:</b> not always the nearest edge, see {@link #pushDirection}.</li>
 *   <li>Zombies about to fall come first, then points per estimated time, distance to negative ones, progress so far.
 *       A target that doesn't move outward is given up for a moment.</li>
 *   <li>Only swings when the target itself is under the crosshair. With a sword, which also hits what stands next to it, not while
 *       a negative zombie is close to the line or the target (the original always waits then, which cost half the time).</li>
 *   <li>Sprint is let go for a tick after a hit, so the next one is a sprint hit again.</li>
 * </ul>
 * Simplified: a hit counts as delivered right away (the original waits for its packet), and there is no switch to allow
 * negative zombies.
 */
public final class AutomaticForce {
    private static final double SEARCH_RADIUS_SQ = 22.0 * 22.0;
    private static final double BELOW_TOLERANCE = 1.2;
    private static final double SAME_PLATFORM_Y_TOLERANCE = 2.4;
    private static final double ATTACK_MOVE_DIST = 3.75;
    private static final double ATTACK_REACH_PAD = 0.25;
    private static final int ATTACK_COOLDOWN_TICKS = 2;
    private static final double TARGET_AIM_Y_FACTOR = 0.6;
    private static final int PLATFORM_SCAN_RADIUS = 9;
    private static final double EDGE_SCAN_RADIUS = 8.25;
    private static final double FINISH_EDGE = 1.35;
    private static final double COMMIT_EDGE = 2.25;
    private static final double LANE_READY = 0.62;
    private static final double ANCHOR_REACHED = 0.82;
    private static final double NEGATIVE_CONE = 0.82;
    private static final double NEGATIVE_CLUSTER = 1.22;
    private static final double PROGRESS = 0.34;
    private static final int RECENT_TICKS = 16;
    private static final int ABANDON_TICKS = 18;
    private static final long LIFE_MS = 10_100;
    private static final Pattern POINTS = Pattern.compile("[-+]?\\d+");

    private static final PlayerController.Feature feature =
            PlayerController.feature("AutomaticForce", AutomaticForce::isActive, 10);

    private static boolean running;
    private static boolean isPaused;
    private static int lastAttackTick = -1000;
    private static int sprintResetUntil;
    private static Integer currentId;
    private static final Map<Integer, Track> tracked = new HashMap<>();

    /** What is remembered about a zombie between ticks. */
    private static final class Track {
        long expiresAt;
        int seenTick;
        double lastEdge = Double.NaN;
        double bestEdge = Double.NaN;
        double startEdge = Double.NaN;
        double edgeVelocity;
        int progressTick = -1;
        int startedTick = -1;
        int hits;
        int badHits;
        int pendingTick = -1;
        double pendingEdge;
        int abandonedUntil;
        boolean restart;
    }

    /** A positive zombie as it is this tick. dirX/dirZ is the way to push it, edge how far it is. */
    private record Candidate(Zombie zombie, int value, Track track, double edge, double dirX, double dirZ, Vec3 anchor,
                             double alignment, double negativeDistance, boolean risk, boolean reachable, boolean oneStep) {
        int id() {
            return zombie.getId();
        }

        double nearEdge() {
            return Double.isFinite(edge) ? Math.clamp(edge, 0.35, 7.5) : 7.5;
        }

        boolean finishNow() {
            return !risk && alignment >= LANE_READY && nearEdge() <= FINISH_EDGE && (reachable || oneStep);
        }

        boolean reposition() {
            return alignment < LANE_READY;
        }

        double progress() {
            return Double.isFinite(track.startEdge) && Double.isFinite(edge) ? track.startEdge - edge : 0;
        }

        int sinceProgress(int tick) {
            return track.progressTick >= 0 ? tick - track.progressTick : Integer.MAX_VALUE;
        }

        int onTarget(int tick) {
            return track.startedTick >= 0 ? tick - track.startedTick : 0;
        }

        private double bestNearEdge() {
            return Double.isFinite(track.bestEdge) ? Math.clamp(track.bestEdge, 0.35, 7.5) : 7.5;
        }

        boolean liveEdge(int tick) {
            return !risk && (nearEdge() <= COMMIT_EDGE
                    || bestNearEdge() <= COMMIT_EDGE && nearEdge() <= 3.1 && sinceProgress(tick) <= RECENT_TICKS);
        }

        boolean stale(int tick) {
            return bestNearEdge() <= COMMIT_EDGE && nearEdge() > 3.1 && sinceProgress(tick) > RECENT_TICKS;
        }

        boolean chaseStalled(int tick) {
            return track.hits == 0 && onTarget(tick) >= 22 && !reachable && !oneStep && nearEdge() > COMMIT_EDGE;
        }

        boolean commit(int tick) {
            if (finishNow() || liveEdge(tick)) {
                return true;
            }
            return !stale(tick) && !chaseStalled(tick)
                    && (track.edgeVelocity > 0.18 || sinceProgress(tick) <= RECENT_TICKS || track.hits > 0 && progress() >= PROGRESS);
        }

        boolean giveUp(int tick) {
            if (liveEdge(tick)) {
                return false;
            }
            boolean stuck = sinceProgress(tick) > RECENT_TICKS;
            return stale(tick) || chaseStalled(tick)
                    || stuck && progress() < PROGRESS && (track.badHits >= 4 || track.hits > 0 && onTarget(tick) >= 24)
                    || stuck && onTarget(tick) >= 12 && track.hits > 0 && alignment < 0;
        }

        double score(double distance, long now) {
            long left = Math.max(track.expiresAt - now, 0);
            double ticks = distance / 0.18 + nearEdge() / 0.3 + (reachable && nearEdge() <= FINISH_EDGE ? 1 : track.hits > 0 ? 2 : 4);
            return value / Math.max(ticks, 1)
                    + (nearEdge() <= COMMIT_EDGE ? 2.2 : 0)
                    + Math.clamp(Math.min(negativeDistance, 6) - 1.65, -1.65, 3) * 0.45
                    + Math.clamp(alignment, -1, 1)
                    + (left < 1200 ? -1.5 : left < 2600 ? 0.6 : 0)
                    + Math.clamp(track.edgeVelocity, -1, 1) * 1.5
                    - track.badHits * 0.55;
        }
    }

    private AutomaticForce() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(AutomaticForce::tick);
    }

    private static boolean isActive() {
        return Config.get().fullyAutomaticForce && AutoDojo.isChallengeActive(AutoDojo.Challenge.FORCE);
    }

    private static void reset() {
        feature.cancel();
        isPaused = false;
        currentId = null;
        tracked.clear();
        sprintResetUntil = 0;
        lastAttackTick = -1000;
        if (running) {
            AutoDojo.setSubtitle("");
        }
        running = false;
        DojoPauseInput.reset();
    }

    static int pointValue(Zombie zombie) {
        String name = zombieName(zombie);
        Matcher m = POINTS.matcher(name.replace(",", ""));
        if (m.find()) {
            try {
                return Integer.parseInt(m.group());
            } catch (NumberFormatException ignored) {
                // fall through to helmet
            }
        }
        Item helmet = zombie.getItemBySlot(EquipmentSlot.HEAD).getItem();
        if (helmet == Items.DIAMOND_HELMET) return 30;
        if (helmet == Items.GOLDEN_HELMET || helmet == Items.IRON_HELMET) return 10;
        return -30;
    }

    static boolean isNegative(Zombie zombie) {
        return pointValue(zombie) < 0 || zombieName(zombie).contains("-");
    }

    private static String zombieName(Zombie zombie) {
        Component name = zombie.getCustomName();
        return name == null ? "" : name.getString();
    }

    private static boolean isPotentialTarget(LocalPlayer player, Zombie zombie) {
        return zombie.isAlive() && !zombie.isRemoved()
                && player.distanceToSqr(zombie) <= SEARCH_RADIUS_SQ
                && zombie.getY() >= player.getY() - BELOW_TOLERANCE
                && Math.abs(zombie.getY() - player.getY()) <= SAME_PLATFORM_Y_TOLERANCE;
    }

    private static void tick(Minecraft mc) {
        if (!isActive()) {
            if (running) {
                reset();
            }
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            reset();
            return;
        }
        running = true;
        feature.capture();
        if (!feature.getOwnsInput()) {
            return;
        }
        if (AutoDojo.isAutomationBlockedByScreen()) {
            halt(player);
            return;
        }
        if (AutoDojo.getSubtitle().isEmpty() && !isPaused) {
            AutoDojo.setSubtitle("\u00a77[\u00a7cSneak to pause\u00a77]");
        }
        if (DojoPauseInput.consumeSneakTap()) {
            isPaused = !isPaused;
            currentId = null;
            AutoDojo.setSubtitle(isPaused ? "\u00a77[\u00a7cPAUSED\u00a77]" : "\u00a77[\u00a7cSneak to pause\u00a77]");
        }
        if (isPaused) {
            halt(player);
            return;
        }

        long now = System.currentTimeMillis();
        int tick = player.tickCount;
        List<Zombie> negatives = new ArrayList<>();
        List<Candidate> candidates = scan(mc, player, now, negatives);
        Candidate target = select(candidates, player, tick, now);
        if (target == null) {
            currentId = null;
            recenter(mc.level, player);
            return;
        }
        if (currentId == null || currentId != target.id()) {
            begin(target, tick);
        }
        if (tick <= sprintResetUntil && !target.finishNow()) {
            aimAt(player, target.zombie());
            walk(player, false, false);
        } else if (target.reposition()) {
            position(mc.level, player, target);
        } else {
            aimAt(player, target.zombie());
            combo(mc.level, player, target);
            attack(mc, player, target, tick);
        }
    }

    // ---------------------------------------------------------------- choosing a target

    private static List<Candidate> scan(Minecraft mc, LocalPlayer player, long now, List<Zombie> negatives) {
        int tick = player.tickCount;
        List<Zombie> positives = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Zombie zombie && isPotentialTarget(player, zombie)) {
                (isNegative(zombie) ? negatives : positives).add(zombie);
            }
        }
        // only swords hit what stands next to the target; anything else hits just what is under the crosshair
        boolean sweeps = player.getMainHandItem().is(net.minecraft.tags.ItemTags.SWORDS);
        List<Candidate> out = new ArrayList<>();
        for (Zombie z : positives) {
            Track t = tracked.computeIfAbsent(z.getId(), k -> {
                Track fresh = new Track();
                fresh.expiresAt = now + LIFE_MS;
                return fresh;
            });
            t.seenTick = tick;
            updateProgress(t, nearestEdge(mc.level, z.position())[2], tick);
            double[] edge = pushDirection(mc.level, player, z);
            Vec3 anchor = anchor(mc.level, player, z, edge[0], edge[1]);
            double dx = z.getX() - player.getX();
            double dz = z.getZ() - player.getZ();
            double length = Math.hypot(dx, dz);
            double alignment = length < 1.0E-5 ? -1 : (dx * edge[0] + dz * edge[1]) / length;
            double nearest = Double.POSITIVE_INFINITY;
            for (Zombie n : negatives) {
                nearest = Math.min(nearest, Math.hypot(n.getX() - z.getX(), n.getZ() - z.getZ()));
            }
            boolean reachable = inReach(player, z);
            boolean oneStep = reachable || player.distanceTo(z) <= 4.7 && length > 1.0E-5
                    && safeDirection(mc.level, player, dx / length, dz / length, false, 0.95, 0.12);
            boolean risk = sweeps && (nearest < NEGATIVE_CLUSTER || inCone(player, z, negatives));
            out.add(new Candidate(z, pointValue(z), t, edge[2], edge[0], edge[1], anchor, alignment, nearest, risk, reachable, oneStep));
        }
        tracked.values().removeIf(t -> tick - t.seenTick > 8);
        return out;
    }

    private static Candidate select(List<Candidate> all, LocalPlayer player, int tick, long now) {
        List<Candidate> open = new ArrayList<>(all);
        open.removeIf(c -> c.value() <= 0);
        if (open.stream().anyMatch(c -> tick >= c.track().abandonedUntil)) { // rather a given up one than none at all
            open.removeIf(c -> tick < c.track().abandonedUntil);
        }
        Candidate finish = open.stream().filter(Candidate::finishNow)
                .min(Comparator.comparingDouble(Candidate::nearEdge).thenComparing(c -> -c.value())
                        .thenComparingDouble(c -> player.distanceToSqr(c.zombie()))).orElse(null);
        if (finish != null) {
            return finish;
        }
        Candidate current = open.stream().filter(c -> currentId != null && c.id() == currentId).findFirst().orElse(null);
        if (current != null) {
            if (open.size() > 1 && current.giveUp(tick)) {
                current.track().abandonedUntil = tick + ABANDON_TICKS;
                current.track().restart = true;
                open.remove(current);
            } else if (tick <= sprintResetUntil || current.commit(tick)) {
                return current;
            }
        }
        return open.stream().max(Comparator.comparingDouble(c -> c.score(player.distanceTo(c.zombie()), now))).orElse(null);
    }

    private static void begin(Candidate c, int tick) {
        currentId = c.id();
        Track t = c.track();
        if (t.restart || t.startedTick < 0) {
            t.startedTick = tick;
            t.startEdge = c.edge();
            t.hits = 0;
            t.badHits = 0;
            t.pendingTick = -1;
            t.restart = false;
        }
    }

    /** Did the last hit move it outward? */
    private static void updateProgress(Track t, double edge, int tick) {
        if (!Double.isFinite(edge)) {
            return;
        }
        if (!Double.isFinite(t.lastEdge)) {
            t.lastEdge = edge;
            t.bestEdge = edge;
            t.progressTick = tick;
            return;
        }
        t.edgeVelocity = t.lastEdge - edge;
        if (edge < t.bestEdge - 0.12) {
            t.bestEdge = edge;
            t.progressTick = tick;
        }
        int since = tick - t.pendingTick;
        if (t.pendingTick >= 0 && since >= 4) {
            double moved = Double.isFinite(t.pendingEdge) ? t.pendingEdge - edge : t.edgeVelocity;
            if (moved >= 0.18 || edge <= COMMIT_EDGE) {
                t.badHits = 0;
                t.progressTick = tick;
            } else if (since >= 6) {
                t.badHits++;
            }
            if (moved >= 0.18 || since >= 6) {
                t.pendingTick = -1;
            }
        }
        t.lastEdge = edge;
    }

    /** A negative zombie close to the line from your eyes to the target. */
    private static boolean inCone(LocalPlayer player, Zombie target, List<Zombie> negatives) {
        Vec3 from = player.getEyePosition();
        Vec3 way = aimPoint(target).subtract(from);
        double length = way.lengthSqr();
        for (Zombie n : negatives) {
            Vec3 at = aimPoint(n);
            double t = length < 1.0E-5 ? 0 : Math.clamp(at.subtract(from).dot(way) / length, 0.0, 1.0);
            Vec3 off = at.subtract(from.add(way.scale(t)));
            if (Math.hypot(Math.hypot(off.x, off.z), off.y * 0.55) <= NEGATIVE_CONE) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- moving and hitting

    private static void attack(Minecraft mc, LocalPlayer player, Candidate c, int tick) {
        if (tick <= sprintResetUntil || tick - lastAttackTick < ATTACK_COOLDOWN_TICKS || !inReach(player, c.zombie())
                || c.risk() || !(mc.hitResult instanceof EntityHitResult hit) || hit.getEntity() != c.zombie()) {
            return;
        }
        feature.attack(c.zombie());
        lastAttackTick = tick;
        sprintResetUntil = tick + 1;
        Track t = c.track();
        t.expiresAt = System.currentTimeMillis() + LIFE_MS;
        t.hits++;
        t.pendingTick = tick;
        t.pendingEdge = t.lastEdge;
    }

    /** Run at the zombie, pushing it outward; stop short of the edge. */
    private static void combo(Level level, LocalPlayer player, Candidate c) {
        double dx = c.zombie().getX() - player.getX();
        double dz = c.zombie().getZ() - player.getZ();
        double length = Math.hypot(dx, dz);
        boolean go = length > 1.0E-5 && c.edge() > FINISH_EDGE && yawError(player, dx, dz) <= 34
                && safeDirection(level, player, dx / length, dz / length, true, 1.55, 0.1);
        walk(player, go, go);
    }

    /** Get to the inner side of the zombie. */
    private static void position(Level level, LocalPlayer player, Candidate c) {
        if (c.anchor() != null && Math.hypot(c.anchor().x - player.getX(), c.anchor().z - player.getZ()) > ANCHOR_REACHED) {
            moveTo(level, player, c.anchor(), 34, true);
        } else {
            aimAt(player, c.zombie());
            walk(player, false, false);
        }
    }

    private static void recenter(Level level, LocalPlayer player) {
        Vec3 center = platformCenter(level, player);
        if (center != null && nearestEdge(level, player.position())[2] < 1.55
                && Math.hypot(center.x - player.getX(), center.z - player.getZ()) > 1.05) {
            moveTo(level, player, center, 44, false);
        } else {
            halt(player);
        }
    }

    private static void moveTo(Level level, LocalPlayer player, Vec3 point, int response, boolean maySprint) {
        double dx = point.x - player.getX();
        double dz = point.z - player.getZ();
        double distance = Math.hypot(dx, dz);
        feature.rotateTo(yawTo(player, point), 0, response, 720.0F, 0.15F, 0.0F);
        if (distance <= ANCHOR_REACHED) {
            walk(player, false, false);
            return;
        }
        double error = yawError(player, dx, dz);
        boolean step = error <= 72 && safeDirection(level, player, dx / distance, dz / distance, false, 1.25, 0.16);
        boolean sprint = maySprint && distance > 2.1 && error <= 38
                && safeDirection(level, player, dx / distance, dz / distance, true, 2.05, 0.12);
        walk(player, step || sprint, sprint);
    }

    private static void walk(LocalPlayer player, boolean forward, boolean sprint) {
        var o = Minecraft.getInstance().options;
        feature.setKeyDown(o.keyUp, forward);
        feature.setKeyDown(o.keySprint, sprint);
        if (!sprint) {
            player.setSprinting(false);
        }
    }

    private static void halt(LocalPlayer player) {
        feature.clearAim();
        walk(player, false, false);
    }

    private static void aimAt(LocalPlayer player, Zombie target) {
        Vec3 point = aimPoint(target);
        feature.rotateTo(yawTo(player, point), pitchTo(player, point), 28, 720.0F, 0.15F, 0.0F);
    }

    private static Vec3 aimPoint(Zombie z) {
        return new Vec3(z.getX(), z.getY() + z.getBbHeight() * TARGET_AIM_Y_FACTOR, z.getZ());
    }

    private static boolean inReach(LocalPlayer player, Zombie z) {
        return player.isWithinAttackRange(player.getMainHandItem(), z.getBoundingBox(), ATTACK_REACH_PAD)
                && player.distanceTo(z) <= ATTACK_MOVE_DIST;
    }

    private static double yawError(LocalPlayer player, double dx, double dz) {
        return Math.abs(Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - player.getYRot()));
    }

    // ---------------------------------------------------------------- the platform

    /** Direction and distance to the nearest edge; infinite if there is none near. */
    private static double[] nearestEdge(Level level, Vec3 pos) {
        double[] best = {0, 1, Double.POSITIVE_INFINITY};
        for (int i = 0; i < 24; i++) {
            double angle = Math.PI * 2 * i / 24;
            double x = Math.cos(angle);
            double z = Math.sin(angle);
            double distance = edgeDistance(level, pos, x, z);
            if (distance < best[2]) {
                best = new double[] {x, z, distance};
            }
        }
        return best;
    }

    /**
     * Where to push this zombie, and how far the edge is that way. The original always takes the nearest edge and walks around the
     * zombie for it. Here hitting on from where you stand is compared with that detour, using the original's
     * estimates (0.3 blocks per tick pushed, 0.18 walked).
     */
    private static double[] pushDirection(Level level, LocalPlayer player, Zombie z) {
        double dx = z.getX() - player.getX();
        double dz = z.getZ() - player.getZ();
        double length = Math.max(Math.hypot(dx, dz), 1.0E-5);
        double[] best = {dx / length, dz / length, EDGE_SCAN_RADIUS}; // no edge near: just push it away from you
        double bestCost = EDGE_SCAN_RADIUS / 0.3;
        for (int i = -1; i < 24; i++) {
            double angle = i < 0 ? Math.atan2(dz, dx) : Math.PI * 2 * i / 24;
            double x = Math.cos(angle);
            double zz = Math.sin(angle);
            double edge = edgeDistance(level, z.position(), x, zz);
            double alignment = (dx * x + dz * zz) / length;
            double walk = alignment >= LANE_READY ? 0
                    : Math.hypot(z.getX() - x * 2.25 - player.getX(), z.getZ() - zz * 2.25 - player.getZ()) + (alignment < 0 ? 1.5 : 0);
            double cost = edge / 0.3 + walk / 0.18 + (1 - alignment) * 4;
            if (cost < bestCost) {
                bestCost = cost;
                best = new double[] {x, zz, edge};
            }
        }
        return best;
    }

    private static double edgeDistance(Level level, Vec3 pos, double x, double z) {
        for (double probe = 0.45; probe <= EDGE_SCAN_RADIUS; probe += 0.35) {
            if (!hasFloor(level, pos.x + x * probe, pos.y, pos.z + z * probe)) {
                return probe;
            }
        }
        return Double.POSITIVE_INFINITY;
    }

    /** The closest safe spot on the inner side of the zombie. */
    private static Vec3 anchor(Level level, LocalPlayer player, Zombie z, double dirX, double dirZ) {
        Vec3 best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (double back : new double[] {2.25, 2.65, 3.05}) {
            for (double side : new double[] {0, -0.78, 0.78, -1.18, 1.18}) {
                Vec3 p = new Vec3(z.getX() - dirX * back - dirZ * side, player.getY(), z.getZ() - dirZ * back + dirX * side);
                double distance = Math.hypot(p.x - player.getX(), p.z - player.getZ());
                if (distance < bestDistance && hasFloor(level, p.x, p.y, p.z)
                        && !solid(level, BlockPos.containing(p)) && !solid(level, BlockPos.containing(p).above())) {
                    best = p;
                    bestDistance = distance;
                }
            }
        }
        return best;
    }

    private static boolean safeDirection(Level level, LocalPlayer player, double dirX, double dirZ, boolean sprinting, double farthest, double side) {
        for (double ahead : sprinting ? new double[] {0.45, 0.9, 1.25, farthest} : new double[] {0.35, 0.7, farthest}) {
            for (double s : new double[] {0, -side, side}) {
                if (!hasFloor(level, player.getX() + dirX * ahead - dirZ * s, player.getY(), player.getZ() + dirZ * ahead + dirX * s)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Vec3 platformCenter(Level level, LocalPlayer player) {
        int n = 0;
        double x = 0;
        double z = 0;
        for (int dx = -PLATFORM_SCAN_RADIUS; dx <= PLATFORM_SCAN_RADIUS; dx++) {
            for (int dz = -PLATFORM_SCAN_RADIUS; dz <= PLATFORM_SCAN_RADIUS; dz++) {
                BlockPos pos = BlockPos.containing(player.getX() + dx, player.getY() - 1, player.getZ() + dz);
                if (solid(level, pos)) {
                    n++;
                    x += pos.getX() + 0.5;
                    z += pos.getZ() + 0.5;
                }
            }
        }
        return n < 12 ? null : new Vec3(x / n, player.getY(), z / n);
    }

    private static boolean hasFloor(Level level, double x, double y, double z) {
        BlockPos below = BlockPos.containing(x, y, z).below();
        return solid(level, below) || solid(level, below.below()) || solid(level, below.below(2));
    }

    private static boolean solid(Level level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos, CollisionContext.empty()).isEmpty();
    }

    private static float yawTo(LocalPlayer player, Vec3 target) {
        Vec3 eye = player.getEyePosition();
        return (float) Math.toDegrees(Math.atan2(-(target.x - eye.x), target.z - eye.z));
    }

    private static float pitchTo(LocalPlayer player, Vec3 target) {
        Vec3 eye = player.getEyePosition();
        double dx = target.x - eye.x;
        double dz = target.z - eye.z;
        return (float) Math.toDegrees(-Math.atan2(target.y - eye.y, Math.sqrt(dx * dx + dz * dz)));
    }
}
