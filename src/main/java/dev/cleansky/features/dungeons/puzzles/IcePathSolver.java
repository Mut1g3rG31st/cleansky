package dev.cleansky.features.dungeons.puzzles;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Ice Path Solver: draws the silverfish's route as lines at y 67.5 (next move green, the rest red)
 * and drops each segment once the silverfish reaches its end (within 0.8 blocks). Port of the
 * reference mod's IcePathSolver with the same 10 route segments in room coordinates.
 */
public final class IcePathSolver {
    private static final int[][] SOLUTION = {{8, 9, 12, 9}, {12, 9, 12, 8}, {12, 8, 20, 8}, {20, 8, 20, 24},
            {20, 24, 19, 24}, {19, 24, 19, 23}, {19, 23, 21, 23}, {21, 23, 21, 14}, {21, 14, 14, 14}, {14, 14, 14, 25}};

    private static final Deque<int[]> current = new ArrayDeque<>();
    private static boolean inPath;
    private static boolean initialized;
    private static Silverfish silverfish;

    private IcePathSolver() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (!Config.get().icePathSolver || !ScoreboardUtil.inDungeon()) {
                if (inPath) {
                    reset();
                }
                return;
            }
            tick(mc);
        });
        WorldRender.register(frame -> {
            if (!Config.get().icePathSolver || !inPath || !ScoreboardUtil.inDungeon()) {
                return;
            }
            int i = 0;
            for (int[] s : List.copyOf(current)) {
                boolean first = i++ == 0;
                Esp.line(frame, new Vec3(s[0] + 0.5, 67.5, s[1] + 0.5), new Vec3(s[2] + 0.5, 67.5, s[3] + 0.5),
                        first ? 0F : 1F, first ? 1F : 0F, 0F, 1.0F, 0.08F, true);
            }
        });
    }

    private static void reset() {
        inPath = false;
        initialized = false;
        current.clear();
        silverfish = null;
    }

    private static void tick(Minecraft mc) {
        DungeonRooms.Room room = DungeonRooms.current();
        if (room == null || !room.hasRotation() || !"puzzle".equals(room.type()) || !"Ice Path".equals(room.name())) {
            if (inPath) {
                reset();
            }
            return;
        }
        inPath = true;
        if (!initialized) {
            current.clear();
            for (int[] s : SOLUTION) {
                int[] a = room.fromComp(s[0], s[1]);
                int[] b = room.fromComp(s[2], s[3]);
                current.add(new int[] {a[0], a[1], b[0], b[1]});
            }
            initialized = true;
        }
        if (mc.level == null) {
            return;
        }
        if (silverfish == null || silverfish.isRemoved() || !silverfish.isAlive()) {
            silverfish = null;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof Silverfish s) {
                    silverfish = s;
                    break;
                }
            }
            if (current.size() == 1) {
                current.clear();
            }
        }
        if (silverfish != null && !current.isEmpty()) {
            int[] first = current.peek();
            double dist = Math.abs(silverfish.getX() - (first[2] + 0.5)) + Math.abs(silverfish.getZ() - (first[3] + 0.5));
            if (dist < 0.8) {
                current.poll();
            }
        }
    }
}
