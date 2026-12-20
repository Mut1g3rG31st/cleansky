package dev.cleansky.features.dungeons.puzzles;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Water Board Solver: shows which lever to flip when. Port of the reference mod's WaterBoardSolver
 * (+ Transform, Progress, Timing, TracerLogic): the board variant (terracotta / emerald / diamond /
 * quartz at the top) and the three present wool colours select a solution from the same
 * waterSolutions.json (normal or "Efficient Water Board Mode"). Timers count server ticks from ping
 * packets after the water lever was opened; each lever gets "x.xs" / "CLICK NOW." texts, the next one
 * is named on screen ("Next Water Lever: ...") and tracers lead to the next two levers (lime, cyan).
 *
 * <p>Simplification: lever clicks are counted via Fabric's UseBlockCallback (main hand); the original
 * also waits for the server to confirm the interaction.
 */
public final class WaterBoardSolver {
    enum Lever {
        COAL("coal_block", "Coal", 20, 61, 10), GOLD("gold_block", "Gold", 20, 61, 15),
        QUARTZ("quartz_block", "Quartz", 20, 61, 20), DIAMOND("diamond_block", "Diamond", 10, 61, 20),
        EMERALD("emerald_block", "Emerald", 10, 61, 15), CLAY("hardened_clay", "Clay", 10, 61, 10),
        WATER("water", "Water", 15, 60, 5);

        final String sourceName;
        final String displayName;
        final int x;
        final int y;
        final int z;

        Lever(String sourceName, String displayName, int x, int y, int z) {
            this.sourceName = sourceName;
            this.displayName = displayName;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        static Lever from(String name) {
            for (Lever l : values()) {
                if (l.sourceName.equals(name)) {
                    return l;
                }
            }
            return null;
        }
    }

    /** Wool slot positions, in the original's order PURPLE, ORANGE, BLUE, GREEN, RED. */
    private static final int[][] WOOL = {{15, 56, 19}, {15, 56, 18}, {15, 56, 17}, {15, 56, 16}, {15, 56, 15}};

    private record Transform(int cornerX, int cornerZ, int rotation) {
        BlockPos world(int x, int y, int z) {
            int inverse = Math.floorMod(360 - rotation, 360);
            int rx;
            int rz;
            switch (inverse) {
                case 90 -> { rx = z; rz = -x; }
                case 180 -> { rx = -x; rz = -z; }
                case 270 -> { rx = -z; rz = x; }
                default -> { rx = x; rz = z; }
            }
            return new BlockPos(cornerX + rx, y, cornerZ + rz);
        }
    }

    private record Pending(Lever lever, int time, int stackIndex) {}

    private static JsonObject solutionData;
    private static boolean inWaterBoard;
    private static int patternIdentifier = -1;
    private static int scanCounter;
    private static Map<Lever, List<Integer>> solutions = Map.of();
    private static Transform activeTransform;
    private static Transform inferredHint;
    // progress (the original's WaterBoardProgress)
    private static ClientLevel progressWorld;
    private static String progressRoom;
    private static int tickCounter;
    private static int openedWaterTick = -1;
    private static final Map<String, Integer> clicks = new HashMap<>();

    private WaterBoardSolver() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (progressWorld != mc.level) {
                resetProgress();
                progressWorld = mc.level;
                resetBoard();
            }
            if (Config.get().waterBoardSolver && ScoreboardUtil.inDungeon() && !DungeonState.inBoss() && mc.level != null) {
                tick();
            } else {
                resetProgress();
                progressWorld = mc.level;
                resetBoard();
            }
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClientSide() && hand == InteractionHand.MAIN_HAND && visible()) {
                for (Lever l : Lever.values()) {
                    if (hit.getBlockPos().equals(worldPosition(l))) {
                        interact(l.sourceName);
                        break;
                    }
                }
            }
            return InteractionResult.PASS;
        });
        WorldText.register(WaterBoardSolver::worldTexts);
        dev.cleansky.gui.MovableHud.register("water_board", "Water Board", (gw, gh) -> new int[] {gw / 2 - 80, gh / 2 + 40, 160, 10}, (ctx, delta) -> {
            if (!visible()) {
                return;
            }
            List<Pending> pending = pendingSolutions();
            if (pending.isEmpty()) {
                return;
            }
            Pending next = pending.get(0);
            Minecraft mc = Minecraft.getInstance();
            String text = "§bNext Water Lever: §f" + next.lever().displayName + " §7- " + timerText(next.time());
            ctx.text(mc.font, text, ctx.guiWidth() / 2 - mc.font.width(text) / 2, ctx.guiHeight() / 2 + 40, 0xFFFFFFFF);
        });
        WorldRender.register(WaterBoardSolver::renderTracers);
    }

    /** From WaterBoardClockMixin: one server tick passed (Hypixel pings every tick). */
    public static void onServerPing(int id) {
        dev.cleansky.util.ServerTicks.onPing(id);
        Minecraft mc = Minecraft.getInstance();
        if (mc.isSameThread() && id != 0 && progressWorld != null && progressWorld == mc.level
                && Config.get().waterBoardSolver && ScoreboardUtil.inDungeon() && !DungeonState.inBoss()) {
            tickCounter++;
        }
    }

    private static void resetProgress() {
        progressWorld = null;
        progressRoom = null;
        clearProgress();
    }

    private static void clearProgress() {
        tickCounter = 0;
        openedWaterTick = -1;
        clicks.clear();
    }

    private static void interact(String lever) {
        if (progressWorld == null || progressRoom == null) {
            return;
        }
        if (lever.equals("water") && openedWaterTick < 0) {
            openedWaterTick = tickCounter;
        }
        clicks.merge(lever, 1, Integer::sum);
    }

    private static void resetBoard() {
        inWaterBoard = false;
        patternIdentifier = -1;
        scanCounter = 0;
        solutions = Map.of();
        activeTransform = null;
        inferredHint = null;
    }

    private static boolean isWaterRoom(DungeonRooms.Room room) {
        return room != null && "puzzle".equals(room.type()) && "Water Board".equals(room.name());
    }

    private static boolean visible() {
        Minecraft mc = Minecraft.getInstance();
        return Config.get().waterBoardSolver && ScoreboardUtil.inDungeon() && !DungeonState.inBoss() && inWaterBoard
                && progressWorld != null && progressWorld == mc.level && isWaterRoom(DungeonRooms.current());
    }

    private static void tick() {
        DungeonRooms.Room room = DungeonRooms.current();
        if (!isWaterRoom(room)) {
            inWaterBoard = false;
            return;
        }
        String key = room.centerX() + "," + room.centerZ();
        if (!key.equals(progressRoom)) {
            clearProgress();
            progressRoom = key;
            resetBoard();
        }
        inWaterBoard = true;
        if (patternIdentifier == -1 && scanCounter++ % 5 == 0) {
            scan(room);
        }
    }

    private static Block blockAt(Transform t, int x, int y, int z) {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? null : level.getBlockState(t.world(x, y, z)).getBlock();
    }

    private static String pathAt(Transform t, int x, int y, int z) {
        Block b = blockAt(t, x, y, z);
        return b == null ? null : BuiltInRegistries.BLOCK.getKey(b).getPath();
    }

    private static JsonObject data() {
        if (solutionData == null) {
            solutionData = PuzzleData.load("waterSolutions.json").getAsJsonObject();
        }
        return solutionData;
    }

    private static void scan(DungeonRooms.Room room) {
        for (Transform t : candidateTransforms(room)) {
            StringBuilder slots = new StringBuilder();
            for (int i = 0; i < WOOL.length; i++) {
                Block b = blockAt(t, WOOL[i][0], WOOL[i][1], WOOL[i][2]);
                if (b != null && b != Blocks.AIR) {
                    slots.append(i);
                }
            }
            if (slots.length() != 3) {
                continue;
            }
            int pattern;
            String top = pathAt(t, 14, 77, 27);
            if (top != null && top.endsWith("terracotta")) {
                pattern = 0;
            } else if ("emerald_block".equals(pathAt(t, 16, 78, 27))) {
                pattern = 1;
            } else if ("diamond_block".equals(pathAt(t, 14, 78, 27))) {
                pattern = 2;
            } else if ("quartz_block".equals(pathAt(t, 14, 78, 27))) {
                pattern = 3;
            } else {
                continue;
            }
            JsonObject mode = data().getAsJsonObject(String.valueOf(Config.get().waterBoardEfficient));
            JsonObject byPattern = mode != null ? mode.getAsJsonObject(String.valueOf(pattern)) : null;
            JsonObject bySlots = byPattern != null ? byPattern.getAsJsonObject(slots.toString()) : null;
            if (bySlots == null) {
                continue;
            }
            Map<Lever, List<Integer>> parsed = new EnumMap<>(Lever.class);
            for (var e : bySlots.entrySet()) {
                Lever lever = Lever.from(e.getKey());
                if (lever == null) {
                    continue;
                }
                List<Integer> times = new ArrayList<>();
                for (JsonElement el : e.getValue().getAsJsonArray()) {
                    times.add((int) (el.getAsDouble() * 20.0));
                }
                parsed.put(lever, times);
            }
            if (!parsed.isEmpty()) {
                activeTransform = t;
                patternIdentifier = pattern;
                solutions = parsed;
                return;
            }
        }
    }

    private static List<Transform> candidateTransforms(DungeonRooms.Room room) {
        Set<Transform> out = new LinkedHashSet<>();
        if (inferredHint == null) {
            inferredHint = inferFromLevers();
        }
        if (inferredHint != null) {
            out.add(inferredHint);
        }
        if (room.hasRotation()) {
            out.add(new Transform(room.cornerX(), room.cornerZ(), room.rotation()));
        }
        int x = room.centerX();
        int z = room.centerZ();
        out.add(new Transform(x - 15, z - 15, 0));
        out.add(new Transform(x + 15, z - 15, 90));
        out.add(new Transform(x + 15, z + 15, 180));
        out.add(new Transform(x - 15, z + 15, 270));
        return new ArrayList<>(out);
    }

    /** Finds the board's orientation from the levers around the player (at least 5 must match). */
    private static Transform inferFromLevers() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return null;
        }
        BlockPos center = mc.player.blockPosition();
        List<BlockPos> observed = new ArrayList<>();
        for (int y = 60; y < 62; y++) {
            for (int x = center.getX() - 32; x <= center.getX() + 32; x++) {
                for (int z = center.getZ() - 32; z <= center.getZ() + 32; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (mc.level.getBlockState(p).getBlock() == Blocks.LEVER) {
                        observed.add(p);
                    }
                }
            }
        }
        if (observed.size() < 5) {
            return null;
        }
        Transform best = null;
        int bestScore = 0;
        for (BlockPos o : observed) {
            for (Lever ref : Lever.values()) {
                if (o.getY() != ref.y) {
                    continue;
                }
                for (int rotation : new int[] {0, 90, 180, 270}) {
                    BlockPos offset = new Transform(0, 0, rotation).world(ref.x, ref.y, ref.z);
                    Transform t = new Transform(o.getX() - offset.getX(), o.getZ() - offset.getZ(), rotation);
                    int score = 0;
                    for (Lever l : Lever.values()) {
                        if (mc.level.getBlockState(t.world(l.x, l.y, l.z)).getBlock() == Blocks.LEVER) {
                            score++;
                        }
                    }
                    if (score > bestScore) {
                        best = t;
                        bestScore = score;
                    }
                }
            }
        }
        return bestScore >= 5 ? best : null;
    }

    private static BlockPos worldPosition(Lever lever) {
        return activeTransform == null ? null : activeTransform.world(lever.x, lever.y, lever.z);
    }

    private static List<Pending> pendingSolutions() {
        List<Pending> out = new ArrayList<>();
        for (var e : solutions.entrySet()) {
            int done = clicks.getOrDefault(e.getKey().sourceName, 0);
            List<Integer> times = e.getValue();
            for (int i = done; i < times.size(); i++) {
                out.add(new Pending(e.getKey(), times.get(i), i));
            }
        }
        out.sort(Comparator.<Pending, Boolean>comparing(p -> p.time() != 0)
                .thenComparingInt(p -> p.time() == 0 ? p.lever().ordinal() : Integer.MAX_VALUE)
                .thenComparingInt(Pending::time));
        return out;
    }

    private static String timerText(int scheduledTick) {
        int remaining = openedWaterTick < 0 ? scheduledTick : openedWaterTick + scheduledTick - tickCounter;
        if (remaining <= 0) {
            return "§a§lCLICK NOW.";
        }
        return "§b" + String.format(Locale.ROOT, "%.1f", (remaining / 2) / 10.0) + "s";
    }

    private static List<WorldText.Text> worldTexts() {
        if (!visible()) {
            return List.of();
        }
        List<WorldText.Text> out = new ArrayList<>();
        for (Pending p : pendingSolutions()) {
            BlockPos pos = worldPosition(p.lever());
            if (pos != null) {
                out.add(WorldText.timer(timerText(p.time()), pos.getX() + 0.5, pos.getY() + 1.5 + p.stackIndex() * 0.5,
                        pos.getZ() + 0.5, 1.0F, -1));
            }
        }
        return out;
    }

    private static void renderTracers(WorldRender.Frame frame) {
        if (!visible()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        List<Vec3> centers = new ArrayList<>();
        for (Pending p : pendingSolutions().stream().limit(2).toList()) {
            BlockPos pos = worldPosition(p.lever());
            if (pos == null) {
                return;
            }
            centers.add(Vec3.atCenterOf(pos));
        }
        if (centers.isEmpty()) {
            return;
        }
        Camera camera = frame.camera();
        Vec3 origin = frame.cameraPos().add(camera.getNearPlane(1.0F).getPointOnPlane(0.0F, 0.0F).normalize().scale(0.25));
        int h = mc.getWindow().getHeight();
        Esp.tracer(frame, origin, centers.get(0), camera.getFov(), h, 0.33333334F, 1.0F, 0.33333334F);
        if (centers.size() > 1 && !centers.get(1).equals(centers.get(0))) {
            Esp.tracer(frame, centers.get(0), centers.get(1), camera.getFov(), h, 0.35F, 1.0F, 1.0F);
        }
    }
}
