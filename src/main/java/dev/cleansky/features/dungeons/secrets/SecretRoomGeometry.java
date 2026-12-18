package dev.cleansky.features.dungeons.secrets;

import java.util.List;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Room recognition and rotation for Secret Waypoints, ported 1:1 from the reference mod's
 * SecretRoomGeometry: a column hash through the room's centre identifies the room, and the
 * room's shape plus tile layout (or the blue clay marker for 1x1 rooms) gives its rotation.
 */
public final class SecretRoomGeometry {
    private SecretRoomGeometry() {}

    public record Position(int x, int y, int z) {
        double distanceSquared(Position o) {
            double dx = x - o.x, dy = y - o.y, dz = z - o.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    public record Tile(int x, int z) {
        int sortKey() {
            return x * 1000 + z;
        }
    }

    public record CoreBlock(String name, boolean air, boolean gold, boolean bedrock, boolean skipped) {}

    public enum Rotation {
        NORTH(15, 15), SOUTH(-15, -15), WEST(15, -15), EAST(-15, 15);

        final int dx;
        final int dz;

        Rotation(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }
    }

    public record Transform(int originX, int originZ, Rotation rotation) {
        /** Room-relative position to world position. */
        public Position world(Position p) {
            int x;
            int z;
            switch (rotation) {
                case NORTH -> { x = -p.x(); z = -p.z(); }
                case SOUTH -> { x = p.x(); z = p.z(); }
                case WEST -> { x = -p.z(); z = p.x(); }
                default -> { x = p.z(); z = -p.x(); }
            }
            return new Position(x + originX, p.y(), z + originZ);
        }

        /** World position to room-relative position. */
        public Position relative(Position p) {
            int x = p.x() - originX;
            int z = p.z() - originZ;
            return switch (rotation) {
                case NORTH -> new Position(-x, p.y(), -z);
                case SOUTH -> new Position(x, p.y(), z);
                case WEST -> new Position(z, p.y(), -x);
                case EAST -> new Position(-z, p.y(), x);
            };
        }
    }

    /** Hash of the block column y 140..12 at the room centre, plus the room's roof height. */
    public static int[] roomCore(IntFunction<CoreBlock> blockAt) {
        StringBuilder key = new StringBuilder(1024);
        boolean foundHighest = false;
        int height = 0;
        int bedrock = 0;
        for (int y = 140; y > 11; y--) {
            CoreBlock block = blockAt.apply(y);
            if (!foundHighest) {
                if (!block.air() && !block.gold()) {
                    foundHighest = true;
                    height = y;
                } else {
                    key.append('0');
                }
            }
            if (foundHighest) {
                if (block.air() && bedrock >= 2 && y < 69) {
                    for (int i = 0; i < y - 11; i++) {
                        key.append('0');
                    }
                    break;
                }
                if (block.bedrock()) {
                    bedrock++;
                } else {
                    bedrock = 0;
                    if (block.skipped()) {
                        continue;
                    }
                }
                key.append(block.name());
            }
        }
        return new int[] {key.toString().hashCode(), height};
    }

    public static Transform resolve(String shape, List<Tile> tiles, int height, Predicate<Position> isBlueClay) {
        int expected = switch (shape) {
            case "1x1" -> 1;
            case "1x2" -> 2;
            case "L", "1x3" -> 3;
            case "1x4", "2x2" -> 4;
            default -> -1;
        };
        if (expected < 0 || tiles.stream().distinct().count() != expected) {
            return null;
        }
        int minX = tiles.stream().mapToInt(Tile::x).min().orElseThrow();
        int minZ = tiles.stream().mapToInt(Tile::z).min().orElseThrow();
        Tile top = new Tile(minX, minZ);
        Tile bottom = tiles.get(0);
        for (Tile t : tiles) {
            if (t.sortKey() > bottom.sortKey()) {
                bottom = t;
            }
        }
        int tx = top.x() * 32 - 185;
        int tz = top.z() * 32 - 185;
        if (shape.equals("1x1")) {
            for (Rotation rot : Rotation.values()) {
                if (isBlueClay.test(new Position(tx + rot.dx, height, tz + rot.dz))) {
                    return new Transform(tx + rot.dx, tz + rot.dz, rot);
                }
            }
            return null;
        }
        Tile other = null;
        if (shape.equals("L")) {
            for (Tile t : tiles) {
                if (!t.equals(top) && !t.equals(bottom)) {
                    other = t;
                    break;
                }
            }
            if (other == null) {
                return null;
            }
        }
        Rotation rot;
        if (shape.equals("L")) {
            if (top.x() == bottom.x()) {
                rot = Rotation.EAST;
            } else if (top.z() == bottom.z()) {
                rot = Rotation.WEST;
            } else {
                rot = other.x() == top.x() ? Rotation.SOUTH : Rotation.NORTH;
            }
        } else {
            rot = top.x() == bottom.x() ? Rotation.WEST : Rotation.SOUTH;
        }
        int bx = bottom.x() * 32 - 185;
        int bz = bottom.z() * 32 - 185;
        int ox;
        int oz;
        if (shape.equals("L")) {
            switch (rot) {
                case EAST -> { ox = other.x() * 32 - 200; oz = tz + 15; }
                case WEST -> { ox = bx + 15; oz = bz - 15; }
                case SOUTH -> { ox = tx - 15; oz = tz - 15; }
                default -> { ox = bx + 15; oz = bz + 15; }
            }
        } else if (rot == Rotation.WEST) {
            ox = tx + 15;
            oz = tz - 15;
        } else {
            ox = tx - 15;
            oz = tz - 15;
        }
        return new Transform(ox, oz, rot);
    }
}
