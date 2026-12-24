package dev.cleansky.features.dungeons;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.dojo.DojoTestArena;
import dev.cleansky.features.dojo.SwiftnessTestArena;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * More to practise in singleplayer (user request, not in the original): {@code /cs practice lights|arrows|blaze}. You play, the solvers
 * help. Same rules as {@link PracticeArena}: own integrated server only, only air is replaced, everything goes away at the end.
 *
 * <p>Simplified: Lights and Arrow Align stand where Hypixel's stand, because the solvers know no other place. The lights are done when all
 * six levers are on, with one lamp behind each. Blaze is the "Higher Blaze" room without walls, lowest health first; one arrow
 * kills, and the blazes don't move.
 */
public final class PracticeDevices {
    public enum Kind {
        LIGHTS("Lights", new BlockPos(55, 132, 137), new BlockPos(65, 137, 143), new Vec3(60.5, 133, 140.5), 0),
        ARROWS("Arrow Align", new BlockPos(-3, 119, 73), new BlockPos(3, 125, 81), new Vec3(1.2, 120, 77.5), 90),
        BLAZE("Blaze", null, null, null, 0);

        final String title;
        final BlockPos from;
        final BlockPos to;
        final Vec3 home;
        final float yaw;

        Kind(String title, BlockPos from, BlockPos to, Vec3 home, float yaw) {
            this.title = title;
            this.from = from;
            this.to = to;
            this.home = home;
            this.yaw = yaw;
        }
    }

    private static final int BLAZES = 10;
    private static final int BLAZE_Y = 103;

    private static final class Run {
        Kind kind;
        ServerLevel world;
        UUID player;
        Vec3 home;
        Vec3 oldPos;
        float oldYaw;
        float oldPitch;
        GameType oldMode;
        final Random random = new Random();
        final Set<BlockPos> blocks = new HashSet<>();
        /** Frames, or the blazes in the order to shoot. */
        final List<Entity> entities = new ArrayList<>();
        final List<Entity> tags = new ArrayList<>();
        int[] solution;
        int age;
        int startedAt;
        int next = 20;
        int solved;
        int mistakes;
        int best = Integer.MAX_VALUE;
        BlockPos center;
    }

    private static Run run;

    private PracticeDevices() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(PracticeDevices::tick);
        ServerPlayerEvents.LEAVE.register(player -> {
            if (run != null && run.player.equals(player.getUUID())) {
                end();
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> end());
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            Run r = run;
            if (r == null || r.kind != Kind.BLAZE || !r.entities.contains(entity)) {
                return true;
            }
            if (source.getEntity() instanceof ServerPlayer p && p.getUUID().equals(r.player)) {
                shot(r, entity);
            }
            return false;
        });
    }

    /** Client thread. */
    public static void start(Kind kind) {
        Config c = Config.get();
        if (!(kind == Kind.LIGHTS ? c.lightsDeviceSolver : kind == Kind.ARROWS ? c.arrowAlignSolver : c.blazeSolver)) {
            Chat.warn("\u00a77The " + kind.title + " solver is off, so nothing is shown.");
        }
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            Chat.warn("\u00a77The practice arenas only work in your own singleplayer world.");
            return;
        }
        UUID id = mc.player.getUUID();
        server.execute(() -> begin(server, id, kind));
    }

    public static boolean isRunning() {
        return run != null;
    }

    private static boolean free(ServerLevel world, BlockPos from, BlockPos to) {
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            if (!world.getBlockState(pos).isAir()) {
                return false;
            }
        }
        return true;
    }

    /** The heights are given by the solver, so only look sideways: the nearest free 31x31 spot. */
    private static BlockPos blazeCenter(ServerLevel world, BlockPos from) {
        for (int ring = 0; ring <= 4; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    BlockPos c = new BlockPos(from.getX() + dx * 16, 0, from.getZ() + dz * 16);
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == ring && free(world, c.offset(-15, 84, -15), c.offset(15, 108, 15))) {
                        return c;
                    }
                }
            }
        }
        return null;
    }

    private static void begin(MinecraftServer server, UUID id, Kind kind) {
        SwiftnessTestArena.endAll();
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player == null) {
            return;
        }
        Run r = new Run();
        r.kind = kind;
        r.world = player.level();
        r.player = id;
        r.oldPos = player.position();
        r.oldYaw = player.getYRot();
        r.oldPitch = player.getXRot();
        r.oldMode = player.gameMode();
        r.home = kind.home;
        r.center = kind == Kind.BLAZE ? blazeCenter(r.world, player.blockPosition()) : player.blockPosition();
        if (r.center == null) {
            SwiftnessTestArena.say("\u00a7cBlaze needs free air from height 84 to 108, there is none within 64 blocks. Go somewhere lower.");
            return;
        }
        if (kind != Kind.BLAZE && !free(r.world, kind.from, kind.to)) {
            SwiftnessTestArena.say("\u00a7c" + kind.title + " has to stand at " + kind.from.toShortString()
                    + " like in the dungeon, but there are blocks in the way in this world.");
            return;
        }
        if (kind == Kind.BLAZE) {
            if (r.world.getDifficulty() == Difficulty.PEACEFUL) {
                SwiftnessTestArena.say("\u00a7cNo blazes on peaceful difficulty.");
                return;
            }
            String problem = DojoTestArena.giveBow(player);
            if (problem != null) {
                SwiftnessTestArena.say("\u00a7c" + problem);
                return;
            }
        }
        run = r;
        player.setGameMode(GameType.ADVENTURE);
        build(r);
        home(r, player);
        SwiftnessTestArena.say("\u00a7a" + kind.title + " practice started\u00a77. End it with \u00a7a/cs practice stop\u00a77.");
        int x = r.center.getX();
        int z = r.center.getZ();
        Minecraft.getInstance().execute(() -> {
            ScoreboardUtil.simulateDungeon(7);
            if (kind == Kind.BLAZE) {
                DungeonRooms.simulate(new DungeonRooms.Room("Higher Blaze", "puzzle", x - 15, z - 15, 0, x, z), 0);
            }
        });
    }

    private static void home(Run r, ServerPlayer player) {
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.teleportTo(r.world, r.home.x, r.home.y, r.home.z, Set.of(), r.kind.yaw, r.kind == Kind.BLAZE ? 20 : 0, true);
    }

    private static void place(Run r, BlockPos pos, BlockState state) {
        r.blocks.add(pos.immutable());
        r.world.setBlockAndUpdate(pos, state);
    }

    private static void place(Run r, BlockPos pos, Block block) {
        place(r, pos, block.defaultBlockState());
    }

    private static void build(Run r) {
        switch (r.kind) {
            case LIGHTS -> {
                for (int x = 55; x <= 65; x++) {
                    for (int z = 137; z <= 143; z++) {
                        place(r, new BlockPos(x, 132, z), Blocks.STONE_BRICKS);
                        if (x == 55 || x == 65 || z == 137) {
                            place(r, new BlockPos(x, 133, z), Blocks.BARRIER);
                            place(r, new BlockPos(x, 134, z), Blocks.BARRIER);
                        }
                    }
                }
                for (int x = 56; x <= 64; x++) {
                    for (int y = 133; y <= 137; y++) {
                        place(r, new BlockPos(x, y, 143), Blocks.STONE_BRICKS);
                    }
                }
                for (BlockPos p : F7Devices.LIGHTS_LEVERS) {
                    place(r, p.south(), Blocks.REDSTONE_LAMP);
                }
            }
            case ARROWS -> {
                for (int z = 73; z <= 81; z++) {
                    for (int x = -3; x <= 3; x++) {
                        place(r, new BlockPos(x, 119, z), Blocks.STONE_BRICKS);
                        if (x == 3 || z == 73 || z == 81) {
                            place(r, new BlockPos(x, 120, z), Blocks.BARRIER);
                            place(r, new BlockPos(x, 121, z), Blocks.BARRIER);
                        }
                    }
                    for (int y = 120; y <= 125; y++) {
                        place(r, new BlockPos(-3, y, z), Blocks.STONE_BRICKS);
                    }
                }
            }
            case BLAZE -> {
                // the solver's spot: room 20/11
                BlockPos spot = new BlockPos(r.center.getX() + 5, BLAZE_Y, r.center.getZ() - 4);
                for (BlockPos p : BlockPos.betweenClosed(spot.offset(-1, 0, -1), spot.offset(1, 0, 1))) {
                    place(r, p, Blocks.COBBLESTONE);
                    place(r, p.above(4), Blocks.LIGHT);
                }
                r.home = Vec3.atBottomCenterOf(spot.above());
            }
        }
    }

    private static void clearEntities(Run r) {
        r.entities.forEach(Entity::discard);
        r.tags.forEach(Entity::discard);
        r.entities.clear();
        r.tags.clear();
    }

    private static void newPuzzle(Run r) {
        clearEntities(r);
        switch (r.kind) {
            case LIGHTS -> {
                int off = r.random.nextInt(1, 64);
                for (int i = 0; i < 6; i++) {
                    place(r, F7Devices.LIGHTS_LEVERS[i], Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
                            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH).setValue(BlockStateProperties.POWERED, (off >> i & 1) == 0));
                    r.world.updateNeighborsAt(F7Devices.LIGHTS_LEVERS[i].south(), Blocks.LEVER);
                }
            }
            case ARROWS -> {
                r.solution = F7Devices.SOLUTIONS[r.random.nextInt(F7Devices.SOLUTIONS.length)];
                boolean wrong = false;
                for (int i = 0; i < 25; i++) {
                    ItemFrame f = new ItemFrame(r.world, new BlockPos(-2, 120 + i % 5, 75 + i / 5), Direction.EAST);
                    f.setInvulnerable(true);
                    DojoTestArena.mark(f);
                    if (r.solution[i] >= 0) {
                        f.setItem(new ItemStack(Items.ARROW), false);
                        int rotation = r.random.nextInt(8);
                        if (!wrong && rotation == r.solution[i]) {
                            rotation = (rotation + 1) % 8; // at least one to do
                        }
                        wrong = true;
                        f.setRotation(rotation);
                    }
                    r.world.addFreshEntity(f);
                    r.entities.add(f);
                }
            }
            case BLAZE -> {
                List<Integer> health = new ArrayList<>();
                for (int i = 0; i < 30; i++) {
                    health.add(1000 + i * 350);
                }
                Collections.shuffle(health, r.random);
                List<Integer> used = new ArrayList<>(health.subList(0, BLAZES));
                Collections.sort(used);
                List<Vec3> spots = new ArrayList<>();
                while (spots.size() < BLAZES) {
                    Vec3 at = new Vec3(r.center.getX() + r.random.nextInt(-9, 10) + 0.5, r.random.nextInt(88, 104), r.center.getZ() + r.random.nextInt(3, 13) + 0.5);
                    if (spots.stream().allMatch(s -> s.distanceTo(at) > 3.5)) {
                        spots.add(at);
                    }
                }
                for (int i = 0; i < BLAZES; i++) {
                    blaze(r, spots.get(i), used.get(i));
                }
            }
        }
        r.startedAt = r.age;
    }

    /** The name tag comes right after the blaze, so its ID is one higher, as on Hypixel. */
    private static void blaze(Run r, Vec3 at, int health) {
        var blaze = EntityTypes.BLAZE.create(r.world, EntitySpawnReason.COMMAND);
        var tag = EntityTypes.ARMOR_STAND.create(r.world, EntitySpawnReason.COMMAND);
        if (blaze == null || tag == null) {
            return;
        }
        blaze.snapTo(at.x, at.y, at.z, 180, 0);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        blaze.setSilent(true);
        blaze.setPersistenceRequired();
        tag.snapTo(at.x, at.y + 1.85, at.z, 0, 0);
        tag.setNoGravity(true);
        tag.setInvisible(true);
        tag.setInvulnerable(true);
        tag.setCustomNameVisible(true);
        String hp = String.format(Locale.ROOT, "%,d", health);
        tag.setCustomName(Component.literal("\u00a78[\u00a77Lv15\u00a78] \u00a7cBlaze \u00a7a" + hp + "\u00a7f/\u00a7a" + hp + "\u00a7c\u2764"));
        DojoTestArena.mark(blaze);
        DojoTestArena.mark(tag);
        r.world.addFreshEntity(blaze);
        r.world.addFreshEntity(tag);
        r.entities.add(blaze);
        r.tags.add(tag);
    }

    private static void shot(Run r, Entity blaze) {
        int i = r.entities.indexOf(blaze);
        if (i != 0) {
            r.mistakes++;
            r.next = 30;
            clearEntities(r);
            SwiftnessTestArena.say("\u00a7cWrong blaze! \u00a77It was number " + (i + 1) + " in line. New round.");
            return;
        }
        r.entities.remove(0).discard();
        r.tags.remove(0).discard();
        if (r.entities.isEmpty()) {
            solved(r);
        }
    }

    private static boolean done(Run r) {
        return switch (r.kind) {
            case LIGHTS -> {
                for (BlockPos p : F7Devices.LIGHTS_LEVERS) {
                    BlockState s = r.world.getBlockState(p);
                    if (!s.is(Blocks.LEVER) || !s.getValue(BlockStateProperties.POWERED)) {
                        yield false;
                    }
                }
                yield true;
            }
            case ARROWS -> {
                for (int i = 0; i < 25; i++) {
                    if (r.solution[i] >= 0 && ((ItemFrame) r.entities.get(i)).getRotation() != r.solution[i]) {
                        yield false;
                    }
                }
                yield true;
            }
            case BLAZE -> false; // see shot
        };
    }

    private static void solved(Run r) {
        int time = r.age - r.startedAt;
        r.solved++;
        r.best = Math.min(r.best, time);
        r.next = 40;
        SwiftnessTestArena.say("\u00a7aSolved in \u00a7f" + seconds(time) + "\u00a77 (best \u00a7f" + seconds(r.best) + "\u00a77)");
    }

    private static String seconds(int ticks) {
        return String.format(Locale.ROOT, "%.2fs", ticks / 20.0);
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
        if (player.getY() < r.home.y - 4) {
            home(r, player);
        }
        if (r.next > 0) {
            if (--r.next == 0) {
                newPuzzle(r);
            }
        } else if (done(r)) {
            solved(r);
        }
    }

    /** Server thread. */
    public static void end() {
        Run r = run;
        if (r == null) {
            return;
        }
        run = null;
        clearEntities(r);
        if (r.kind == Kind.LIGHTS) {
            for (BlockPos p : F7Devices.LIGHTS_LEVERS) { // before their wall, otherwise they drop
                r.world.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            }
        }
        r.blocks.forEach(pos -> r.world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
        ServerPlayer player = r.world.getServer().getPlayerList().getPlayer(r.player);
        if (player != null) {
            if (r.kind == Kind.BLAZE) {
                DojoTestArena.takeBow(player, r.world);
            }
            SwiftnessTestArena.putBack(player, r.world, r.oldMode, r.oldPos, r.oldYaw, r.oldPitch);
        }
        Minecraft.getInstance().execute(() -> {
            ScoreboardUtil.simulateDungeon(-1);
            DungeonRooms.simulate(null, 0);
        });
        SwiftnessTestArena.say("\u00a7aPractice ended\u00a77: solved \u00a7f" + r.solved + "\u00a77, mistakes \u00a7f" + r.mistakes
                + (r.solved == 0 ? "" : "\u00a77, best time \u00a7f" + seconds(r.best)));
    }
}
