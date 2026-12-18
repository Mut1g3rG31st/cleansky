package dev.cleansky.features.dungeons.puzzles;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonRooms;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Teleport Maze Solver: after every teleport it keeps only the pads your view direction points at
 * (32-block ray against each pad inflated by 0.75), so the remaining candidates narrow down to the
 * exit. Port of the reference mod's TeleportMazeSolver with the same 30 pad positions: green = the
 * one remaining pad, orange = still possible, red = visited, white (faint) = ruled out.
 */
public final class TeleportMazeSolver {
    private static final int[][] RELATIVE_PADS = {{4, 69, 12}, {4, 69, 6}, {10, 69, 12}, {10, 69, 6}, {4, 69, 20},
            {4, 69, 14}, {10, 69, 20}, {10, 69, 14}, {4, 69, 28}, {4, 69, 22}, {10, 69, 28}, {10, 69, 22},
            {12, 69, 28}, {12, 69, 22}, {18, 69, 28}, {18, 69, 22}, {20, 69, 28}, {20, 69, 22}, {26, 69, 28},
            {26, 69, 22}, {26, 69, 20}, {26, 69, 14}, {20, 69, 20}, {20, 69, 14}, {26, 69, 12}, {26, 69, 6},
            {20, 69, 12}, {20, 69, 6}, {15, 69, 14}, {15, 69, 12}};

    private static List<BlockPos> pads = List.of();
    private static List<BlockPos> correct = List.of();
    private static final Set<BlockPos> visited = new LinkedHashSet<>();
    private static boolean inMaze;

    private TeleportMazeSolver() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            DungeonRooms.Room room = Config.get().teleportMazeSolver ? DungeonRooms.current() : null;
            if (room != null && room.hasRotation() && "puzzle".equals(room.type()) && "Teleport Maze".equals(room.name())) {
                inMaze = true;
                if (pads.isEmpty()) {
                    List<BlockPos> list = new ArrayList<>();
                    for (int[] r : RELATIVE_PADS) {
                        int[] w = room.fromComp(r[0], r[2]);
                        list.add(new BlockPos(w[0], r[1], w[1]));
                    }
                    pads = List.copyOf(list);
                    correct = pads;
                }
            } else if (inMaze) {
                inMaze = false;
                pads = List.of();
                correct = List.of();
                visited.clear();
            }
        });
        WorldRender.register(frame -> {
            if (!Config.get().teleportMazeSolver || !inMaze) {
                return;
            }
            for (BlockPos pad : pads) {
                boolean isCorrect = correct.contains(pad);
                float r;
                float g;
                float b;
                if (isCorrect && correct.size() == 1) {
                    r = 0F; g = 1F; b = 0F;
                } else if (isCorrect) {
                    r = 1F; g = 200 / 255F; b = 0F;
                } else if (visited.contains(pad)) {
                    r = 1F; g = 0F; b = 0F;
                } else {
                    r = 1F; g = 1F; b = 1F;
                }
                float alpha = !isCorrect && !visited.contains(pad) ? 0.12F : 0.42F;
                Esp.box(frame, new AABB(pad), r, g, b, alpha, 0F, false, 0.02F, true);
            }
        });
    }

    /** From ClientPacketListenerMixin (read-only, client thread): the server teleported the player. */
    public static void onPositionPacket(ClientboundPlayerPositionPacket packet) {
        if (!inMaze || pads.isEmpty()) {
            return;
        }
        PositionMoveRotation change = packet.change();
        Vec3 position = change.position();
        if (position.x % 0.5 != 0.0 || position.y != 69.5 || position.z % 0.5 != 0.0) {
            return;
        }
        AABB arrival = AABB.unitCubeFromLowerCorner(position).inflate(1.0, 0.0, 1.0);
        var player = Minecraft.getInstance().player;
        AABB playerBox = player != null ? player.getBoundingBox().inflate(1.0, 0.0, 1.0) : null;
        for (BlockPos pad : pads) {
            if (arrival.intersects(new AABB(pad)) || (playerBox != null && playerBox.intersects(new AABB(pad)))) {
                visited.add(pad);
            }
        }
        updateCorrect(position, change.yRot(), change.xRot());
    }

    private static void updateCorrect(Vec3 position, float yaw, float pitch) {
        if (correct.isEmpty()) {
            correct = pads;
        }
        Vec3 end = position.add(Vec3.directionFromRotation(pitch, yaw).scale(32.0));
        var player = Minecraft.getInstance().player;
        List<BlockPos> next = new ArrayList<>();
        for (BlockPos pad : correct) {
            if (visited.contains(pad)) {
                continue;
            }
            AABB tall = new AABB(pad.getX(), pad.getY(), pad.getZ(), pad.getX() + 1.0, pad.getY() + 4.0, pad.getZ() + 1.0)
                    .inflate(0.75, 0.0, 0.75);
            if (!tall.clip(position, end).isPresent()) {
                continue;
            }
            if (player == null || new AABB(pad).inflate(0.5, 0.0, 0.5).intersects(player.getBoundingBox())) {
                continue;
            }
            next.add(pad);
        }
        correct = List.copyOf(next);
    }
}
