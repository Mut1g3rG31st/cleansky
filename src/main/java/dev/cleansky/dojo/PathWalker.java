package dev.cleansky.dojo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Util;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Follows a {@link PathFinder} way: every tick {@link #steer} says which point to head for and whether to jump.
 * It presses nothing itself. If the target is in a straight walkable line, no search is needed. The search runs in the
 * background so the game doesn't stutter (the original searches on the game thread). Corners are rounded by heading for the
 * furthest point of the way that can be walked to directly; the original smooths them with a spline instead. If you get stuck: jump
 * after 10 ticks (as the original), new search after 30, give up after four searches without getting anywhere.
 */
public final class PathWalker {
    public enum Status { ARRIVED, MOVING, SEARCHING, FAILED }

    /** @param aim point on the ground to head for (null unless MOVING) */
    public record Step(Status status, Vec3 aim, boolean forward, boolean jump) {
        static final Step ARRIVED = new Step(Status.ARRIVED, null, false, false);
        static final Step SEARCHING = new Step(Status.SEARCHING, null, false, false);
        static final Step FAILED = new Step(Status.FAILED, null, false, false);
    }

    private static final long REPLAN_MS = 400L;
    private static final long RETRY_FAILED_MS = 1500L;

    private List<PathFinder.Point> points = List.of();
    private int index;
    private boolean complete;
    private Vec3 plannedFor;
    private CompletableFuture<PathFinder.Result> search;
    private Vec3 searchTarget;
    private long searchedAt;
    private String error;
    private ClientLevel level;
    private PathFinder.Ground ground;
    private int groundAge;
    private Vec3 stuckPos;
    private int stuckTicks;
    private Vec3 progressPos;
    private int searches;

    public void reset() {
        points = List.of();
        index = 0;
        plannedFor = null;
        search = null;
        searchTarget = null;
        searchedAt = 0L;
        error = null;
        ground = null;
        level = null;
        stuckPos = null;
        stuckTicks = 0;
        progressPos = null;
        searches = 0;
    }

    /** The points still ahead, for drawing. */
    public List<PathFinder.Point> ahead() {
        return index < points.size() ? points.subList(index, points.size()) : List.of();
    }

    public String error() {
        return error;
    }

    public Step steer(Vec3 target, double arriveDistance, PathFinder.Options options) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            reset();
            return Step.FAILED;
        }
        if (level != mc.level) {
            reset();
            level = mc.level;
        }
        if (ground == null || ++groundAge >= 10) {
            ground = new PathFinder.Ground(level); // blocks can change
            groundAge = 0;
        }
        Vec3 pos = p.position();
        double distance = Math.hypot(target.x - pos.x, target.z - pos.z);
        if (distance <= arriveDistance && Math.abs(target.y - pos.y) <= 2.5) {
            stuckTicks = 0;
            return Step.ARRIVED;
        }
        collect();
        if (p.onGround() && distance < 32 && Math.abs(target.y - pos.y) < 8 && ground.straight(pos, onFloor(target))) {
            points = List.of();
            plannedFor = null;
            error = null;
            return moving(p, target, false);
        }
        boolean moved = plannedFor == null || plannedFor.distanceTo(target) > Math.max(1.5, distance * 0.1);
        if (error != null && !moved && System.currentTimeMillis() - searchedAt < RETRY_FAILED_MS) {
            return Step.FAILED;
        }
        if (moved && p.onGround()) {
            request(pos, target, options);
        }
        if (points.isEmpty()) {
            return error != null && search == null ? Step.FAILED : Step.SEARCHING;
        }
        advance(p, pos);
        if (index >= points.size()) {
            if (complete) {
                // as close as you can stand; the target itself is e.g. in a wall or on a fence
                return distance <= arriveDistance + 3 ? Step.ARRIVED : Step.FAILED;
            }
            request(pos, target, options);
            return error != null && search == null ? Step.FAILED : Step.SEARCHING;
        }
        return follow(p, pos, target, options);
    }

    /** Entities may be in the air; use the floor under them. */
    private Vec3 onFloor(Vec3 target) {
        for (int i = 0; i <= 3; i++) {
            double h = ground.height(target.x, target.z, target.y - i);
            if (!Double.isNaN(h)) {
                return new Vec3(target.x, h, target.z);
            }
        }
        return target;
    }

    private void request(Vec3 from, Vec3 to, PathFinder.Options options) {
        long now = System.currentTimeMillis();
        if (search != null || now - searchedAt < REPLAN_MS) {
            return;
        }
        if (progressPos == null || progressPos.distanceTo(from) > 3) {
            progressPos = from;
            searches = 0;
        }
        searchedAt = now;
        searchTarget = to;
        ClientLevel world = level;
        search = CompletableFuture.supplyAsync(() -> PathFinder.find(world, from, to, options), Util.backgroundExecutor());
    }

    private void collect() {
        if (search == null || !search.isDone()) {
            return;
        }
        PathFinder.Result result;
        try {
            result = search.join();
        } catch (RuntimeException e) {
            result = null; // the world changed while it was being read: search again
        }
        search = null;
        plannedFor = searchTarget;
        if (result == null) {
            plannedFor = null;
            return;
        }
        error = result.error();
        points = result.points();
        complete = result.complete();
        index = 1;
        stuckTicks = 0;
        if (points.size() < 2 && error == null) {
            index = 0;
        }
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    private PathFinder.Move move(int i) {
        return i < points.size() ? points.get(i).move() : null;
    }

    private void advance(LocalPlayer p, Vec3 pos) {
        while (index < points.size()) {
            Vec3 to = points.get(index).pos();
            boolean sameHeight = Math.abs(pos.y - to.y) < 0.7;
            boolean walked = move(index) == PathFinder.Move.WALK;
            boolean last = index == points.size() - 1;
            double near = walked && !last && move(index + 1) == PathFinder.Move.WALK ? 0.35 : 0.55;
            if (sameHeight && (walked || p.onGround()) && (flat(pos, to) < near || !walked && passed(pos))) {
                index++;
            } else if (walked && move(index + 1) == PathFinder.Move.WALK && p.onGround()
                    && ground.straight(pos, points.get(index + 1).pos())) {
                index++;
            } else {
                return;
            }
        }
    }

    /** Landed a bit behind the point after a jump or a fall. */
    private boolean passed(Vec3 pos) {
        Vec3 a = points.get(index - 1).pos();
        Vec3 b = points.get(index).pos();
        double dx = b.x - a.x;
        double dz = b.z - a.z;
        return (pos.x - b.x) * dx + (pos.z - b.z) * dz >= 0 && flat(pos, b) < 2.5;
    }

    private Step follow(LocalPlayer p, Vec3 pos, Vec3 target, PathFinder.Options options) {
        PathFinder.Point point = points.get(index);
        Vec3 to = point.pos();
        if (p.onGround() && (to.y - pos.y > 1.3 || point.move() == PathFinder.Move.WALK && pos.y - to.y > 1.3)) {
            points = List.of(); // fell off the way
            plannedFor = null;
            return Step.SEARCHING;
        }
        if (stuckTicks >= 30) {
            stuckTicks = 0;
            if (++searches >= 4) {
                error = "stuck";
                points = List.of();
                plannedFor = target;
                searches = 0;
                searchedAt = System.currentTimeMillis();
                return Step.FAILED;
            }
            points = List.of();
            plannedFor = null;
            return Step.SEARCHING;
        }
        Vec3 v = p.getDeltaMovement();
        double speed = Math.hypot(v.x, v.z);
        double distance = flat(pos, to);
        Vec3 aim = to;
        boolean jump = false;
        switch (point.move()) {
            case WALK -> {
                if (move(index + 1) == PathFinder.Move.WALK && distance < 6 && p.onGround()) {
                    aim = ahead(pos, to, points.get(index + 1).pos());
                }
            }
            case JUMP -> jump = p.onGround() && to.y - pos.y > 0.6 && distance < 1.4 + 2 * speed;
            case GAP -> {
                Vec3 from = points.get(index - 1).pos();
                double length = Math.max(0.01, flat(from, to));
                double along = ((pos.x - from.x) * (to.x - from.x) + (pos.z - from.z) * (to.z - from.z)) / length;
                jump = p.onGround() && along >= Math.min(0.35, 0.6 - speed);
            }
            case DROP -> { }
        }
        return moving(p, aim, jump);
    }

    /** Rounds the corner at "to": the furthest point on the next line that can already be walked to directly. */
    private Vec3 ahead(Vec3 pos, Vec3 to, Vec3 next) {
        double length = flat(to, next);
        Vec3 best = to;
        for (double s = 0.5; s <= Math.min(length, 5); s += 0.5) {
            Vec3 q = to.lerp(next, s / length);
            Vec3 floor = onFloor(q);
            if (!ground.straight(pos, floor)) {
                break;
            }
            best = floor;
        }
        return best;
    }

    private Step moving(LocalPlayer p, Vec3 aim, boolean jump) {
        Vec3 pos = p.position();
        if (stuckPos == null || flat(stuckPos, pos) > 0.12) {
            stuckPos = pos;
            stuckTicks = 0;
        } else {
            stuckTicks++;
        }
        boolean forward = true;
        if (!p.onGround()) {
            // don't fly past the landing
            Vec3 v = p.getDeltaMovement();
            double dx = aim.x - pos.x;
            double dz = aim.z - pos.z;
            forward = Math.hypot(dx, dz) > 0.3 && v.x * dx + v.z * dz >= 0;
        }
        boolean unstick = stuckTicks >= 10 && stuckTicks % 10 < 3 && p.onGround();
        return new Step(Status.MOVING, aim, forward, jump || unstick || p.isInWater());
    }

    /** Yaw from the player to a point. */
    static float yawTo(Vec3 from, Vec3 to) {
        return (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(from.x - to.x, to.z - from.z)));
    }
}
