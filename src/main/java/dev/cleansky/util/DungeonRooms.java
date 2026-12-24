package dev.cleansky.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lightweight replacement for the reference mod's DungeonScanner, enough for the puzzle solvers:
 * identifies the room you stand in by the same ceiling hash (legacy block IDs, y 140..12 at the room
 * centre) and the same rooms.json, and finds a 1x1 room's rotation by the blue terracotta in one of
 * its corners (offsets +/-15, at the roof height), exactly like DungeonRoom.findRotation.
 * {@link Room#fromComp} / {@link Room#fromPos} convert room-relative and world coordinates the same
 * way as the original.
 *
 * <p>Simplification: multi-tile rooms are recognised by name but get no rotation (no puzzle needs
 * one); the original's full map, door and checkmark tracking is not part of this.
 */
public final class DungeonRooms {
    public record Room(String name, String type, int cornerX, int cornerZ, int rotation, int centerX, int centerZ) {
        public boolean hasRotation() {
            return rotation != -1;
        }

        /** Room-relative (x, z) to world (x, z). */
        public int[] fromComp(int x, int z) {
            int[] r = rotate(x, z, (360 - rotation) % 360);
            return new int[] {r[0] + cornerX, r[1] + cornerZ};
        }

        /** World (x, z) to room-relative (x, z). */
        public int[] fromPos(int x, int z) {
            return rotate(x - cornerX, z - cornerZ, rotation);
        }

        private static int[] rotate(int x, int z, int degree) {
            return switch (degree) {
                case 90 -> new int[] {z, -x};
                case 180 -> new int[] {-x, -z};
                case 270 -> new int[] {-z, x};
                default -> new int[] {x, z};
            };
        }
    }

    private record RoomData(String name, String type, String shape, int secrets) {}

    /** Name, type and secret count of a room core, for the dungeon map. */
    public record Info(String name, String type, int secrets) {}

    private static final int[][] CORNER_OFFSETS = {{-15, -15}, {15, -15}, {15, 15}, {-15, 15}};
    private static Map<Integer, RoomData> byCore;
    /** Per 6x6 room tile: identified room (null = not yet identified). */
    private static final Room[][] tiles = new Room[6][6];
    private static ClientLevel level;
    private static int tick;

    private static Room simulated;
    private static int simulatedHeight;

    private DungeonRooms() {}

    /** Practice arena in singleplayer. @param height how much higher than in a dungeon it is built */
    public static void simulate(Room room, int height) {
        simulated = room;
        simulatedHeight = height;
    }

    /** Added to heights from the puzzle data; 0 in real dungeons. */
    public static int heightOffset() {
        return simulated == null ? 0 : simulatedHeight;
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != level || !ScoreboardUtil.inDungeon()) {
                level = mc.level;
                clear();
            }
            if (mc.level == null || mc.player == null || !ScoreboardUtil.inDungeon() || tick++ % 5 != 0) {
                return;
            }
            int[] t = tileAt(mc.player.getX(), mc.player.getZ());
            if (t != null && (tiles[t[0]][t[1]] == null || !tiles[t[0]][t[1]].hasRotation())) {
                tiles[t[0]][t[1]] = identify(mc.level, t[0], t[1]);
            }
        });
    }

    private static void clear() {
        for (Room[] row : tiles) {
            java.util.Arrays.fill(row, null);
        }
    }

    private static int[] tileAt(double x, double z) {
        int tx = (int) Math.floor((x + 200) / 32);
        int tz = (int) Math.floor((z + 200) / 32);
        return tx < 0 || tx > 5 || tz < 0 || tz > 5 ? null : new int[] {tx, tz};
    }

    /** The room the player stands in, or null (not in a dungeon / not identified yet). */
    public static Room current() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !ScoreboardUtil.inDungeon()) {
            return null;
        }
        if (simulated != null) {
            return simulated;
        }
        int[] t = tileAt(mc.player.getX(), mc.player.getZ());
        return t == null ? null : tiles[t[0]][t[1]];
    }

    /** Current room if it has the given name and a known rotation. */
    public static Room currentNamed(String name) {
        Room r = current();
        return r != null && r.hasRotation() && name.equals(r.name()) ? r : null;
    }

    private static Room identify(ClientLevel world, int tx, int tz) {
        int x = tx * 32 - 185;
        int z = tz * 32 - 185;
        if (!world.hasChunk(x >> 4, z >> 4)) {
            return null;
        }
        load();
        RoomData data = byCore.get(hashCeil(world, x, z));
        if (data == null) {
            return null;
        }
        int rotation = -1;
        int cornerX = 0;
        int cornerZ = 0;
        if (data.type().equals("fairy")) {
            rotation = 0;
            cornerX = x - 15;
            cornerZ = z - 15;
        } else if (data.shape().equals("1x1")) {
            int height = highestY(world, x, z);
            for (int i = 0; i < 4; i++) {
                int cx = x + CORNER_OFFSETS[i][0];
                int cz = z + CORNER_OFFSETS[i][1];
                if (world.hasChunk(cx >> 4, cz >> 4)
                        && world.getBlockState(new BlockPos(cx, height, cz)).getBlock() == Blocks.DYED_TERRACOTTA.blue()) {
                    rotation = i * 90;
                    cornerX = cx;
                    cornerZ = cz;
                    break;
                }
            }
        }
        return new Room(data.name(), data.type(), cornerX, cornerZ, rotation, x, z);
    }

    /** Identifies the room whose core column is at (x, z), or null (DungeonRoom.scan). */
    public static Info lookup(ClientLevel world, int x, int z) {
        load();
        RoomData d = byCore.get(hashCeil(world, x, z));
        return d == null ? null : new Info(d.name(), d.type(), d.secrets());
    }

    /** Highest non-air, non-gold block (DungeonScanner.getHighestY). */
    public static int roofHeight(ClientLevel world, int x, int z) {
        return highestY(world, x, z);
    }

    private static int highestY(ClientLevel world, int x, int z) {
        for (int y = 256; y > -1; y--) {
            BlockState state = world.getBlockState(new BlockPos(x, y, z));
            if (!state.isAir() && state.getBlock() != Blocks.GOLD_BLOCK) {
                return y;
            }
        }
        return 0;
    }

    private static int hashCeil(ClientLevel world, int x, int z) {
        StringBuilder str = new StringBuilder();
        for (int y = 140; y > 11; y--) {
            BlockState state = world.getBlockState(new BlockPos(x, y, z));
            Integer id = legacyId(state);
            if (id == null) {
                continue;
            }
            Block block = state.getBlock();
            str.append(block == Blocks.IRON_BARS || block == Blocks.CHEST ? "0" : String.valueOf(id));
        }
        return str.toString().hashCode();
    }

    private static Integer legacyId(BlockState state) {
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            if (fluid.is(FluidTags.WATER)) {
                return fluid.isSource() ? 9 : 8;
            }
            if (fluid.is(FluidTags.LAVA)) {
                return fluid.isSource() ? 11 : 10;
            }
        }
        Block block = state.getBlock();
        var key = BuiltInRegistries.BLOCK.getKey(block);
        String name = key.getNamespace() + ":" + key.getPath();
        if (block instanceof SlabBlock) {
            name += "[type=" + state.getValue(SlabBlock.TYPE).name().toLowerCase(Locale.ROOT) + "]";
        }
        return LegacyBlockIds.BLOCKS.get(name);
    }

    private static void load() {
        if (byCore != null) {
            return;
        }
        Map<Integer, RoomData> map = new HashMap<>();
        InputStream in = DungeonRooms.class.getResourceAsStream("/assets/cleansky/dungeons/rooms.json");
        if (in == null) {
            throw new IllegalStateException("Missing built-in rooms.json");
        }
        try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            for (JsonElement el : JsonParser.parseReader(r).getAsJsonArray()) {
                JsonObject o = el.getAsJsonObject();
                RoomData d = new RoomData(o.get("name").getAsString(), o.get("type").getAsString(),
                        o.has("shape") ? o.get("shape").getAsString() : "",
                        o.has("secrets") ? o.get("secrets").getAsInt() : 0);
                for (JsonElement c : o.getAsJsonArray("cores")) {
                    map.put(c.getAsInt(), d);
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Broken built-in rooms.json", ex);
        }
        byCore = map;
    }

}
