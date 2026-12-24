package dev.cleansky.features.dojo;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.Settings;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Singleplayer practice arena for {@link AutomaticSwiftness} (user request, not in the original):
 * {@code /cs swiftness}. Only works on the player's own integrated server; it changes that world directly
 * and sends nothing anywhere.
 *
 * <p>Builds a small platform in empty air and always places one lime wool target within jump range of the
 * block you stand on. Wool turns orange, then red, then vanishes; a block you reach turns
 * orange and keeps half its life.
 * Falling puts you back on the platform. Only air is ever replaced, so cleaning up restores the world.
 *
 * <p>Simplified (honestly): Hypixel's real block sequence, timings and scoring are unknown here, and there
 * is no ping. Good for watching movement, not proof that it works on Hypixel.
 *
 * <p>All arena state belongs to the server thread; the client is only reached through {@code mc.execute}.
 */
public final class SwiftnessTestArena {
    private static final int RADIUS = 12;
    private static final int CLEAR_BELOW = 8;
    private static final int CLEAR_ABOVE = 6;
    private static final int FALL_DEPTH = 5;
    private static final int START_DELAY_TICKS = 40;

    private static Run run;

    private SwiftnessTestArena() {}

    private static final class Wool {
        final int gap;
        int age;
        boolean reached;

        Wool(int gap) {
            this.gap = gap;
        }
    }

    /** Results per gap length. */
    private static final class Stats {
        int reached;
        int failed;
        int ticks;
    }

    private static final class Run {
        ServerLevel level;
        UUID player;
        BlockPos center;
        int maxGap;
        int lifeTicks;
        boolean heights;
        Vec3 oldPos;
        float oldYaw;
        float oldPitch;
        GameType oldMode;
        final Random random = new Random();
        final List<BlockPos> platform = new ArrayList<>();
        final Map<BlockPos, Wool> wool = new HashMap<>();
        final Stats[] stats = {new Stats(), new Stats(), new Stats(), new Stats()};
        BlockPos target;
        /** Block reached last: the next target is measured from here, even if another block is closer. */
        BlockPos standing;
        int delay = START_DELAY_TICKS;
        int points;
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(SwiftnessTestArena::tick);
        // before the player and the world are saved, so no arena blocks, position or game mode stay behind
        ServerPlayerEvents.LEAVE.register(player -> {
            if (run != null && run.player.equals(player.getUUID())) {
                end();
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> end());
    }

    /** Client thread. maxGap = largest number of empty blocks between two targets. */
    public static void start(int maxGap, int seconds, boolean heights) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            Chat.warn("\u00a77The Swiftness test arena only works in your own singleplayer world.");
            return;
        }
        if (!Config.get().fullyAutomaticSwiftness || Settings.uiOnly()) {
            Chat.warn("\u00a77The macro is off, so you play yourself. Turn on \u00a7fFully Automatic Swiftness\u00a77"
                    + " (and turn off UI Features Only) to watch it.");
        }
        UUID id = mc.player.getUUID();
        server.execute(() -> begin(server, id, maxGap, seconds * 20, heights));
    }

    /** Client thread. */
    public static void stop() {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) {
            Chat.warn("\u00a77No Swiftness test arena is running.");
            return;
        }
        server.execute(() -> {
            if (run == null) {
                say("\u00a77No Swiftness test arena is running.");
            }
            end();
        });
    }

    /** Server thread: ends whichever test or practice arena is running. False if there was none. */
    public static boolean endAll() {
        boolean any = run != null || DojoTestArena.isRunning() || dev.cleansky.features.dungeons.PracticeArena.isRunning()
                || dev.cleansky.features.dungeons.PracticeDevices.isRunning();
        end();
        DojoTestArena.end(null);
        dev.cleansky.features.dungeons.PracticeArena.end();
        dev.cleansky.features.dungeons.PracticeDevices.end();
        return any;
    }

    public static void say(String message) {
        Minecraft.getInstance().execute(() -> Chat.info(message));
    }

    private static void begin(MinecraftServer server, UUID id, int maxGap, int lifeTicks, boolean heights) {
        endAll();
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player == null) {
            return;
        }
        ServerLevel level = player.level();
        BlockPos center = findSpace(level, player.blockPosition(), RADIUS);
        if (center == null) {
            say("\u00a7cNo free air above you for the arena. Try somewhere more open or lower.");
            return;
        }
        Run r = new Run();
        r.level = level;
        r.player = id;
        r.center = center;
        r.maxGap = maxGap;
        r.lifeTicks = lifeTicks;
        r.heights = heights;
        r.oldPos = player.position();
        r.oldYaw = player.getYRot();
        r.oldPitch = player.getXRot();
        r.oldMode = player.gameMode();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos pos = center.offset(dx, 0, dz);
                r.platform.add(pos);
                set(level, pos, Blocks.CHISELED_STONE_BRICKS);
            }
        }
        run = r;
        player.setGameMode(GameType.ADVENTURE);
        toStart(r, player);
        Minecraft.getInstance().execute(() -> {
            AutoDojo.startSimulation(AutoDojo.Challenge.SWIFTNESS);
            SwiftnessGhost.start(center, maxGap + "," + lifeTicks + "," + heights);
        });
        say("\u00a7aSwiftness test started\u00a77: gaps up to \u00a7f" + maxGap + "\u00a77, wool lasts \u00a7f" + lifeTicks / 20
                + "s\u00a77. End it with \u00a7a/cs swiftness stop\u00a77.");
    }

    /** Lowest spot at least 20 blocks above the player whose whole box is air. */
    public static BlockPos findSpace(ServerLevel level, BlockPos from, int radius) {
        int clear = 0;
        int need = CLEAR_BELOW + CLEAR_ABOVE + 1;
        for (int y = Math.max(from.getY() + 20, level.getMinY()); y < level.getMaxY(); y++) {
            clear = layerIsAir(level, from, y, radius) ? clear + 1 : 0;
            if (clear >= need) {
                return new BlockPos(from.getX(), y - CLEAR_ABOVE, from.getZ());
            }
        }
        return null;
    }

    private static boolean layerIsAir(ServerLevel level, BlockPos from, int y, int radius) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (!level.getBlockState(new BlockPos(from.getX() + dx, y, from.getZ() + dz)).isAir()) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void tick(MinecraftServer server) {
        Run r = run;
        if (r == null) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(r.player);
        if (player == null || player.level() != r.level || !player.isAlive()) {
            end();
            return;
        }
        // sprinting must not stop because of hunger during a long test
        if (player.getFoodData().getFoodLevel() < 18) {
            player.getFoodData().setFoodLevel(20);
        }
        if (player.getY() < r.center.getY() - FALL_DEPTH) {
            Wool goal = r.target == null ? null : r.wool.get(r.target);
            if (goal != null) {
                r.stats[goal.gap].failed++;
                say("\u00a7cFell\u00a77 (gap \u00a7f" + goal.gap + "\u00a77, " + offset(player, r.target) + ")");
            } else {
                say("\u00a7cFell\u00a77 without a target");
            }
            clearWool(r);
            toStart(r, player);
            r.delay = START_DELAY_TICKS;
            return;
        }
        ageWool(r);
        if (r.target != null) {
            Wool goal = r.wool.get(r.target);
            if (goal == null) {
                r.target = null;
                r.delay = 0;
            } else if (standsOn(player, r.target)) {
                Stats s = r.stats[goal.gap];
                s.reached++;
                s.ticks += goal.age;
                goal.reached = true;
                // orange, not lime again: the macro would take a block that turns lime for a new target
                goal.age = r.lifeTicks / 2;
                set(r.level, r.target, Blocks.WOOL.orange());
                r.standing = r.target;
                r.target = null;
                r.delay = 0;
                int points = ++r.points;
                Minecraft.getInstance().execute(() -> {
                    AutoDojo.setSimulatedLines(List.of("Points: " + points));
                    SwiftnessGhost.point();
                });
            }
        }
        if (r.target == null && r.delay-- <= 0 && player.onGround()) {
            spawnTarget(r, player);
        }
    }

    private static String offset(ServerPlayer player, BlockPos target) {
        double d = Math.hypot(target.getX() + 0.5 - player.getX(), target.getZ() + 0.5 - player.getZ());
        return String.format(Locale.ROOT, "%.1f blocks from the target", d);
    }

    private static boolean standsOn(ServerPlayer player, BlockPos pos) {
        return player.onGround() && Math.abs(player.getY() - (pos.getY() + 1)) < 0.1
                && Math.abs(player.getX() - pos.getX() - 0.5) < 0.8 && Math.abs(player.getZ() - pos.getZ() - 0.5) < 0.8;
    }

    /** Lime for the first half of its life, then orange, then red, then gone. */
    private static void ageWool(Run r) {
        for (BlockPos pos : List.copyOf(r.wool.keySet())) {
            Wool w = r.wool.get(pos);
            w.age++;
            if (w.age >= r.lifeTicks) {
                r.wool.remove(pos);
                set(r.level, pos, Blocks.AIR);
                if (!w.reached) {
                    r.stats[w.gap].failed++;
                    say("\u00a7eTarget not reached in time\u00a77 (gap \u00a7f" + w.gap + "\u00a77)");
                }
            } else if (w.age == r.lifeTicks / 2) {
                set(r.level, pos, Blocks.WOOL.orange());
            } else if (w.age == r.lifeTicks * 3 / 4) {
                set(r.level, pos, Blocks.WOOL.red());
            }
        }
    }

    /** Next target: a random free spot in jump range of the block the player stands on. */
    private static void spawnTarget(Run r, ServerPlayer player) {
        BlockPos from = r.standing != null && r.wool.containsKey(r.standing) && standsOn(player, r.standing)
                ? r.standing : supportBlock(r, player);
        if (from == null) {
            return;
        }
        // from the middle of the platform the nearest free spots are two blocks away
        int maxGap = r.platform.contains(from) ? Math.max(1, r.maxGap) : r.maxGap;
        List<List<BlockPos>> byGap = new ArrayList<>();
        for (int gap = 0; gap <= maxGap; gap++) {
            byGap.add(new ArrayList<>());
        }
        int reach = maxGap + 1;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                int gap = Math.max(Math.abs(dx), Math.abs(dz)) - 1;
                // long diagonals would be further than a sprint jump
                if (gap < 0 || Math.hypot(dx, dz) > reach + 0.3) {
                    continue;
                }
                int dy = r.heights ? r.random.nextInt(3) - 1 : 0;
                if (gap == 3) {
                    dy = Math.min(dy, 0);
                }
                int y = Math.clamp(from.getY() + dy, r.center.getY() - 2, r.center.getY() + 2);
                BlockPos pos = new BlockPos(from.getX() + dx, y, from.getZ() + dz);
                if (Math.abs(pos.getX() - r.center.getX()) <= RADIUS && Math.abs(pos.getZ() - r.center.getZ()) <= RADIUS
                        && columnFree(r, pos) && pathFree(r, from, pos)) {
                    byGap.get(gap).add(pos);
                }
            }
        }
        byGap.removeIf(List::isEmpty);
        if (byGap.isEmpty()) {
            return;
        }
        // pick the gap first, otherwise the many far spots would crowd out the short jumps
        List<BlockPos> choices = byGap.get(r.random.nextInt(byGap.size()));
        BlockPos pos = choices.get(r.random.nextInt(choices.size()));
        int gap = Math.max(Math.abs(pos.getX() - from.getX()), Math.abs(pos.getZ() - from.getZ())) - 1;
        r.wool.put(pos, new Wool(gap));
        r.target = pos;
        set(r.level, pos, Blocks.WOOL.lime());
    }

    /** No arena block at, just below or in the head room above this spot. */
    private static boolean columnFree(Run r, BlockPos pos) {
        for (int dy = -3; dy <= 3; dy++) {
            if (!r.level.getBlockState(pos.above(dy)).isAir()) {
                return false;
            }
        }
        return true;
    }

    /** No other arena block high enough to be a wall between the two blocks. */
    private static boolean pathFree(Run r, BlockPos from, BlockPos to) {
        List<BlockPos> blocks = new ArrayList<>(r.platform);
        blocks.addAll(r.wool.keySet());
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        for (BlockPos pos : blocks) {
            if (pos.equals(from) || pos.getY() <= Math.min(from.getY(), to.getY())) {
                continue;
            }
            double rx = pos.getX() - from.getX();
            double rz = pos.getZ() - from.getZ();
            double t = Math.clamp((rx * dx + rz * dz) / (dx * dx + dz * dz), 0.0, 1.0);
            if (Math.hypot(rx - t * dx, rz - t * dz) < 1.3) {
                return false;
            }
        }
        return true;
    }

    /** The arena block closest under the player (also when standing on its edge). */
    private static BlockPos supportBlock(Run r, ServerPlayer player) {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        List<BlockPos> blocks = new ArrayList<>(r.platform);
        blocks.addAll(r.wool.keySet());
        for (BlockPos pos : blocks) {
            double d = Math.hypot(pos.getX() + 0.5 - player.getX(), pos.getZ() + 0.5 - player.getZ());
            if (standsOn(player, pos) && d < bestDistance) {
                best = pos;
                bestDistance = d;
            }
        }
        return best;
    }

    private static void toStart(Run r, ServerPlayer player) {
        toStart(r.level, r.center, player);
    }

    static void toStart(ServerLevel level, BlockPos center, ServerPlayer player) {
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.teleportTo(level, center.getX() + 0.5, center.getY() + 1.0, center.getZ() + 0.5, Set.of(),
                player.getYRot(), player.getXRot(), true);
    }

    private static void clearWool(Run r) {
        for (BlockPos pos : r.wool.keySet()) {
            set(r.level, pos, Blocks.AIR);
        }
        r.wool.clear();
        r.target = null;
        r.standing = null;
    }

    public static void set(ServerLevel level, BlockPos pos, Block block) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
    }

    /** Game mode and place from before the test. */
    public static void putBack(ServerPlayer player, ServerLevel level, GameType mode, Vec3 pos, float yaw, float pitch) {
        player.setGameMode(mode);
        if (player.level() == level && player.isAlive()) {
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            player.teleportTo(level, pos.x, pos.y, pos.z, Set.of(), yaw, pitch, true);
        }
    }

    /** Server thread: removes the arena, puts the player back and prints the summary. */
    public static void end() {
        Run r = run;
        if (r == null) {
            return;
        }
        run = null;
        clearWool(r);
        for (BlockPos pos : r.platform) {
            set(r.level, pos, Blocks.AIR);
        }
        ServerPlayer player = r.level.getServer().getPlayerList().getPlayer(r.player);
        if (player != null) {
            putBack(player, r.level, r.oldMode, r.oldPos, r.oldYaw, r.oldPitch);
        }
        Minecraft.getInstance().execute(() -> {
            AutoDojo.stopSimulation();
            SwiftnessGhost.stop();
        });
        say("\u00a7aSwiftness test ended\u00a77: \u00a7f" + r.points + "\u00a77 blocks reached");
        for (int gap = 0; gap < r.stats.length; gap++) {
            Stats s = r.stats[gap];
            int total = s.reached + s.failed;
            if (total > 0) {
                String time = s.reached == 0 ? "-" : String.format(Locale.ROOT, "%.2fs", s.ticks / 20.0 / s.reached);
                say("\u00a77Gap \u00a7f" + gap + "\u00a77: \u00a7f" + s.reached + "/" + total + "\u00a77, average \u00a7f" + time);
            }
        }
    }
}
