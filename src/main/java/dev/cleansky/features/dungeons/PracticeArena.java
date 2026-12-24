package dev.cleansky.features.dungeons;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.dojo.DojoTestArena;
import dev.cleansky.features.dojo.SwiftnessTestArena;
import dev.cleansky.features.dungeons.puzzles.IceFillSolver;
import dev.cleansky.features.dungeons.simonsays.SimonSaysHelper;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Dungeon devices to practise in singleplayer (user request, not in the original): {@code /cs practice simonsays|icefill}.
 * For playing yourself, with the solvers, or for watching the automatics. Same limits as the Dojo test arenas: only the
 * player's own integrated server, only air is replaced, everything is removed at the end. While it runs, the mod treats this
 * world as a dungeon on floor 7.
 *
 * <p>Simplified (honestly): Simon Says stands where Hypixel's stands (the solver knows no other place), five rounds with one
 * more button each; the lamp times are guessed. The skip is modelled on what the original and Odin expect to see, not on
 * Hypixel's code: three start clicks before the first buttons appear show one leftover lamp and then go straight to round
 * two. Unlike on Hypixel it may work on every attempt. Ice Fill uses the layouts of the bundled solver data, always the same way round.
 */
public final class PracticeArena {
    private static final int ROUNDS = 5;
    private static final int LAMP_TICKS = 10;
    private static final BlockPos START_BUTTON = new BlockPos(110, 121, 91);
    private static final int ICE_BASE = 70;

    private static Run run;

    private PracticeArena() {}

    private static final class Run {
        boolean simonSays;
        boolean optimized;
        ServerLevel world;
        UUID player;
        Vec3 oldPos;
        float oldYaw;
        float oldPitch;
        GameType oldMode;
        final Random random = new Random();
        final Set<BlockPos> blocks = new HashSet<>();
        int age;
        int wait = -1;
        int startedAt = -1;
        int solved;
        int mistakes;
        int best = Integer.MAX_VALUE;
        // Simon Says
        ArmorStand stand;
        final List<BlockPos> order = new ArrayList<>();
        /** Lamps of the current round, with the leftover one in front after a skip. */
        final List<BlockPos> lamps = new ArrayList<>();
        int startClicks;
        int round;
        int shown = -1;
        int pressed = -1;
        // Ice Fill
        BlockPos corner;
        int height;
        final List<List<BlockPos>> routes = new ArrayList<>();
        final Set<BlockPos> filled = new HashSet<>();
        int floor;
        BlockPos last;
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(PracticeArena::tick);
        ServerPlayerEvents.LEAVE.register(player -> {
            if (run != null && run.player.equals(player.getUUID())) {
                end();
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> end());
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player instanceof ServerPlayer p && hand == InteractionHand.MAIN_HAND && run != null && run.simonSays
                    && p.getUUID().equals(run.player)) {
                if (hit.getBlockPos().equals(START_BUTTON)) {
                    startPressed(run);
                    return InteractionResult.SUCCESS; // the arena moves this button itself, see startPressed
                }
                pressed(run, hit.getBlockPos());
            }
            return InteractionResult.PASS;
        });
    }

    /** Client thread. */
    public static void startSimonSays() {
        Config c = Config.get();
        if (!c.simonSaysHelperEnabled && !c.automaticSimonSays) {
            Chat.warn("\u00a77The Simon Says helper is off, so nothing is highlighted.");
        }
        start(true);
    }

    /** Client thread. */
    public static void startIceFill() {
        Config c = Config.get();
        if (!c.iceFillSolver && !c.automaticIceFill) {
            Chat.warn("\u00a77The Ice Fill solver is off, so no route is shown.");
        }
        start(false);
    }

    private static void start(boolean simonSays) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            Chat.warn("\u00a77The practice arenas only work in your own singleplayer world.");
            return;
        }
        UUID id = mc.player.getUUID();
        boolean optimized = Config.get().iceFillOptimizedPatterns;
        server.execute(() -> begin(server, id, simonSays, optimized));
    }

    public static boolean isRunning() {
        return run != null;
    }

    private static void say(String message) {
        SwiftnessTestArena.say(message);
    }

    private static void begin(MinecraftServer server, UUID id, boolean simonSays, boolean optimized) {
        SwiftnessTestArena.endAll();
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player == null) {
            return;
        }
        Run r = new Run();
        r.simonSays = simonSays;
        r.optimized = optimized;
        r.world = player.level();
        r.player = id;
        r.oldPos = player.position();
        r.oldYaw = player.getYRot();
        r.oldPitch = player.getXRot();
        r.oldMode = player.gameMode();
        if (simonSays) {
            if (!simonSpaceFree(r.world)) {
                say("\u00a7cSimon Says has to stand at 110 121 91 like in the dungeon, but there are blocks in the way in this world.");
                return;
            }
        } else {
            BlockPos center = SwiftnessTestArena.findSpace(r.world, player.blockPosition(), 14);
            if (center == null) {
                say("\u00a7cNo free air above you for the arena. Try somewhere more open or lower.");
                return;
            }
            r.corner = new BlockPos(center.getX() - 15, 0, center.getZ() - 16);
            r.height = center.getY() - ICE_BASE;
        }
        run = r;
        player.setGameMode(GameType.ADVENTURE);
        if (simonSays) {
            buildSimonSays(r);
            say("\u00a7aSimon Says practice started\u00a77. Press the button on the left to begin, end it with \u00a7a/cs practice stop\u00a77.");
        } else {
            newIce(r);
            say("\u00a7aIce Fill practice started\u00a77: step on every ice block once. End it with \u00a7a/cs practice stop\u00a77.");
        }
        home(r, player);
        Minecraft.getInstance().execute(() -> {
            ScoreboardUtil.simulateDungeon(7);
            SimonSaysHelper.allowSkipAgain();
        });
    }

    private static void home(Run r, ServerPlayer player) {
        Vec3 at = r.simonSays ? new Vec3(108.2, 120, 93.5) : Vec3.atBottomCenterOf(world(r, r.routes.get(Math.min(r.floor, 2)).get(0)));
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.teleportTo(r.world, at.x, at.y, at.z, Set.of(), r.simonSays ? -90 : 0, r.simonSays ? 0 : 40, true);
        r.last = null;
    }

    private static void place(Run r, BlockPos pos, BlockState state) {
        r.blocks.add(pos);
        r.world.setBlockAndUpdate(pos, state);
    }

    private static void place(Run r, BlockPos pos, Block block) {
        place(r, pos, block.defaultBlockState());
    }

    /** Server thread. */
    public static void end() {
        Run r = run;
        if (r == null) {
            return;
        }
        run = null;
        if (r.stand != null) {
            r.stand.discard();
        }
        // buttons first, otherwise they drop when their wall goes
        r.blocks.stream().sorted((a, b) -> Integer.compare(a.getX(), b.getX()))
                .forEach(pos -> r.world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
        ServerPlayer player = r.world.getServer().getPlayerList().getPlayer(r.player);
        if (player != null) {
            SwiftnessTestArena.putBack(player, r.world, r.oldMode, r.oldPos, r.oldYaw, r.oldPitch);
        }
        Minecraft.getInstance().execute(() -> {
            ScoreboardUtil.simulateDungeon(-1);
            DungeonRooms.simulate(null, 0);
        });
        say("\u00a7aPractice ended\u00a77: solved \u00a7f" + r.solved + "\u00a77, mistakes \u00a7f" + r.mistakes
                + (r.solved == 0 ? "" : "\u00a77, best time \u00a7f" + seconds(r.best)));
    }

    private static String seconds(int ticks) {
        return String.format(Locale.ROOT, "%.2fs", ticks / 20.0);
    }

    private static void solved(Run r) {
        int time = r.age - r.startedAt;
        r.solved++;
        r.best = Math.min(r.best, time);
        r.startedAt = -1;
        say("\u00a7aSolved in \u00a7f" + seconds(time) + "\u00a77 (best \u00a7f" + seconds(r.best) + "\u00a77)");
    }

    private static void tick(MinecraftServer server) {
        Run r = run;
        if (r == null) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(r.player);
        if (player == null || player.level() != r.world || !player.isAlive()) {
            end();
            return;
        }
        r.age++;
        if (player.getY() < (r.simonSays ? 119 : ICE_BASE + r.height) - 3) {
            home(r, player);
        }
        if (r.simonSays) {
            simonSays(r);
        } else {
            iceFill(r, player);
        }
    }

    // ---------------------------------------------------------------- Simon Says

    private static boolean simonSpaceFree(ServerLevel world) {
        for (BlockPos pos : BlockPos.betweenClosed(104, 119, 89, 112, 125, 98)) {
            if (!world.getBlockState(pos).isAir()) {
                return false;
            }
        }
        return true;
    }

    private static BlockState button() {
        return Blocks.STONE_BUTTON.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);
    }

    private static List<BlockPos> panel(int x) {
        List<BlockPos> out = new ArrayList<>();
        for (int y = 120; y < 124; y++) {
            for (int z = 92; z < 96; z++) {
                out.add(new BlockPos(x, y, z));
            }
        }
        return out;
    }

    private static void buildSimonSays(Run r) {
        for (int x = 104; x <= 111; x++) {
            for (int z = 89; z <= 98; z++) {
                place(r, new BlockPos(x, 119, z), Blocks.STONE_BRICKS);
                if (x == 104 || z == 89 || z == 98) {
                    place(r, new BlockPos(x, 120, z), Blocks.BARRIER);
                    place(r, new BlockPos(x, 121, z), Blocks.BARRIER);
                }
            }
        }
        for (int z = 90; z <= 97; z++) {
            for (int y = 120; y < 124; y++) {
                place(r, new BlockPos(111, y, z), z >= 92 && z < 96 ? Blocks.OBSIDIAN : Blocks.STONE_BRICKS);
            }
        }
        place(r, START_BUTTON, button());
        stand(r, "\u00a7cInactive Device");
    }

    /** A new stand each time: a changed name alone didn't always reach the client. */
    private static void stand(Run r, String name) {
        if (r.stand != null) {
            r.stand.discard();
        }
        r.stand = EntityTypes.ARMOR_STAND.create(r.world, EntitySpawnReason.COMMAND);
        if (r.stand != null) {
            r.stand.snapTo(111.5, 124, 93.5, 90, 0); // on top of the wall, out of the way of the crosshair
            r.stand.setNoGravity(true);
            r.stand.setInvisible(true);
            r.stand.setInvulnerable(true);
            r.stand.setCustomNameVisible(true);
            r.stand.setCustomName(Component.literal(name));
            DojoTestArena.mark(r.stand);
            r.world.addFreshEntity(r.stand);
        }
    }

    private static void buttons(Run r, boolean there) {
        for (BlockPos pos : panel(110)) {
            place(r, pos, there ? button() : Blocks.AIR.defaultBlockState());
        }
    }

    private static void failed(Run r, String why) {
        r.mistakes++;
        r.pressed = -1;
        r.startedAt = -1;
        r.wait = 10;
        say("\u00a7c" + why + "\u00a77 in round \u00a7f" + r.round + "\u00a77. Press start to try again.");
    }

    /**
     * The start button stays down until the first buttons appear (vanilla would release it after a second): the solver
     * takes every new press for a restart.
     */
    private static void startPressed(Run r) {
        if (r.startedAt < 0) {
            if (r.wait < 0) {
                begin(r);
            }
        } else if (r.pressed >= 0) { // waiting for the buttons: start over
            begin(r);
        } else if (r.startClicks > 0) {
            if (++r.startClicks == 3) {
                BlockPos leftover = r.lamps.get(0);
                do {
                    shuffle(r);
                } while (r.order.get(0).equals(leftover));
                r.round = 2;
                r.lamps.addAll(r.order.subList(0, 2));
                say("\u00a7aSkipped round 1");
            }
        } else if (r.shown >= 0) {
            failed(r, "Start pressed while the lamps were showing");
        }
    }

    private static void begin(Run r) {
        shuffle(r);
        r.lamps.clear();
        r.lamps.add(r.order.get(0));
        r.startedAt = r.age;
        r.startClicks = 1;
        r.round = 1;
        r.shown = 0;
        r.pressed = -1;
        r.wait = 20;
        place(r, START_BUTTON, button().setValue(BlockStateProperties.POWERED, true));
    }

    private static void shuffle(Run r) {
        List<BlockPos> all = panel(111);
        java.util.Collections.shuffle(all, r.random);
        r.order.clear();
        r.order.addAll(all.subList(0, ROUNDS));
    }

    private static void pressed(Run r, BlockPos pos) {
        BlockState state = r.world.getBlockState(pos);
        if (state.getBlock() != Blocks.STONE_BUTTON || state.getValue(BlockStateProperties.POWERED)) {
            return;
        }
        if (r.pressed >= 0 && pos.getX() == 110) {
            if (!pos.east().equals(r.order.get(r.pressed))) {
                failed(r, "Wrong button");
            } else if (++r.pressed == r.round) {
                r.pressed = -1;
                r.wait = 5; // time to see the last button go down
                if (r.round == ROUNDS) {
                    solved(r);
                    stand(r, "\u00a7aDevice Active");
                    r.wait = 60;
                } else {
                    r.round++;
                    r.shown = 0;
                    r.lamps.clear();
                    r.lamps.addAll(r.order.subList(0, r.round));
                }
            }
        }
    }

    private static void simonSays(Run r) {
        if (r.wait < 0 || r.wait-- > 0) {
            return;
        }
        if (r.startedAt < 0) { // solved or failed
            buttons(r, false);
            for (BlockPos pos : panel(111)) {
                place(r, pos, Blocks.OBSIDIAN);
            }
            stand(r, "\u00a7cInactive Device");
            Minecraft.getInstance().execute(SimonSaysHelper::allowSkipAgain);
            return;
        }
        if (r.shown == 0) {
            buttons(r, false);
        }
        if (r.shown > 0) {
            place(r, r.lamps.get(r.shown - 1), Blocks.OBSIDIAN);
        }
        if (r.shown < r.lamps.size()) {
            place(r, r.lamps.get(r.shown++), Blocks.SEA_LANTERN);
            r.wait = LAMP_TICKS;
        } else {
            buttons(r, true);
            if (r.startClicks > 0) {
                r.startClicks = 0;
                place(r, START_BUTTON, button());
            }
            r.shown = -1;
            r.pressed = 0;
        }
    }

    // ---------------------------------------------------------------- Ice Fill

    private static BlockPos world(Run r, BlockPos room) {
        return room.offset(r.corner.getX(), r.height, r.corner.getZ());
    }

    private static void newIce(Run r) {
        for (BlockPos pos : r.blocks) {
            r.world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
        r.blocks.clear();
        r.routes.clear();
        r.filled.clear();
        r.floor = 0;
        for (int f = 0; f < 3; f++) {
            List<BlockPos> route = IceFillSolver.randomRoute(f, r.optimized, r.random);
            r.routes.add(route);
            int y = route.get(0).getY();
            int minX = 99;
            int maxX = 0;
            int minZ = 99;
            int maxZ = 0;
            for (BlockPos p : route) {
                minX = Math.min(minX, p.getX());
                maxX = Math.max(maxX, p.getX());
                minZ = Math.min(minZ, p.getZ());
                maxZ = Math.max(maxZ, p.getZ());
            }
            Set<BlockPos> walls = new HashSet<>(IceFillSolver.probes(f));
            for (int x = minX - 1; x <= maxX + 1; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    walls.add(new BlockPos(x, y, z));
                }
            }
            route.forEach(walls::remove);
            for (BlockPos p : walls) {
                place(r, world(r, p), Blocks.STAINED_GLASS.blue());
                place(r, world(r, p.below()), Blocks.STAINED_GLASS.blue());
            }
            route.forEach(p -> place(r, world(r, p.below()), Blocks.ICE));
        }
        // the step between two floors
        for (int f = 0; f < 2; f++) {
            BlockPos from = r.routes.get(f).get(r.routes.get(f).size() - 1);
            BlockPos to = r.routes.get(f + 1).get(0);
            for (int z = from.getZ() + 1; z < to.getZ(); z++) {
                place(r, world(r, new BlockPos(from.getX(), from.getY(), z)), Blocks.STONE_BRICKS);
            }
        }
        r.wait = 10; // the room is known only once all blocks have arrived
    }

    private static void iceFill(Run r, ServerPlayer player) {
        if (r.wait >= 0 && r.wait-- == 0) {
            if (r.floor > 2) {
                Minecraft.getInstance().execute(() -> DungeonRooms.simulate(null, 0));
                newIce(r);
                home(r, player);
            } else {
                var room = new DungeonRooms.Room("Ice Fill", "puzzle", r.corner.getX(), r.corner.getZ(), 0, r.corner.getX() + 15, r.corner.getZ() + 15);
                int height = r.height;
                Minecraft.getInstance().execute(() -> DungeonRooms.simulate(room, height));
            }
            return;
        }
        if (r.floor > 2) {
            return;
        }
        List<BlockPos> route = r.routes.get(r.floor);
        BlockPos at = player.blockPosition().offset(-r.corner.getX(), -r.height, -r.corner.getZ());
        if (!player.onGround() || at.equals(r.last) || !route.contains(at)) {
            return;
        }
        if (r.last == null && !at.equals(route.get(0))) {
            return;
        }
        String mistake = null;
        if (r.last != null && at.getX() != r.last.getX() && at.getZ() != r.last.getZ()) {
            mistake = "Don't move diagonally! Bad!";
        } else if (r.filled.contains(at)) {
            mistake = "Oops! You stepped on the wrong block!";
        }
        if (mistake != null) {
            r.mistakes++;
            player.sendSystemMessage(Component.literal("\u00a7c" + mistake)); // Hypixel's text, the automatic stops on it
            r.filled.clear();
            route.forEach(p -> SwiftnessTestArena.set(r.world, world(r, p.below()), Blocks.ICE));
            home(r, player);
            return;
        }
        if (r.startedAt < 0) {
            r.startedAt = r.age;
        }
        r.last = at;
        r.filled.add(at);
        SwiftnessTestArena.set(r.world, world(r, at.below()), Blocks.PACKED_ICE);
        if (r.filled.size() == route.size()) {
            r.filled.clear();
            r.last = null;
            if (++r.floor > 2) {
                solved(r);
                r.wait = 60;
            }
        }
    }
}
