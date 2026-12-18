package dev.cleansky.features.dungeons.puzzles;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;

import java.util.Arrays;

/**
 * Tic Tac Toe Solver: highlights the best move. Port of the reference mod's TicTacToeSolver +
 * TicTacToeLogic: the board is read from the map item frames (colour index 114 at position 2700 = X,
 * elsewhere = O), and when X has made more moves than O, a minimax search with alpha-beta (move order
 * centre, corners, edges; first move answered with centre or corner) picks O's best square. Box fill
 * 0.28, outline 1.0 (0.014), green.
 */
public final class TicTacToeSolver {
    private static final int[][] BOARD_POS = {{8, 72, 17}, {8, 72, 16}, {8, 72, 15}, {8, 71, 17}, {8, 71, 16},
            {8, 71, 15}, {8, 70, 17}, {8, 70, 16}, {8, 70, 15}};
    private static final int[] MOVE_ORDER = {4, 0, 2, 6, 8, 1, 3, 5, 7};
    private static final int[][] LINES = {{0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}};

    private static boolean inTTT;
    private static int bestMove = -1;
    private static final String[] board = new String[9];

    private TicTacToeSolver() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (Config.get().ticTacToeSolver && ScoreboardUtil.inDungeon()) {
                tick(mc);
            } else if (inTTT) {
                reset();
            }
        });
        WorldRender.register(frame -> {
            if (!Config.get().ticTacToeSolver || !inTTT || bestMove < 0 || !ScoreboardUtil.inDungeon()) {
                return;
            }
            DungeonRooms.Room room = DungeonRooms.current();
            if (room == null || !room.hasRotation()) {
                return;
            }
            int[] t = BOARD_POS[bestMove];
            int[] p = room.fromComp(t[0] - 1, t[2]);
            AABB box = new AABB(p[0], t[1], p[1], p[0] + 1.0, t[1] + 1.0, p[1] + 1.0);
            Esp.box(frame, box, 0F, 1F, 0F, 0.28F, 1.0F, Config.get().dungeonESPThroughWalls, 0.014F, false);
        });
    }

    private static void reset() {
        inTTT = false;
        bestMove = -1;
        Arrays.fill(board, null);
    }

    private static void tick(Minecraft mc) {
        DungeonRooms.Room room = DungeonRooms.current();
        boolean here = room != null && room.hasRotation() && "puzzle".equals(room.type()) && "Tic Tac Toe".equals(room.name());
        if (!here) {
            if (inTTT) {
                reset();
            }
            return;
        }
        inTTT = true;
        if (mc.level == null) {
            return;
        }
        String[] next = new String[9];
        int[] start = room.fromComp(7, 14);
        int[] end = room.fromComp(9, 18);
        AABB bounds = new AABB(Math.min(start[0], end[0]), 69.0, Math.min(start[1], end[1]),
                Math.max(start[0], end[0]) + 1.0, 74.0, Math.max(start[1], end[1]) + 1.0);
        for (ItemFrame frame : mc.level.getEntitiesOfClass(ItemFrame.class, bounds)) {
            ItemStack item = frame.getItem();
            if (!(item.getItem() instanceof MapItem)) {
                continue;
            }
            MapId id = item.get(DataComponents.MAP_ID);
            MapItemSavedData data = id != null ? mc.level.getMapData(id) : null;
            if (data == null || data.colors == null) {
                continue;
            }
            int colorIndex = -1;
            for (int i = 0; i < data.colors.length; i++) {
                if (data.colors[i] == (byte) 114) {
                    colorIndex = i;
                    break;
                }
            }
            if (colorIndex == -1) {
                continue;
            }
            int[] comp = room.fromPos((int) Math.floor(frame.getX()), (int) Math.floor(frame.getZ()));
            int fy = (int) frame.getY();
            for (int i = 0; i < BOARD_POS.length; i++) {
                if (BOARD_POS[i][0] == comp[0] && BOARD_POS[i][1] == fy && BOARD_POS[i][2] == comp[1]) {
                    next[i] = colorIndex == 2700 ? "X" : "O";
                    break;
                }
            }
        }
        if (!Arrays.equals(next, board)) {
            System.arraycopy(next, 0, board, 0, 9);
            int x = 0;
            int o = 0;
            for (String s : board) {
                if ("X".equals(s)) {
                    x++;
                } else if ("O".equals(s)) {
                    o++;
                }
            }
            bestMove = x > o ? bestMove(board.clone(), "O") : -1;
        }
    }

    static int bestMove(String[] b, String player) {
        int filled = 0;
        for (String s : b) {
            if (s != null) {
                filled++;
            }
        }
        if (filled == 1) {
            return b[4] == null ? 4 : 0;
        }
        boolean maximizing = "X".equals(player);
        int best = -1;
        int bestScore = maximizing ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        for (int index : MOVE_ORDER) {
            if (b[index] != null) {
                continue;
            }
            String[] next = b.clone();
            next[index] = player;
            int score = minimax(next, 0, Integer.MIN_VALUE, Integer.MAX_VALUE, !maximizing);
            if (maximizing ? score > bestScore : score < bestScore) {
                bestScore = score;
                best = index;
            }
        }
        return best;
    }

    private static int minimax(String[] b, int depth, int alpha, int beta, boolean maximizingX) {
        if (winner(b, "X")) {
            return 10 - depth;
        }
        if (winner(b, "O")) {
            return depth - 10;
        }
        boolean full = true;
        for (String s : b) {
            if (s == null) {
                full = false;
                break;
            }
        }
        if (full) {
            return 0;
        }
        int a = alpha;
        int be = beta;
        int best = maximizingX ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        for (int index : MOVE_ORDER) {
            if (b[index] != null) {
                continue;
            }
            String[] next = b.clone();
            next[index] = maximizingX ? "X" : "O";
            int score = minimax(next, depth + 1, a, be, !maximizingX);
            if (maximizingX) {
                best = Math.max(best, score);
                a = Math.max(a, score);
            } else {
                best = Math.min(best, score);
                be = Math.min(be, score);
            }
            if (be <= a) {
                break;
            }
        }
        return best;
    }

    private static boolean winner(String[] b, String p) {
        for (int[] l : LINES) {
            if (p.equals(b[l[0]]) && p.equals(b[l[1]]) && p.equals(b[l[2]])) {
                return true;
            }
        }
        return false;
    }
}
