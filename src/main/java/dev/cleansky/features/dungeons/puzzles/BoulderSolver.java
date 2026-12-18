package dev.cleansky.features.dungeons.puzzles;

import com.google.gson.JsonElement;
import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonRooms;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Boulder Solver: shows which boulders to push. Port of the reference mod's BoulderSolver: reads the
 * 7x6 boulder grid (room coordinates x 24..6, z 24..9 in steps of 3, y 66) into a 42-character
 * signature, looks it up in the same solution file and marks each boulder (cyan, fill 0.42, outline
 * 1.0); a mark disappears when you click its button.
 *
 * <p>Simplification: the click is detected with Fabric's UseBlockCallback (main hand), the original
 * also checks that the server accepted the interaction.
 */
public final class BoulderSolver {
    private record BoxPosition(BlockPos render, BlockPos click) {}

    private static Map<String, List<int[]>> solutions;
    private static final List<BoxPosition> currentPositions = new ArrayList<>();
    private static boolean inBoulder;
    private static boolean initialized;

    private BoulderSolver() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            DungeonRooms.Room room = Config.get().boulderSolver ? DungeonRooms.current() : null;
            if (room != null && room.hasRotation() && "puzzle".equals(room.type()) && "Boulder".equals(room.name())) {
                inBoulder = true;
                if (!initialized) {
                    initialized = scan(room);
                }
            } else if (inBoulder) {
                inBoulder = false;
                initialized = false;
                currentPositions.clear();
            }
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClientSide() && inBoulder && hand == InteractionHand.MAIN_HAND) {
                currentPositions.removeIf(p -> p.click().equals(hit.getBlockPos()));
            }
            return InteractionResult.PASS;
        });
        WorldRender.register(frame -> {
            if (!Config.get().boulderSolver || !inBoulder) {
                return;
            }
            for (BoxPosition p : currentPositions) {
                Esp.box(frame, new AABB(p.render()), 0F, 1F, 1F, 0.42F, 1.0F, Config.get().dungeonESPThroughWalls, 0.02F, true);
            }
        });
    }

    private static Map<String, List<int[]>> solutions() {
        if (solutions == null) {
            Map<String, List<int[]>> map = new HashMap<>();
            for (var e : PuzzleData.load("boulderSolutions.json").getAsJsonObject().entrySet()) {
                List<int[]> list = new ArrayList<>();
                for (JsonElement entry : e.getValue().getAsJsonArray()) {
                    var a = entry.getAsJsonArray();
                    int[] v = new int[a.size()];
                    for (int i = 0; i < v.length; i++) {
                        v[i] = a.get(i).getAsInt();
                    }
                    list.add(v);
                }
                map.put(e.getKey(), list);
            }
            solutions = map;
        }
        return solutions;
    }

    private static boolean scan(DungeonRooms.Room room) {
        Minecraft mc = Minecraft.getInstance();
        StringBuilder sig = new StringBuilder(42);
        for (int z = 24; z >= 9; z -= 3) {
            for (int x = 24; x >= 6; x -= 3) {
                int[] w = room.fromComp(x, z);
                sig.append(mc.level.getBlockState(new BlockPos(w[0], 66, w[1])).isAir() ? '0' : '1');
            }
        }
        List<int[]> solution = solutions().get(sig.toString());
        if (solution == null) {
            return false;
        }
        currentPositions.clear();
        for (int[] e : solution) {
            if (e.length >= 4) {
                int[] render = room.fromComp(e[0], e[1]);
                int[] click = room.fromComp(e[2], e[3]);
                currentPositions.add(new BoxPosition(new BlockPos(render[0], 65, render[1]), new BlockPos(click[0], 65, click[1])));
            }
        }
        return !currentPositions.isEmpty();
    }
}
