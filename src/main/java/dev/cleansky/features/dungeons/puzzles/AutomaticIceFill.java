package dev.cleansky.features.dungeons.puzzles;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Automatic Ice Fill (UAYOR), port of the reference mod's AutomaticIceFill + IceFillWalkerLogic +
 * IceFillStairLogic: once you step onto the first block of a floor, it walks the Ice Fill Solver's
 * route with the movement keys (sneaking, with the original's ice-slip compensation), climbs the stairs
 * to the next floor and stops after the third. Wrong-block / diagonal messages, menus, an unfocused
 * window or leaving the route stop it; step onto the start block again to resume.
 */
public final class AutomaticIceFill {
    private record Point(double x, double z) {}

    private record Keys(boolean forward, boolean back, boolean left, boolean right) {
        static final Keys NONE = new Keys(false, false, false, false);
    }

    private record Plan(BlockPos from, BlockPos to, List<int[]> columns) {}

    private static final class Stairs {
        final Plan plan;
        final int startedTick;
        double bestDistance = Double.POSITIVE_INFINITY;
        int progressTick;
        boolean centered;
        int jumpTick = Integer.MIN_VALUE;

        Stairs(Plan plan, int tick) {
            this.plan = plan;
            this.startedTick = tick;
            this.progressTick = tick;
        }

        void resetPhase(int tick) {
            bestDistance = Double.POSITIVE_INFINITY;
            progressTick = tick;
        }

        boolean expired(int tick, double distance) {
            if (distance < bestDistance - 0.03) {
                bestDistance = distance;
                progressTick = tick;
            }
            return tick - startedTick >= 120 || tick - progressTick >= 40;
        }
    }

    private static final double SLIP = 8.242144177449171;
    private static final Pattern FORMATTING = Pattern.compile("(?i)§[0-9A-FK-OR]");

    private static boolean puzzleCompleted;

    private static final PlayerController.Feature control = PlayerController.feature("AutomaticIceFill",
            () -> Config.get().automaticIceFill && inRoom() && !puzzleCompleted, 10);

    private static List<BlockPos> activePath;
    private static BlockPos activeStart;
    private static int pathIndex;
    private static Keys appliedKeys = Keys.NONE;
    private static boolean keysInitialized;
    private static boolean sneakApplied;
    private static boolean jumpApplied;
    private static int releasedMovementTicks;
    private static Stairs stairs;
    private static BlockPos manualRecoveryStart;

    private AutomaticIceFill() {}

    private static boolean inRoom() {
        DungeonRooms.Room room = DungeonRooms.current();
        return ScoreboardUtil.inDungeon() && room != null && "puzzle".equals(room.type()) && "Ice Fill".equals(room.name());
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> tick(mc));
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> resetSession());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> resetSession());
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> handleFailureMessage(message.getString()));
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, ts) -> handleFailureMessage(message.getString()));
        dev.cleansky.gui.MovableHud.register("automatic_ice_fill", "Ice Fill", (gw, gh) -> new int[] {gw / 2 - 90, gh - 72, 180, 10}, (ctx, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (!Config.get().automaticIceFill || !inRoom() || mc.gui.screen() != null || puzzleCompleted) {
                return;
            }
            String msg = activePath == null && stairs == null ? "Step onto the first block to activate!" : "Finishing Puzzle!";
            String text = "§d§lCS §dIce Fill §7>> §a" + msg;
            ctx.text(mc.font, text, ctx.guiWidth() / 2 - mc.font.width(text) / 2, ctx.guiHeight() - 72, 0xFFFFFFFF);
        });
    }

    // ---- walker logic (IceFillWalkerLogic) ----

    private static boolean atWaypoint(double x, double y, double z, BlockPos p) {
        return (int) Math.floor(x) == p.getX() && (int) Math.floor(z) == p.getZ() && Math.abs(y - p.getY()) <= 0.6;
    }

    private static double segLen(double x, double z) {
        double l = Math.hypot(x, z);
        return l > 1.0E-6 ? l : 1.0;
    }

    private static Point steeringTarget(Point player, Point velocity, Point target, Point next) {
        double leadX = target.x();
        double leadZ = target.z();
        if (next != null) {
            double sx = next.x() - target.x();
            double sz = next.z() - target.z();
            double l = segLen(sx, sz);
            leadX += sx / l * 0.2;
            leadZ += sz / l * 0.2;
        }
        double toLeadX = leadX - player.x();
        double toLeadZ = leadZ - player.z();
        double distanceToLead = Math.max(Math.hypot(toLeadX, toLeadZ), 1.0E-4);
        double dirX = toLeadX / distanceToLead;
        double dirZ = toLeadZ / distanceToLead;
        double speed = Math.hypot(velocity.x(), velocity.z());
        double parallelSpeed = speed > 1.0E-4 ? velocity.x() * dirX + velocity.z() * dirZ : 0.0;
        double slipX = velocity.x() * SLIP;
        double slipZ = velocity.z() * SLIP;
        double parallelSlip = parallelSpeed * SLIP;
        double parallelSlipX = dirX * parallelSlip;
        double parallelSlipZ = dirZ * parallelSlip;
        double perpX = slipX - parallelSlipX;
        double perpZ = slipZ - parallelSlipZ;
        double stopDistance = Math.abs(parallelSlip);
        double braking = stopDistance > distanceToLead + 0.15 ? (stopDistance - distanceToLead - 0.15) / stopDistance : 0.0;
        if (next != null) {
            double sx = next.x() - target.x();
            double sz = next.z() - target.z();
            double l = segLen(sx, sz);
            double straightness = sx / l * dirX + sz / l * dirZ;
            braking *= straightness > 0.65 ? 0.25 : (straightness > 0.35 ? 0.55 : 1.0);
        }
        braking *= 0.3;
        double lateral = (player.x() - target.x()) * -dirZ + (player.z() - target.z()) * dirX;
        double centered = Math.clamp(lateral, -0.6, 0.6);
        double nudgeX = -dirZ * centered * 0.5;
        double nudgeZ = dirX * centered * 0.5;
        double cancelX = Math.clamp(parallelSlipX * braking + perpX * 1.15, -8.0, 8.0);
        double cancelZ = Math.clamp(parallelSlipZ * braking + perpZ * 1.15, -8.0, 8.0);
        return new Point(leadX - cancelX + nudgeX, leadZ - cancelZ + nudgeZ);
    }

    private static Keys movementKeys(float viewYaw, double dx, double dz) {
        if (Math.hypot(dx, dz) < 1.0E-6) {
            return Keys.NONE;
        }
        double yaw = Math.toRadians(viewYaw);
        double forward = dx * -Math.sin(yaw) + dz * Math.cos(yaw);
        double side = dx * Math.cos(yaw) + dz * Math.sin(yaw);
        return switch ((int) Math.floor(Math.atan2(side, forward) / (Math.PI / 4) + 0.5)) {
            case -4, 4 -> new Keys(false, true, false, false);
            case -3 -> new Keys(false, true, false, true);
            case -2 -> new Keys(false, false, false, true);
            case -1 -> new Keys(true, false, false, true);
            case 0 -> new Keys(true, false, false, false);
            case 1 -> new Keys(true, false, true, false);
            case 2 -> new Keys(false, false, true, false);
            case 3 -> new Keys(false, true, true, false);
            default -> Keys.NONE;
        };
    }

    private static boolean shouldAdvance(int index, Point player, Point velocity, Point target, Point next) {
        double dx = target.x() - player.x();
        double dz = target.z() - player.z();
        double d2 = dx * dx + dz * dz;
        double radius = index == 0 ? 0.45 : 0.85;
        if (d2 > radius * radius) {
            return false;
        }
        if (next != null) {
            double sx = next.x() - target.x();
            double sz = next.z() - target.z();
            double l = segLen(sx, sz);
            double forwardVelocity = velocity.x() * sx / l + velocity.z() * sz / l;
            return !(forwardVelocity < -0.05 && d2 > 0.0225);
        }
        return true;
    }

    /** IceFillStairLogic.plan: one block up, straight, 1–3 blocks long. */
    private static Plan stairPlan(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX();
        int dz = to.getZ() - from.getZ();
        int length = Math.abs(dx) + Math.abs(dz);
        if (to.getY() - from.getY() != 1 || (dx != 0 && dz != 0) || length < 1 || length >= 4) {
            return null;
        }
        List<int[]> cols = new ArrayList<>();
        for (int i = 0; i <= length; i++) {
            cols.add(new int[] {from.getX() + Integer.signum(dx) * i, from.getZ() + Integer.signum(dz) * i});
        }
        return new Plan(from, to, cols);
    }

    // ---- automation ----

    private static Point center(BlockPos p) {
        return new Point(p.getX() + 0.5, p.getZ() + 0.5);
    }

    private static List<List<BlockPos>> paths() {
        return IceFillSolver.automationPaths().stream().filter(p -> !p.isEmpty()).toList();
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        Level level = mc.level;
        boolean inRoom = inRoom();
        if (!(Config.get().automaticIceFill && inRoom && player != null && level != null && mc.gui.screen() == null && mc.isWindowActive())) {
            if (Config.get().automaticIceFill && inRoom) {
                if (stairs != null) {
                    manualRecoveryStart = stairs.plan.to();
                }
                stopFollowing();
            } else {
                resetSession();
            }
            return;
        }
        List<List<BlockPos>> paths = paths();
        if (paths.isEmpty()) {
            stopFollowing();
            return;
        }
        if (puzzleCompleted) {
            return;
        }
        if (stairs != null) {
            followStairs(stairs, player, level, paths);
            return;
        }
        if (activePath != null) {
            List<BlockPos> updated = paths.stream().filter(p -> p.get(0).equals(activeStart)).findFirst().orElse(null);
            if (updated != null && updated.equals(activePath)) {
                activePath = updated;
            } else {
                manualRecoveryStart = updated != null ? updated.get(0) : null;
                stopFollowing();
            }
        }
        if (activePath == null && !armPathAtStart(paths, player)) {
            return;
        }
        if (activeStart == null) {
            stopFollowing();
            return;
        }
        if (releasedMovementTicks < 2) {
            if (!atWaypoint(player.getX(), player.getY(), player.getZ(), activeStart)) {
                stopFollowing();
                return;
            }
            releasedMovementTicks = movementKeysReleased(mc) ? releasedMovementTicks + 1 : 0;
            if (releasedMovementTicks < 2) {
                return;
            }
        }
        BlockPos target = validTarget(level);
        if (target == null) {
            return;
        }
        Point playerPoint = new Point(player.getX(), player.getZ());
        Point velocity = new Point(player.getDeltaMovement().x, player.getDeltaMovement().z);
        if (atWaypoint(player.getX(), player.getY(), player.getZ(), target)) {
            BlockPos next = pathIndex + 1 < activePath.size() ? activePath.get(pathIndex + 1) : null;
            if (shouldAdvance(pathIndex, playerPoint, velocity, center(target), next == null ? null : center(next))) {
                pathIndex++;
                target = validTarget(level);
                if (target == null) {
                    return;
                }
            }
        }
        Point targetPoint = center(target);
        double d2 = sq(targetPoint.x() - player.getX()) + sq(targetPoint.z() - player.getZ());
        if (d2 > 9.0 || Math.abs(player.getY() - target.getY()) > 1.1) {
            stopFollowing();
            return;
        }
        BlockPos next = pathIndex + 1 < activePath.size() ? activePath.get(pathIndex + 1) : null;
        Point steering = steeringTarget(playerPoint, velocity, targetPoint, next == null ? null : center(next));
        applyMovement(movementKeys(player.getYRot(), steering.x() - player.getX(), steering.z() - player.getZ()), true, false);
    }

    private static double sq(double v) {
        return v * v;
    }

    private static boolean armPathAtStart(List<List<BlockPos>> paths, LocalPlayer player) {
        for (List<BlockPos> path : paths) {
            BlockPos start = path.get(0);
            if ((manualRecoveryStart == null || start.equals(manualRecoveryStart))
                    && atWaypoint(player.getX(), player.getY(), player.getZ(), start)) {
                activePath = path;
                activeStart = start;
                pathIndex = 1;
                releasedMovementTicks = 0;
                manualRecoveryStart = null;
                return true;
            }
        }
        return false;
    }

    private static boolean movementKeysReleased(Minecraft mc) {
        return !mc.options.keyUp.isDown() && !mc.options.keyDown.isDown() && !mc.options.keyLeft.isDown() && !mc.options.keyRight.isDown();
    }

    private static void handleFailureMessage(String raw) {
        String message = FORMATTING.matcher(raw).replaceAll("").trim();
        if (message.equals("Oops! You stepped on the wrong block!") || message.equals("Don't move diagonally! Bad!")) {
            if (stairs != null) {
                manualRecoveryStart = stairs.plan.to();
            }
            stopFollowing();
        }
    }

    private static boolean feetClear(Level level, BlockPos pos) {
        BlockState feet = level.getBlockState(pos);
        if (feet.getCollisionShape(level, pos).isEmpty()) {
            return true;
        }
        return feet.getBlock() instanceof SnowLayerBlock && feet.getValue(SnowLayerBlock.LAYERS) == 1;
    }

    private static BlockPos validTarget(Level level) {
        if (activePath == null) {
            return null;
        }
        if (pathIndex >= activePath.size()) {
            beginStairs(activePath, level);
            return null;
        }
        BlockPos target = activePath.get(pathIndex);
        BlockPos support = target.below();
        boolean hasSupport = !level.getBlockState(support).getCollisionShape(level, support).isEmpty();
        boolean headClear = level.getBlockState(target.above()).getCollisionShape(level, target.above()).isEmpty();
        if (hasSupport && feetClear(level, target) && headClear) {
            return target;
        }
        stopFollowing();
        return null;
    }

    private static void applyMovement(Keys keys, boolean sneak, boolean jump) {
        Minecraft mc = Minecraft.getInstance();
        control.capture();
        if (!control.getOwnsInput()) {
            control.cancel();
            keysInitialized = false;
            return;
        }
        if (!keysInitialized || appliedKeys.forward() != keys.forward()) {
            control.setKeyDown(mc.options.keyUp, keys.forward());
        }
        if (!keysInitialized || appliedKeys.back() != keys.back()) {
            control.setKeyDown(mc.options.keyDown, keys.back());
        }
        if (!keysInitialized || appliedKeys.left() != keys.left()) {
            control.setKeyDown(mc.options.keyLeft, keys.left());
        }
        if (!keysInitialized || appliedKeys.right() != keys.right()) {
            control.setKeyDown(mc.options.keyRight, keys.right());
        }
        if (!keysInitialized || sneakApplied != sneak) {
            control.setKeyDown(mc.options.keyShift, sneak);
        }
        if (!keysInitialized || jumpApplied != jump) {
            control.setKeyDown(mc.options.keyJump, jump);
        }
        appliedKeys = keys;
        sneakApplied = sneak;
        jumpApplied = jump;
        keysInitialized = true;
    }

    private static void stopFollowing() {
        Minecraft mc = Minecraft.getInstance();
        if (keysInitialized) {
            if (appliedKeys.forward()) {
                control.setKeyDown(mc.options.keyUp, false);
            }
            if (appliedKeys.back()) {
                control.setKeyDown(mc.options.keyDown, false);
            }
            if (appliedKeys.left()) {
                control.setKeyDown(mc.options.keyLeft, false);
            }
            if (appliedKeys.right()) {
                control.setKeyDown(mc.options.keyRight, false);
            }
            if (sneakApplied) {
                control.setKeyDown(mc.options.keyShift, false);
            }
            if (jumpApplied) {
                control.setKeyDown(mc.options.keyJump, false);
            }
        }
        activePath = null;
        activeStart = null;
        pathIndex = 0;
        appliedKeys = Keys.NONE;
        sneakApplied = false;
        jumpApplied = false;
        keysInitialized = false;
        releasedMovementTicks = 0;
        stairs = null;
        control.cancel();
    }

    private static void resetSession() {
        stopFollowing();
        manualRecoveryStart = null;
        puzzleCompleted = false;
    }

    private static void beginStairs(List<BlockPos> path, Level level) {
        List<List<BlockPos>> all = IceFillSolver.automationPaths();
        int floor = -1;
        for (int i = 0; i < all.size(); i++) {
            if (!all.get(i).isEmpty() && all.get(i).get(0).equals(activeStart)) {
                floor = i;
                break;
            }
        }
        BlockPos next = floor + 1 < all.size() && floor >= 0 && !all.get(floor + 1).isEmpty() ? all.get(floor + 1).get(0) : null;
        if (floor == 2) {
            stopFollowing();
            puzzleCompleted = true;
        } else if (floor >= 0 && next != null) {
            Plan plan = stairPlan(path.get(path.size() - 1), next);
            LocalPlayer player = Minecraft.getInstance().player;
            if (plan != null && stairCorridorClear(level, plan)) {
                stairs = new Stairs(plan, player != null ? player.tickCount : 0);
                applyMovement(Keys.NONE, true, false);
            } else {
                failStairs(next);
            }
        } else {
            applyMovement(Keys.NONE, true, false);
        }
    }

    private static boolean stairCorridorClear(Level level, Plan plan) {
        for (int[] c : plan.columns()) {
            int x = c[0];
            int z = c[1];
            if (!level.hasChunk(x >> 4, z >> 4)) {
                return false;
            }
            boolean supported = false;
            for (int y = plan.from().getY() - 1; y < plan.to().getY(); y++) {
                BlockPos pos = new BlockPos(x, y, z);
                if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                    supported = true;
                    break;
                }
            }
            BlockPos feet = new BlockPos(x, plan.to().getY(), z);
            if (!(supported && feetClear(level, feet) && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty())) {
                return false;
            }
        }
        return true;
    }

    private static void followStairs(Stairs t, LocalPlayer player, Level level, List<List<BlockPos>> paths) {
        Plan plan = t.plan;
        BlockPos destination = plan.to();
        List<BlockPos> nextPath = paths.stream().filter(p -> p.get(0).equals(destination)).findFirst().orElse(null);
        if (nextPath == null || !stairCorridorClear(level, plan)) {
            failStairs(destination);
            return;
        }
        BlockPos point = t.centered ? plan.to() : plan.from();
        double distance = Math.hypot(point.getX() + 0.5 - player.getX(), point.getZ() + 0.5 - player.getZ());
        boolean alongZ = plan.from().getX() == plan.to().getX();
        double lateral = alongZ ? Math.abs(player.getX() - plan.from().getX() - 0.5) : Math.abs(player.getZ() - plan.from().getZ() - 0.5);
        double along = alongZ ? player.getZ() : player.getX();
        int low = alongZ ? Math.min(plan.from().getZ(), plan.to().getZ()) : Math.min(plan.from().getX(), plan.to().getX());
        int high = alongZ ? Math.max(plan.from().getZ(), plan.to().getZ()) : Math.max(plan.from().getX(), plan.to().getX());
        if (lateral > 0.8 || along < low - 0.3 || along > high + 1.3 || player.getY() < plan.from().getY() - 0.6
                || player.getY() > plan.to().getY() + 1.5 || t.expired(player.tickCount, distance)) {
            failStairs(destination);
            return;
        }
        if (!t.centered) {
            if (distance <= 0.18 && Math.hypot(player.getDeltaMovement().x, player.getDeltaMovement().z) < 0.08) {
                t.centered = true;
                t.resetPhase(player.tickCount);
                applyMovement(Keys.NONE, true, false);
            } else {
                Point target = steeringTarget(new Point(player.getX(), player.getZ()),
                        new Point(player.getDeltaMovement().x, player.getDeltaMovement().z), center(plan.from()), null);
                applyMovement(movementKeys(player.getYRot(), target.x() - player.getX(), target.z() - player.getZ()), false, false);
            }
        } else if (distance <= 0.3 && Math.abs(player.getY() - plan.to().getY()) <= 0.15 && player.onGround()) {
            stairs = null;
            activePath = nextPath;
            activeStart = destination;
            pathIndex = 1;
            releasedMovementTicks = 2;
            applyMovement(Keys.NONE, false, false);
        } else {
            boolean jump = player.horizontalCollision && player.onGround()
                    && (t.jumpTick == Integer.MIN_VALUE || player.tickCount - t.jumpTick >= 10);
            if (jump) {
                t.jumpTick = player.tickCount;
            }
            applyMovement(movementKeys(player.getYRot(), plan.to().getX() + 0.5 - player.getX(), plan.to().getZ() + 0.5 - player.getZ()), true, jump);
        }
    }

    private static void failStairs(BlockPos nextStart) {
        stopFollowing();
        manualRecoveryStart = nextStart;
    }
}
