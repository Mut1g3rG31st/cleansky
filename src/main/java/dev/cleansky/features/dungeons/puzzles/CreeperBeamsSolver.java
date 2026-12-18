package dev.cleansky.features.dungeons.puzzles;

import com.google.gson.JsonElement;
import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonRooms;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Creeper Beams Solver: shows which sea lanterns belong together. Port of the reference mod's
 * CreeperBeamsSolver with the same 13 lantern pairs (room coordinates) and the same 8 colours: both
 * lanterns get a box (fill 0.38, outline 1.0, through walls) and a line between them. Pairs vanish
 * once a lantern turns into prismarine.
 *
 * <p>Simplification: the original recalculates on every block update; CleanSky rechecks the 13 pairs
 * every 10 ticks while you are in the room.
 */
public final class CreeperBeamsSolver {
    private static final float[][] COLORS = {{1F, 200 / 255F, 0F}, {0F, 1F, 0F}, {1F, 0F, 1F}, {0F, 1F, 1F},
            {1F, 1F, 0F}, {1F, 0F, 0F}, {1F, 1F, 1F}, {128 / 255F, 0F, 128 / 255F}};

    private record LanternPair(BlockPos first, BlockPos second, float[] color) {}

    private static List<int[]> solutions;
    private static List<LanternPair> pairs = List.of();
    private static boolean inRoom;
    private static int tick;

    private CreeperBeamsSolver() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            DungeonRooms.Room room = Config.get().creeperBeamsSolver ? DungeonRooms.current() : null;
            if (room != null && room.hasRotation() && "puzzle".equals(room.type()) && "Creeper Beams".equals(room.name())) {
                inRoom = true;
                if (pairs.isEmpty() || tick++ % 10 == 0) {
                    recalculate(room);
                }
            } else if (inRoom) {
                inRoom = false;
                pairs = List.of();
            }
        });
        WorldRender.register(frame -> {
            if (!Config.get().creeperBeamsSolver || !inRoom) {
                return;
            }
            for (LanternPair p : pairs) {
                float[] c = p.color();
                Esp.box(frame, new AABB(p.first()), c[0], c[1], c[2], 0.38F, 1.0F, true, 0.014F, false);
                Esp.box(frame, new AABB(p.second()), c[0], c[1], c[2], 0.38F, 1.0F, true, 0.014F, false);
                Esp.line(frame, Vec3.atCenterOf(p.first()), Vec3.atCenterOf(p.second()), c[0], c[1], c[2], 1.0F, 0.08F, true);
            }
        });
    }

    private static List<int[]> solutions() {
        if (solutions == null) {
            List<int[]> list = new ArrayList<>();
            for (JsonElement e : PuzzleData.load("creeperBeamsSolutions.json").getAsJsonArray()) {
                var a = e.getAsJsonArray();
                int[] v = new int[a.size()];
                for (int i = 0; i < v.length; i++) {
                    v[i] = a.get(i).getAsInt();
                }
                list.add(v);
            }
            solutions = list;
        }
        return solutions;
    }

    private static void recalculate(DungeonRooms.Room room) {
        Minecraft mc = Minecraft.getInstance();
        List<LanternPair> out = new ArrayList<>();
        List<int[]> data = solutions();
        for (int i = 0; i < data.size(); i++) {
            int[] d = data.get(i);
            if (d.length < 6) {
                continue;
            }
            int[] a = room.fromComp(d[0], d[2]);
            int[] b = room.fromComp(d[3], d[5]);
            BlockPos first = new BlockPos(a[0], d[1], a[1]);
            BlockPos second = new BlockPos(b[0], d[4], b[1]);
            if (mc.level.getBlockState(first).getBlock() == Blocks.SEA_LANTERN
                    && mc.level.getBlockState(second).getBlock() == Blocks.SEA_LANTERN) {
                out.add(new LanternPair(first, second, COLORS[i % COLORS.length]));
            }
        }
        pairs = List.copyOf(out);
    }
}
