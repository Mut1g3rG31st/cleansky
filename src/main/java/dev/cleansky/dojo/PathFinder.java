package dev.cleansky.dojo;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Finds a walkable way between two points (A* over the blocks), CleanSky's own version of the reference
 * mod's WalkingPathfinder. Taken from the original: the walking times as costs, the heuristic weight 1.05, the extra cost for
 * walls and long falls. Different: real floor heights (slabs, carpets, snow, soul sand), stairs without
 * jumping, jumps over gaps of one or two blocks, dangerous blocks are avoided, a partial way if the target
 * isn't loaded or reachable yet, and the way is straightened so it isn't walked in 45 degree steps.
 * Left out: ladders, vines, doors, swimming, breaking and placing blocks. Only reads the loaded world.
 */
public final class PathFinder {
    private static final double STRAIGHT = 3.563791874554526;
    private static final double DIAGONAL = 5.039962802470047;
    private static final double JUMP_COST = 9.0;
    private static final double STEP = 0.6;
    private static final int MAX_NODES = 60_000;
    private static final int[][] DIRS = {{0, -1}, {0, 1}, {1, 0}, {-1, 0}, {1, -1}, {-1, -1}, {1, 1}, {-1, 1}};

    /** How a point is reached from the one before it. */
    public enum Move { WALK, JUMP, GAP, DROP }

    public record Point(Vec3 pos, Move move) {}

    /** @param edgeSafe keep off edges and never jump gaps; @param maxDrop highest fall in blocks */
    public record Options(boolean edgeSafe, int maxDrop) {
        public static final Options NORMAL = new Options(false, 12);
        public static final Options EDGE_SAFE = new Options(true, 1);
    }

    /** @param complete false if the way only leads closer to the target; error is null if there is a way */
    public record Result(List<Point> points, boolean complete, int explored, String error) {}

    private static final class Node {
        final int x;
        final int y;
        final int z;
        final double height;
        double g = Double.MAX_VALUE;
        double f;
        Node parent;
        Move move = Move.WALK;
        boolean closed;

        Node(int x, int y, int z, double height) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.height = height;
        }

        Vec3 pos() {
            return new Vec3(x + 0.5, height, z + 0.5);
        }
    }

    private record Open(Node node, double f) {}

    private final Ground ground;
    private final Options options;
    private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
    private final PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
    private Vec3 goal;

    private PathFinder(Level level, Options options) {
        this.ground = new Ground(level);
        this.options = options;
    }

    public static Result find(Level level, Vec3 start, Vec3 goal, Options options) {
        return new PathFinder(level, options).search(start, goal);
    }

    private Result search(Vec3 from, Vec3 to) {
        Node start = near(from, 1);
        if (start == null) {
            return new Result(List.of(), false, 0, "you are not standing on solid ground");
        }
        Node end = near(to, 2);
        goal = end != null ? end.pos() : to;
        start.g = 0;
        open.add(new Open(start, heuristic(start)));
        Node best = start;
        double bestH = heuristic(start);
        int explored = 0;
        while (!open.isEmpty() && explored < MAX_NODES) {
            Node n = open.poll().node;
            if (n.closed) {
                continue;
            }
            n.closed = true;
            explored++;
            if (n == end) {
                return new Result(points(n), true, explored, null);
            }
            double h = heuristic(n);
            if (h < bestH) {
                bestH = h;
                best = n;
            }
            expand(n);
        }
        if (best == start || best.pos().distanceTo(start.pos()) < 1.5) {
            return new Result(List.of(), false, explored, "no way found");
        }
        return new Result(points(best), false, explored, null);
    }

    /** The closest place to stand within a few blocks. */
    private Node near(Vec3 p, int radius) {
        int bx = Mth.floor(p.x);
        int by = Mth.floor(p.y + 0.01);
        int bz = Mth.floor(p.z);
        Node best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dy = 1; dy >= -3; dy--) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    float h = ground.floor(bx + dx, by + dy, bz + dz);
                    if (Float.isNaN(h)) {
                        continue;
                    }
                    double y = by + dy + h;
                    double d = Mth.square(bx + dx + 0.5 - p.x) + Mth.square(bz + dz + 0.5 - p.z) + 0.8 * Mth.square(y - p.y);
                    if (d < bestDist) {
                        bestDist = d;
                        best = node(bx + dx, by + dy, bz + dz, y);
                    }
                }
            }
        }
        return best;
    }

    private Node node(int x, int y, int z, double height) {
        long key = BlockPos.asLong(x, y, z);
        Node n = nodes.get(key);
        if (n == null) {
            n = new Node(x, y, z, height);
            nodes.put(key, n);
        }
        return n;
    }

    private double heuristic(Node n) {
        double dx = Math.abs(n.x + 0.5 - goal.x);
        double dz = Math.abs(n.z + 0.5 - goal.z);
        double diagonal = Math.min(dx, dz);
        return (diagonal * DIAGONAL + (Math.max(dx, dz) - diagonal) * STRAIGHT + Math.abs(n.height - goal.y) * 2.0) * 1.05;
    }

    private void add(Node from, int x, int y, int z, double height, Move move, double cost) {
        Node to = node(x, y, z, height);
        if (to.closed) {
            return;
        }
        double g = from.g + cost + penalty(to);
        if (g < to.g) {
            to.g = g;
            to.parent = from;
            to.move = move;
            open.add(new Open(to, g + heuristic(to)));
        }
    }

    private double penalty(Node n) {
        double cost = ground.water(n.x, n.y, n.z) ? 15 : 0;
        boolean wall = false;
        boolean edge = false;
        for (int[] d : DIRS) {
            int x = n.x + d[0];
            int z = n.z + d[1];
            if (ground.top(x, n.y + 1, z) > 0) {
                wall = true;
            } else if (!edge && ground.top(x, n.y, z) == 0 && ground.top(x, n.y - 1, z) == 0 && ground.top(x, n.y - 2, z) == 0) {
                edge = true;
            }
        }
        return cost + (wall ? 1 : 0) + (edge ? options.edgeSafe ? 60 : 2 : 0);
    }

    private void expand(Node n) {
        boolean headFree = ground.top(n.x, n.y + 2, n.z) == 0;
        for (int i = 0; i < DIRS.length; i++) {
            int dx = DIRS[i][0];
            int dz = DIRS[i][1];
            int x = n.x + dx;
            int z = n.z + dz;
            boolean diagonal = i >= 4;
            if (diagonal && !(level(n, n.x + dx, n.z) && level(n, n.x, n.z + dz))) {
                continue;
            }
            boolean found = false;
            for (int y = n.y + 1; y >= n.y - 1 && !found; y--) {
                float h = ground.floor(x, y, z);
                if (Float.isNaN(h)) {
                    continue;
                }
                double height = y + h;
                double rise = height - n.height;
                if (Math.abs(rise) <= STEP) {
                    if (rise > 0.2 && !headFree) {
                        break;
                    }
                    add(n, x, y, z, height, Move.WALK, (diagonal ? DIAGONAL : STRAIGHT) + Math.abs(rise));
                    found = true;
                } else if (rise > 0 && rise <= 1.2 && !diagonal && headFree) {
                    boolean stairs = rise <= 1.01 && ground.stairsUp(x, y - 1, z, dx, dz);
                    add(n, x, y, z, height, stairs ? Move.WALK : Move.JUMP, STRAIGHT + (stairs ? 1 : JUMP_COST));
                    found = true;
                } else if (rise > 0) {
                    break;
                }
            }
            if (found || diagonal || ground.top(x, n.y, z) > 0 || ground.top(x, n.y + 1, z) > 0) {
                continue;
            }
            drop(n, x, z);
            if (!options.edgeSafe && headFree) {
                gap(n, dx, dz);
            }
        }
    }

    /** Whether you can walk from n to the block beside it without climbing or falling. */
    private boolean level(Node n, int x, int z) {
        for (int y = n.y + 1; y >= n.y - 1; y--) {
            float h = ground.floor(x, y, z);
            if (!Float.isNaN(h)) {
                return Math.abs(y + h - n.height) <= STEP;
            }
        }
        return false;
    }

    private void drop(Node n, int x, int z) {
        for (int y = n.y - 1; y >= n.y - options.maxDrop - 1; y--) {
            float h = ground.floor(x, y, z);
            if (!Float.isNaN(h)) {
                double fall = n.height - y - h;
                if (fall <= options.maxDrop + 0.01) {
                    double hurt = Math.max(0, fall - 3);
                    add(n, x, y, z, y + h, Move.DROP, STRAIGHT + 2 + Math.sqrt(fall) * 3 + hurt * hurt * 2);
                }
                return;
            }
            if (ground.top(x, y, z) > 0 || ground.fluid(x, y, z)) {
                return;
            }
        }
    }

    /** Sprint jump over one or two missing blocks, landing on the same level or one lower. */
    private void gap(Node n, int dx, int dz) {
        for (int k = 1; k <= 3; k++) {
            int x = n.x + dx * k;
            int z = n.z + dz * k;
            if (k > 1) {
                for (int y = n.y; y >= n.y - 1; y--) {
                    float h = ground.floor(x, y, z);
                    if (!Float.isNaN(h) && ground.top(x, n.y + 1, z) == 0 && ground.top(x, n.y + 2, z) == 0) {
                        if (y + h - n.height <= 0.1) {
                            add(n, x, y, z, y + h, Move.GAP, STRAIGHT * k + JUMP_COST + 4 * (k - 1));
                        }
                        return;
                    }
                }
            }
            if (ground.top(x, n.y, z) > 0 || ground.top(x, n.y + 1, z) > 0 || ground.top(x, n.y + 2, z) > 0
                    || ground.top(x, n.y - 1, z) > 1) {
                return;
            }
        }
    }

    /** The found way as few points as possible: walked parts become straight lines wherever nothing is in between. */
    private List<Point> points(Node end) {
        ArrayList<Node> raw = new ArrayList<>();
        for (Node n = end; n != null; n = n.parent) {
            raw.add(n);
        }
        java.util.Collections.reverse(raw);
        List<Point> out = new ArrayList<>();
        out.add(new Point(raw.getFirst().pos(), Move.WALK));
        int i = 0;
        while (i < raw.size() - 1) {
            int next = i + 1;
            for (int j = i + 1; j < raw.size() && j <= i + 40 && raw.get(j).move == Move.WALK; j++) {
                if (ground.straight(raw.get(i).pos(), raw.get(j).pos())) {
                    next = j;
                }
            }
            out.add(new Point(raw.get(next).pos(), raw.get(next).move));
            i = next;
        }
        return out;
    }

    /** Cached look at the blocks: how high they are and where a player can stand. */
    static final class Ground {
        private static final double HALF = 0.29;
        private final Level level;
        private final Long2FloatOpenHashMap tops = new Long2FloatOpenHashMap();
        private final Long2FloatOpenHashMap floors = new Long2FloatOpenHashMap();
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        Ground(Level level) {
            this.level = level;
            tops.defaultReturnValue(-1F);
            floors.defaultReturnValue(-1F);
        }

        private BlockState state(int x, int y, int z) {
            return level.getBlockState(pos.set(x, y, z));
        }

        /** Top of the block's collision shape (0 = you can walk through). */
        float top(int x, int y, int z) {
            long key = BlockPos.asLong(x, y, z);
            float t = tops.get(key);
            if (t < 0) {
                VoxelShape shape = state(x, y, z).getCollisionShape(level, pos);
                t = shape.isEmpty() ? 0F : (float) Math.max(0.001, shape.max(Direction.Axis.Y));
                tops.put(key, t);
            }
            return t;
        }

        /** Floor height in this block (feet are here), from -0.5 to 0.5, or NaN if you can't stand here. */
        float floor(int x, int y, int z) {
            long key = BlockPos.asLong(x, y, z);
            float f = floors.get(key);
            if (f == -1F) {
                f = computeFloor(x, y, z);
                floors.put(key, f);
            }
            return f;
        }

        private float computeFloor(int x, int y, int z) {
            float own = top(x, y, z);
            if (own > 0.5F || top(x, y + 1, z) > 0) {
                return Float.NaN;
            }
            float h = own;
            if (own == 0) {
                float below = top(x, y - 1, z);
                if (below <= 0.5F || below > 1F) {
                    return Float.NaN;
                }
                h = below - 1F;
            }
            if (h > 0.2F && top(x, y + 2, z) > 0) {
                return Float.NaN;
            }
            if (fluid(x, y + 1, z) || bad(state(x, y, z)) || bad(state(x, y + 1, z)) || own == 0 && badFloor(state(x, y - 1, z))) {
                return Float.NaN;
            }
            return h;
        }

        private static boolean bad(BlockState s) {
            return s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.COBWEB)
                    || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.WITHER_ROSE)
                    || s.is(Blocks.NETHER_PORTAL) || s.is(Blocks.END_PORTAL);
        }

        private static boolean badFloor(BlockState s) {
            return s.is(Blocks.CACTUS) || s.is(Blocks.MAGMA_BLOCK) || s.is(BlockTags.CAMPFIRES);
        }

        boolean fluid(int x, int y, int z) {
            return !state(x, y, z).getFluidState().isEmpty();
        }

        boolean water(int x, int y, int z) {
            return state(x, y, z).getFluidState().is(FluidTags.WATER);
        }

        /** Stairs that go up in this direction (you walk up without jumping). */
        boolean stairsUp(int x, int y, int z, int dx, int dz) {
            BlockState s = state(x, y, z);
            if (!(s.getBlock() instanceof StairBlock) || s.getValue(StairBlock.HALF) != Half.BOTTOM) {
                return false;
            }
            Direction d = s.getValue(StairBlock.FACING);
            return d.getStepX() == dx && d.getStepZ() == dz;
        }

        /** Whether a player can walk in a straight line from a to b without jumping, falling or bumping into something. */
        boolean straight(Vec3 a, Vec3 b) {
            double length = Math.hypot(b.x - a.x, b.z - a.z);
            int steps = Math.max(1, Mth.ceil(length / 0.25));
            double y = a.y;
            for (int i = 0; i <= steps; i++) {
                double t = (double) i / steps;
                double x = a.x + (b.x - a.x) * t;
                double z = a.z + (b.z - a.z) * t;
                double h = height(x, z, y);
                if (Double.isNaN(h) || Double.isNaN(height(x - HALF, z - HALF, h)) || Double.isNaN(height(x + HALF, z - HALF, h))
                        || Double.isNaN(height(x - HALF, z + HALF, h)) || Double.isNaN(height(x + HALF, z + HALF, h))) {
                    return false;
                }
                y = h;
            }
            return Math.abs(y - b.y) <= STEP;
        }

        /** Floor under (x, z) that can be walked onto from height y, or NaN. */
        double height(double x, double z, double y) {
            int bx = Mth.floor(x);
            int bz = Mth.floor(z);
            for (int by = Mth.floor(y + STEP + 0.01); by >= Mth.floor(y - STEP); by--) {
                float h = floor(bx, by, bz);
                if (!Float.isNaN(h)) {
                    return Math.abs(by + h - y) <= STEP + 0.01 ? by + h : Double.NaN;
                }
                if (top(bx, by, bz) > 0) {
                    return Double.NaN;
                }
            }
            return Double.NaN;
        }
    }
}
