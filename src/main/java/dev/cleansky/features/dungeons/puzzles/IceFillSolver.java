package dev.cleansky.features.dungeons.puzzles;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Ice Fill Solver: draws the route over the three ice floors (green lines, 0.09). Port of the reference
 * mod's IceFillSolver + IceFillWalkerLogic.expandPath: each floor's layout is identified by the same
 * probe pairs (first block air, second not) from iceFillFloors.json, then the easy or, with "Optimized
 * Ice Fill Paths", the hard route is expanded block by block.
 *
 * <p>Simplification: the original rescans on block updates; CleanSky rescans every 10 ticks until all
 * three floors are identified. Automatic Ice Fill (walking the route) is not part of this.
 */
public final class IceFillSolver {
    private static JsonObject data;
    private static boolean inIce;
    private static List<List<BlockPos>> floors = emptyFloors();
    private static List<List<Vec3>> patterns = List.of();
    private static boolean selectedOptimized;
    private static ClientLevel trackedWorld;
    private static String roomKey;
    private static int tick;

    private IceFillSolver() {}

    private static List<List<BlockPos>> emptyFloors() {
        List<List<BlockPos>> l = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            l.add(List.of());
        }
        return l;
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(IceFillSolver::onTick);
        WorldRender.register(frame -> {
            if (!Config.get().iceFillSolver || !inIce || patterns.isEmpty()) {
                return;
            }
            for (List<Vec3> path : patterns) {
                for (int i = 1; i < path.size(); i++) {
                    Esp.line(frame, path.get(i - 1), path.get(i), 0F, 1F, 0F, 1.0F, 0.09F, true);
                }
            }
        });
    }

    /** The resolved routes of the three floors, block by block (empty = not identified yet). */
    public static List<List<BlockPos>> automationPaths() {
        return floors;
    }

    private static void reset() {
        inIce = false;
        patterns = List.of();
        floors = emptyFloors();
        roomKey = null;
        trackedWorld = null;
    }

    private static void onTick(Minecraft mc) {
        if (!(Config.get().iceFillSolver || Config.get().automaticIceFill) || !ScoreboardUtil.inDungeon()) {
            if (inIce) {
                reset();
            }
            return;
        }
        DungeonRooms.Room room = DungeonRooms.current();
        if (room == null || !room.hasRotation() || !"puzzle".equals(room.type()) || !"Ice Fill".equals(room.name())) {
            if (inIce) {
                reset();
            }
            return;
        }
        inIce = true;
        int[] origin = room.fromComp(0, 0);
        String key = origin[0] + "," + origin[1] + "," + room.rotation();
        boolean optimized = Config.get().iceFillOptimizedPatterns;
        if (trackedWorld != mc.level || !key.equals(roomKey) || selectedOptimized != optimized) {
            patterns = List.of();
            floors = emptyFloors();
            trackedWorld = mc.level;
            roomKey = key;
            selectedOptimized = optimized;
            tick = 0;
        }
        boolean incomplete = floors.stream().anyMatch(List::isEmpty);
        if (incomplete && tick++ % 10 == 0) {
            scan(mc, room);
        }
    }

    private static synchronized JsonObject data() {
        if (data == null) {
            data = PuzzleData.load("iceFillFloors.json").getAsJsonObject();
        }
        return data;
    }

    private static BlockPos corner(JsonElement e) {
        JsonObject p = e.getAsJsonObject();
        return new BlockPos(p.get("x").getAsInt(), p.get("y").getAsInt(), p.get("z").getAsInt());
    }

    /** For the practice arena: a random layout of this floor (0-2) as its route, in room coordinates. */
    public static synchronized List<BlockPos> randomRoute(int floor, boolean optimized, java.util.Random random) {
        JsonArray all = data().getAsJsonArray(optimized ? "hard" : "easy").get(floor).getAsJsonArray();
        List<int[]> corners = new ArrayList<>();
        for (JsonElement e : all.get(random.nextInt(all.size())).getAsJsonArray()) {
            BlockPos p = corner(e);
            corners.add(new int[] {p.getX(), p.getY(), p.getZ()});
        }
        return expandPath(corners).stream().map(c -> new BlockPos(c[0], c[1], c[2])).toList();
    }

    /** For the practice arena: the spots the solver looks at to recognize a layout. */
    public static synchronized List<BlockPos> probes(int floor) {
        List<BlockPos> out = new ArrayList<>();
        for (JsonElement pair : data().getAsJsonArray("identifier").get(floor).getAsJsonArray()) {
            pair.getAsJsonArray().forEach(p -> out.add(corner(p)));
        }
        return out;
    }

    private static Boolean airAt(Minecraft mc, DungeonRooms.Room room, JsonElement pos) {
        if (pos == null) {
            return null;
        }
        JsonObject p = pos.getAsJsonObject();
        int[] w = room.fromComp(p.get("x").getAsInt(), p.get("z").getAsInt());
        if (!mc.level.hasChunk(w[0] >> 4, w[1] >> 4)) {
            return null;
        }
        return mc.level.getBlockState(new BlockPos(w[0], p.get("y").getAsInt() + DungeonRooms.heightOffset(), w[1])).isAir();
    }

    private static void scan(Minecraft mc, DungeonRooms.Room room) {
        JsonArray identifier = data().getAsJsonArray("identifier");
        JsonArray source = data().getAsJsonArray(selectedOptimized ? "hard" : "easy");
        List<List<BlockPos>> resolved = new ArrayList<>(floors);
        int n = Math.min(3, Math.min(identifier.size(), source.size()));
        for (int floor = 0; floor < n; floor++) {
            if (!resolved.get(floor).isEmpty()) {
                continue;
            }
            JsonArray probes = identifier.get(floor).getAsJsonArray();
            int patternIndex = -1;
            for (int i = 0; i < probes.size(); i++) {
                JsonArray pair = probes.get(i).getAsJsonArray();
                Boolean first = airAt(mc, room, pair.size() > 0 ? pair.get(0) : null);
                Boolean second = airAt(mc, room, pair.size() > 1 ? pair.get(1) : null);
                if (Boolean.TRUE.equals(first) && Boolean.FALSE.equals(second)) {
                    patternIndex = i;
                    break;
                }
            }
            JsonArray floorPatterns = source.get(floor).getAsJsonArray();
            if (patternIndex < 0 || patternIndex >= floorPatterns.size()) {
                continue;
            }
            List<int[]> corners = new ArrayList<>();
            for (JsonElement e : floorPatterns.get(patternIndex).getAsJsonArray()) {
                JsonObject p = e.getAsJsonObject();
                int[] w = room.fromComp(p.get("x").getAsInt(), p.get("z").getAsInt());
                corners.add(new int[] {w[0], p.get("y").getAsInt() + DungeonRooms.heightOffset(), w[1]});
            }
            List<BlockPos> path = new ArrayList<>();
            for (int[] c : expandPath(corners)) {
                path.add(new BlockPos(c[0], c[1], c[2]));
            }
            resolved.set(floor, path);
        }
        floors = resolved;
        List<List<Vec3>> out = new ArrayList<>();
        for (List<BlockPos> f : floors) {
            if (!f.isEmpty()) {
                out.add(f.stream().map(b -> new Vec3(b.getX() + 0.5, b.getY() + 0.1, b.getZ() + 0.5)).toList());
            }
        }
        patterns = out;
    }

    /** Fills in every block between cardinal route corners (IceFillWalkerLogic.expandPath). */
    static List<int[]> expandPath(List<int[]> corners) {
        List<int[]> path = new ArrayList<>();
        if (corners.isEmpty()) {
            return path;
        }
        path.add(corners.get(0));
        for (int i = 1; i < corners.size(); i++) {
            int[] prev = path.get(path.size() - 1);
            int[] next = corners.get(i);
            if (prev[1] != next[1] || (prev[0] != next[0] && prev[2] != next[2])) {
                throw new IllegalArgumentException("Non-cardinal Ice Fill route");
            }
            int dx = Integer.compare(next[0] - prev[0], 0);
            int dz = Integer.compare(next[2] - prev[2], 0);
            int steps = Math.abs(next[0] - prev[0]) + Math.abs(next[2] - prev[2]);
            for (int s = 0; s < steps; s++) {
                int[] last = path.get(path.size() - 1);
                path.add(new int[] {last[0] + dx, last[1], last[2] + dz});
            }
        }
        return path;
    }
}
