package dev.cleansky.features.dungeons.secrets;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Config;
import dev.cleansky.features.dungeons.secrets.SecretRoomGeometry.CoreBlock;
import dev.cleansky.features.dungeons.secrets.SecretRoomGeometry.Position;
import dev.cleansky.features.dungeons.secrets.SecretRoomGeometry.Tile;
import dev.cleansky.features.dungeons.secrets.SecretRoomGeometry.Transform;
import dev.cleansky.render.Esp;
import dev.cleansky.render.EspColor;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Secret Waypoints: shows the built-in secret waypoints of the dungeon room you stand in; collected
 * secrets disappear for the current run. Port of the reference mod's SecretWaypoints with the same
 * waypoint pack (377 waypoints in 142 rooms), the same room-core hashes, rotation logic, drop list,
 * bat-sound and skull UUIDs, colours (chest / item / bat / essence) and box style (outline 0.03,
 * filled waypoints as solid boxes).
 *
 * <p>Simplifications: the waypoint pack ships as plain JSON (the original ships the same JSON
 * gzip-compressed and Base-64-encoded). Picked-up items are noticed when the item entity leaves the
 * client world (Fabric entity-unload event) instead of via a packet mixin, chest/lever/skull clicks via
 * Fabric's UseBlockCallback instead of a Connection mixin. The single Etherwarp-type waypoint of the
 * pack is shown but not ticked off automatically (the original's etherwarp raycast is not ported).
 */
public final class SecretWaypoints {
    private static final List<String> DROPS = List.of("Health Potion VIII Splash Potion",
            "Healing Potion 8 Splash Potion", "Healing Potion VIII Splash Potion", "Healing VIII Splash Potion",
            "Healing 8 Splash Potion", "Decoy", "Inflatable Jerry", "Spirit Leap", "Trap", "Training Weights",
            "Defuse Kit", "Dungeon Chest Key", "Treasure Talisman", "Revive Stone", "Architect's First Draft",
            "Secret Dye", "Candycomb");
    private static final String WITHER_ESSENCE_SKULL = "2865274b-3097-394e-8149-ec629c72d850";
    private static final String REDSTONE_KEY_SKULL = "fed95410-aba1-39df-9b95-1d4f361eb66e";

    enum Palette { GREEN, BLUE, CYAN, PURPLE }

    enum Type { NONE, NORMAL, SECRET, ETHERWARP }

    record Waypoint(Position position, Palette palette, boolean filled, AABB bounds, Type type) {}

    private record RoomData(String name, String shape) {}

    private record Scanned(RoomData data, int height) {}

    private record Room(String name, Transform transform) {}

    private record Visible(Waypoint waypoint, Position position) {}

    private static Map<String, List<Waypoint>> pack;
    private static Map<Integer, RoomData> byCore;
    private static final Map<Tile, Scanned> scanned = new LinkedHashMap<>();
    private static final Map<String, Set<Integer>> consumed = new HashMap<>();
    private static volatile List<Visible> visible = List.of();
    private static ClientLevel level;
    private static int scanTick;
    private static boolean wasInDungeon;

    private SecretWaypoints() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(SecretWaypoints::tick);
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof ItemEntity item) {
                onItemRemoved(item);
            }
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClientSide() && hand == InteractionHand.MAIN_HAND) {
                onUseBlock(world, hit.getBlockPos());
            }
            return InteractionResult.PASS;
        });
        WorldRender.register(SecretWaypoints::render);
        dev.cleansky.render.WorldText.register(SecretWaypoints::labels);
    }

    private static boolean active() {
        return (Config.get().secretWaypointsEnabled || Config.get().routes) && ScoreboardUtil.inDungeon() && !DungeonState.inBoss();
    }

    private static void reset() {
        consumed.clear();
        scanned.clear();
        visible = List.of();
        scanTick = 0;
        level = null;
        wasInDungeon = false;
    }

    // ---- data -----------------------------------------------------------------------------

    private static Reader resource(String path) {
        InputStream in = SecretWaypoints.class.getResourceAsStream(path);
        if (in == null) {
            throw new IllegalStateException("Missing built-in resource " + path);
        }
        return new InputStreamReader(in, StandardCharsets.UTF_8);
    }

    private static void load() {
        if (pack != null) {
            return;
        }
        Map<String, List<Waypoint>> rooms = new HashMap<>();
        try (Reader r = resource("/assets/cleansky/dungeons/secret-waypoints.json")) {
            for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(r).getAsJsonObject().entrySet()) {
                List<Waypoint> list = new ArrayList<>();
                for (JsonElement el : e.getValue().getAsJsonArray()) {
                    JsonObject o = el.getAsJsonObject();
                    JsonObject pos = o.has("blockPos") ? o.getAsJsonObject("blockPos") : o;
                    JsonObject b = o.getAsJsonObject("aabb");
                    AABB bounds = new AABB(b.get("minX").getAsDouble(), b.get("minY").getAsDouble(),
                            b.get("minZ").getAsDouble(), b.get("maxX").getAsDouble(), b.get("maxY").getAsDouble(),
                            b.get("maxZ").getAsDouble());
                    Type type = o.has("type") ? Type.valueOf(o.get("type").getAsString())
                            : (o.has("secret") && o.get("secret").getAsBoolean() ? Type.SECRET : Type.NONE);
                    list.add(new Waypoint(new Position(pos.get("x").getAsInt(), pos.get("y").getAsInt(),
                            pos.get("z").getAsInt()), palette(o.get("color").getAsString()),
                            o.get("filled").getAsBoolean(), bounds, type));
                }
                rooms.put(e.getKey(), List.copyOf(list));
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Broken built-in secret waypoint pack", ex);
        }
        Map<Integer, RoomData> cores = new HashMap<>();
        try (Reader r = resource("/assets/cleansky/dungeons/secret-room-cores.json")) {
            JsonArray arr = JsonParser.parseReader(r).getAsJsonArray();
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                RoomData data = new RoomData(o.get("name").getAsString(), o.get("shape").getAsString());
                for (JsonElement c : o.getAsJsonArray("cores")) {
                    cores.put(c.getAsInt(), data);
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Broken built-in room core list", ex);
        }
        byCore = cores;
        pack = rooms;
    }

    private static Palette palette(String source) {
        return switch (source.toUpperCase()) {
            case "#00FF00FF" -> Palette.GREEN;
            case "#0011FFFF" -> Palette.BLUE;
            case "#00F7FFFF" -> Palette.CYAN;
            case "#AA00AAFF" -> Palette.PURPLE;
            default -> throw new IllegalArgumentException("Unknown waypoint colour " + source);
        };
    }

    private static String configColor(Palette p) {
        Config c = Config.get();
        return switch (p) {
            case GREEN -> c.secretWaypointGreenColor;
            case BLUE -> c.secretWaypointBlueColor;
            case CYAN -> c.secretWaypointCyanColor;
            case PURPLE -> c.secretWaypointPurpleColor;
        };
    }

    // ---- rooms ----------------------------------------------------------------------------

    private static void scan(ClientLevel world) {
        for (int z = 0; z < 6; z++) {
            for (int x = 0; x < 6; x++) {
                Tile tile = new Tile(x, z);
                if (scanned.containsKey(tile)) {
                    continue;
                }
                int wx = x * 32 - 185;
                int wz = z * 32 - 185;
                if (!world.hasChunk(wx >> 4, wz >> 4)) {
                    continue;
                }
                int[] core = SecretRoomGeometry.roomCore(y -> coreBlock(world, wx, y, wz));
                RoomData data = byCore.get(core[0]);
                if (data != null) {
                    scanned.put(tile, new Scanned(data, core[1]));
                }
            }
        }
    }

    private static CoreBlock coreBlock(ClientLevel world, int x, int y, int z) {
        BlockState state = world.getBlockState(new BlockPos(x, y, z));
        Block block = state.getBlock();
        return new CoreBlock(block.toString(), state.isAir(), block == Blocks.GOLD_BLOCK, block == Blocks.BEDROCK,
                block == Blocks.OAK_PLANKS || block == Blocks.TRAPPED_CHEST || block == Blocks.CHEST);
    }

    /** The room you stand in and how it is turned, for own routes. */
    public record RoomView(String name, Transform transform) {
        public BlockPos world(BlockPos p) {
            Position w = transform.world(new Position(p.getX(), p.getY(), p.getZ()));
            return new BlockPos(w.x(), w.y(), w.z());
        }

        public BlockPos relative(BlockPos p) {
            Position r = transform.relative(new Position(p.getX(), p.getY(), p.getZ()));
            return new BlockPos(r.x(), r.y(), r.z());
        }
    }

    public static RoomView room() {
        Room r = current();
        return r == null ? null : new RoomView(r.name(), r.transform());
    }

    private static Room current() {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.player == null || mc.level == null) {
            return null;
        }
        Tile tile = new Tile((int) Math.floor((mc.player.getX() + 200) / 32), (int) Math.floor((mc.player.getZ() + 200) / 32));
        Scanned found = scanned.get(tile);
        if (found == null) {
            return null;
        }
        List<Tile> tiles = new ArrayList<>();
        scanned.forEach((t, s) -> {
            if (s.data().name().equals(found.data().name())) {
                tiles.add(t);
            }
        });
        ClientLevel world = mc.level;
        Transform transform = SecretRoomGeometry.resolve(found.data().shape(), tiles, found.height(),
                p -> world.hasChunk(p.x() >> 4, p.z() >> 4)
                        && world.getBlockState(new BlockPos(p.x(), p.y(), p.z())).getBlock() == Blocks.DYED_TERRACOTTA.blue());
        return transform == null ? null : new Room(found.data().name(), transform);
    }

    private static void refresh() {
        Room room = Config.get().secretWaypointsEnabled ? current() : null;
        if (room == null) {
            visible = List.of();
            return;
        }
        List<Waypoint> all = pack.getOrDefault(room.name(), List.of());
        Set<Integer> done = consumed.getOrDefault(room.name(), Set.of());
        List<Visible> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            if (!done.contains(i)) {
                out.add(new Visible(all.get(i), room.transform().world(all.get(i).position())));
            }
        }
        visible = List.copyOf(out);
    }

    // ---- collecting ------------------------------------------------------------------------

    /** Ticks off the nearest not-yet-collected SECRET waypoint within the threshold. */
    private static void secret(BlockPos pos, int squaredThreshold) {
        Room room = current();
        if (room == null) {
            return;
        }
        Position rel = room.transform().relative(new Position(pos.getX(), pos.getY(), pos.getZ()));
        List<Waypoint> all = pack.getOrDefault(room.name(), List.of());
        Set<Integer> done = consumed.getOrDefault(room.name(), Set.of());
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < all.size(); i++) {
            Waypoint w = all.get(i);
            double d = w.position().distanceSquared(rel);
            if (!done.contains(i) && w.type() == Type.SECRET && d <= squaredThreshold && d < bestDist) {
                best = i;
                bestDist = d;
            }
        }
        if (best >= 0) {
            consumed.computeIfAbsent(room.name(), k -> new LinkedHashSet<>()).add(best);
            refresh();
        }
    }

    private static void onItemRemoved(ItemEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.player == null) {
            return;
        }
        String name = entity.getItem().getHoverName().getString();
        if (isSecretDrop(name) && entity.distanceTo(mc.player) <= 6.0F) {
            secret(entity.blockPosition(), 3);
        }
    }

    /** Called from ClientPacketListenerMixin (read-only): bat hurt/death at volume 0.1 marks a bat secret. */
    public static void onSound(ClientboundSoundPacket packet) {
        if (!active() || packet.getVolume() != 0.1F) {
            return;
        }
        var sound = packet.getSound().value();
        if (sound == SoundEvents.BAT_HURT || sound == SoundEvents.BAT_DEATH) {
            secret(BlockPos.containing(packet.getX(), packet.getY(), packet.getZ()), 5);
        }
    }

    private static void onUseBlock(net.minecraft.world.level.Level world, BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.player == null) {
            return;
        }
        Block block = world.getBlockState(pos).getBlock();
        boolean isSecret;
        if (block == Blocks.CHEST || block == Blocks.TRAPPED_CHEST || block == Blocks.LEVER) {
            isSecret = true;
        } else if (block instanceof SkullBlock) {
            if (mc.player.getEyePosition().distanceToSqr(Vec3.atLowerCornerOf(pos)) > 20.25) {
                return;
            }
            String id = null;
            if (world.getBlockEntity(pos) instanceof SkullBlockEntity skull && skull.getOwnerProfile() != null
                    && skull.getOwnerProfile().partialProfile() != null
                    && skull.getOwnerProfile().partialProfile().id() != null) {
                id = skull.getOwnerProfile().partialProfile().id().toString();
            }
            isSecret = WITHER_ESSENCE_SKULL.equals(id) || REDSTONE_KEY_SKULL.equals(id);
        } else {
            isSecret = false;
        }
        if (isSecret) {
            secret(pos, 0);
        }
    }

    static boolean isSecretDrop(String name) {
        String lower = name.toLowerCase();
        for (String drop : DROPS) {
            if (lower.contains(drop.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    // ---- tick & render ---------------------------------------------------------------------

    private static void tick(Minecraft mc) {
        boolean inDungeon = ScoreboardUtil.inDungeon();
        if (level != mc.level || (wasInDungeon && !inDungeon)) {
            reset();
        }
        level = mc.level;
        wasInDungeon = inDungeon;
        if (!active()) {
            visible = List.of();
            return;
        }
        if (mc.level == null) {
            return;
        }
        load();
        if (scanTick++ % 20 == 0) {
            scan(mc.level);
        }
        refresh();
    }

    private static void render(WorldRender.Frame frame) {
        if (!active()) {
            return;
        }
        boolean throughWalls = Config.get().secretWaypointsThroughWalls;
        for (Visible v : visible) {
            int rgb = EspColor.rgb(configColor(v.waypoint().palette()));
            float r = (rgb >> 16 & 0xFF) / 255F;
            float g = (rgb >> 8 & 0xFF) / 255F;
            float b = (rgb & 0xFF) / 255F;
            boolean filled = v.waypoint().filled();
            AABB box = v.waypoint().bounds().move(v.position().x(), v.position().y(), v.position().z());
            if (Config.get().secretWaypointsClearer) {
                // Own addition: translucent fill + thicker outline + a short beam, easier to spot.
                Esp.box(frame, box, r, g, b, filled ? 0.6F : 0.3F, 1F, throughWalls, 0.06F, true);
                net.minecraft.world.phys.Vec3 c = box.getCenter();
                Esp.line(frame, new net.minecraft.world.phys.Vec3(c.x, box.maxY, c.z),
                        new net.minecraft.world.phys.Vec3(c.x, box.maxY + 6, c.z), r, g, b, 0.8F, 0.08F, throughWalls);
            } else {
                Esp.box(frame, box, r, g, b, filled ? 1F : 0F, filled ? 0F : 1F, throughWalls, 0.03F, true);
            }
        }
    }

    /** Own addition (user request, not in the original): "Chest" / "Item" / "Bat" / "Essence" above each waypoint. */
    private static List<dev.cleansky.render.WorldText.Text> labels() {
        if (!active() || !Config.get().secretWaypointsLabels) {
            return List.of();
        }
        List<dev.cleansky.render.WorldText.Text> out = new java.util.ArrayList<>();
        for (Visible v : visible) {
            String label = switch (v.waypoint().palette()) {
                case GREEN -> "Chest";
                case BLUE -> "Item";
                case CYAN -> "Bat";
                case PURPLE -> "Essence";
            };
            if (v.waypoint().type() == Type.ETHERWARP) {
                label = "Etherwarp";
            }
            AABB box = v.waypoint().bounds().move(v.position().x(), v.position().y(), v.position().z());
            int rgb = EspColor.rgb(configColor(v.waypoint().palette()));
            out.add(dev.cleansky.render.WorldText.timer(label, box.getCenter().x, box.maxY + 0.6, box.getCenter().z,
                    1.0F, 0xFF000000 | rgb));
        }
        return out;
    }
}
