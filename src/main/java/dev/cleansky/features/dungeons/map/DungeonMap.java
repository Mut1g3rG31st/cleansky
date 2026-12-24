package dev.cleansky.features.dungeons.map;

import dev.cleansky.Config;
import dev.cleansky.render.EspColor;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dungeon Map (port of the core of the reference mod's DungeonMapFeature + DungeonScanner +
 * DungeonMapScanner): scans the dungeon grid in the world (room roofs, merged multi-tile rooms, doors
 * and their type: entrance / wither / blood / normal, opened or not), identifies rooms with the same
 * core hash and rooms.json, and reads the vanilla dungeon map in hotbar slot 9 for explored rooms,
 * room types, checkmarks (white / green / failed / unexplored) and player positions. Drawn as a HUD
 * with the original's colours.
 *
 * <p>Simplifications: drawn with plain rectangles at a fixed, configurable position (X/Y settings
 * instead of the movable overlay); no arrow markers; the map is read from slot 9 every 5 ticks instead of from the
 * map packet.
 *
 * <p>User request, <b>not in the original</b>: "Room names" writes each room's name and its secrets
 * ("found/total", found read from the action bar while you stand in the room) onto the map; the text is dark
 * while the room isn't cleared ("Uncleared room text"), white once it is cleared and green when all its secrets are
 * found (green checkmark), red when failed, grey for rooms nobody has opened yet. "Show all hidden rooms" draws every
 * room scanned in the world, even unexplored ones. Below the map: how many secrets are still needed (from
 * {@code DungeonScore}). "Player heads": you and your living teammates as faces, turned by where they look. Loaded
 * players are at their exact position; the others come from the vanilla map's markers, which the server sends for the
 * whole party (assigned like in the original: by name, otherwise in tab-list order, checked against loaded players).
 * The same map is drawn next to the Spirit Leap menu ({@code LeapOverlay}).
 */
public final class DungeonMap {
    static final class Room {
        String name;
        String type = "unknown";
        int secrets;
        final Set<Integer> tiles = new LinkedHashSet<>();
        boolean seen;
        boolean explored;
        String checkmark = "NONE";
        int found = -1;
    }

    private static final java.util.regex.Pattern ACTION_SECRETS = java.util.regex.Pattern.compile("(\\d+)/(\\d+) Secrets");

    static final class Door {
        final int cx;
        final int cz;
        String type = "NORMAL";
        boolean opened;
        /** Was a Wither/Blood door at some point; stays true after opening. */
        boolean key;
        /** The vanilla map still draws it as a closed Wither door. */
        boolean mapLocked;

        Door(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
        }
    }

    private static final Room[] rooms = new Room[36];
    private static final Map<Integer, Door> doors = new HashMap<>();
    private static final List<int[]> availablePos = new ArrayList<>();
    private static final Set<Integer> unscannedDoors = new LinkedHashSet<>();
    private static ClientLevel world;
    private static int worldChangeCooldown;
    private static int foundEntrance;
    private static int tick;
    // map layout (DungeonMapLayout)
    private static int[] layout; // roomSize, roomGap, offsetX, offsetZ
    private static final List<double[]> markers = new ArrayList<>();
    private static MapId lastMap;

    /** A living teammate on the map; u/v in rooms (0-6), su/sv smoothed for drawing. */
    static final class Mate {
        final String name;
        final String cls;
        net.minecraft.client.multiplayer.PlayerInfo row;
        double u = Double.NaN;
        double v;
        double su;
        double sv;
        float yaw;
        boolean loaded;

        Mate(String name, String cls) {
            this.name = name;
            this.cls = cls;
        }
    }

    /** A head drawn on the map: where it is and whose it is. */
    public record Head(String name, String cls, float x, float y, int size) {}

    private static Map<String, Mate> mates = new java.util.LinkedHashMap<>();
    private static long lastFrame;

    private DungeonMap() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(DungeonMap::onTick);
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) {
                onActionBar(message.getString());
            }
        });
        dev.cleansky.gui.MovableHud.register("dungeon_map", "Dungeon Map", (gw, gh) -> { int s = Math.max(6, (int) Math.round(10 * Config.get().dungeonMapScale / 100.0)) * 6 + 6; return new int[] {Config.get().dungeonMapX - 2, Config.get().dungeonMapY - 2, s, s}; }, (dx, dy) -> { Config.get().dungeonMapX = Math.max(0, Config.get().dungeonMapX + dx); Config.get().dungeonMapY = Math.max(0, Config.get().dungeonMapY + dy); }, (ctx, delta) -> render(ctx));
    }

    /** "3/7 Secrets" in the action bar belongs to the room you're standing in. */
    private static void onActionBar(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !ScoreboardUtil.inDungeon()) {
            return;
        }
        java.util.regex.Matcher m = ACTION_SECRETS.matcher(text.replaceAll("\u00a7.", ""));
        if (!m.find()) {
            return;
        }
        int gx = (int) Math.floor((mc.player.getX() + 200) / 32.0);
        int gz = (int) Math.floor((mc.player.getZ() + 200) / 32.0);
        if (gx < 0 || gx > 5 || gz < 0 || gz > 5) {
            return;
        }
        Room r = rooms[gz * 6 + gx];
        if (r != null) {
            r.found = Math.max(r.found, Integer.parseInt(m.group(1)));
            if (r.secrets <= 0) {
                r.secrets = Integer.parseInt(m.group(2));
            }
        }
    }

    private static int key(int cx, int cz) {
        return cx * 11 + cz;
    }

    private static int wx(int c) {
        return -200 + 15 + 16 * c;
    }

    private static void reset() {
        java.util.Arrays.fill(rooms, null);
        doors.clear();
        availablePos.clear();
        for (int z = 10; z >= 0; z--) {
            for (int x = 10; x >= 0; x--) {
                if (x % 2 == 0 || z % 2 == 0) {
                    availablePos.add(new int[] {x, z});
                }
            }
        }
        unscannedDoors.clear();
        for (int x = 0; x < 11; x++) {
            for (int z = 0; z < 11; z++) {
                if (((x & 1) ^ (z & 1)) == 1) {
                    unscannedDoors.add(key(x, z));
                }
            }
        }
        worldChangeCooldown = 5;
        foundEntrance = 5;
        layout = null;
        markers.clear();
        lastMap = null;
        mates.clear();
    }

    private static int[] floorDims() {
        return switch (ScoreboardUtil.dungeonFloor()) {
            case 0 -> new int[] {4, 4};
            case 1 -> new int[] {4, 5};
            case 2, 3 -> new int[] {5, 5};
            case 4 -> new int[] {6, 5};
            case 5, 6, 7 -> new int[] {6, 6};
            default -> null;
        };
    }

    private static void onTick(Minecraft mc) {
        if (mc.level != world) {
            world = mc.level;
            reset();
        }
        if (!(Config.get().dungeonMapEnabled || Config.get().teamSummary || dev.cleansky.features.dungeons.WitherDoorHighlight.enabled())
                || mc.player == null || world == null || !ScoreboardUtil.inDungeon()) {
            return;
        }
        tick++;
        if (mc.player.tickCount < 60) {
            return;
        }
        if (--worldChangeCooldown < 0 && world.hasChunk((int) mc.player.getX() >> 4, (int) mc.player.getZ() >> 4)) {
            scan();
            checkDoors();
            if (tick % 10 == 0) {
                identifyRooms();
            }
        }
        if (!DungeonState.inBoss()) {
            MapItemSavedData data = mapData(mc);
            if (tick % 5 == 0 && data != null) {
                readMapItem(data);
            }
            updateMates(mc, data);
        }
    }

    // ---- world scan (DungeonScanner.scan) ----

    private static void scan() {
        if (tick % 4 != 0) {
            return;
        }
        foundEntrance--;
        availablePos.removeIf(DungeonMap::scanPos);
    }

    private static boolean scanPos(int[] pos) {
        int cx = pos[0];
        int cz = pos[1];
        int x = wx(cx);
        int z = wx(cz);
        if (!world.hasChunk(x >> 4, z >> 4)) {
            return false;
        }
        int[] dims = floorDims();
        boolean inside = dims != null && cx / 2 < dims[0] && cz / 2 < dims[1];
        int roof = DungeonRooms.roofHeight(world, x, z);
        boolean isDoor = ((cx & 1) ^ (cz & 1)) == 1;
        if (isDoor) {
            if (roof != 0 && roof < 85) {
                doors.putIfAbsent(key(cx, cz), new Door(cx, cz));
                return true;
            }
            // roof 0 = empty column, chunk data may still be coming: retry later (unless outside this floor)
            return roof != 0 || !inside;
        }
        if (roof <= 0) {
            // not scanned yet / chunk still empty: keep the tile and try again later instead of dropping it
            return !inside;
        }
        Room room = new Room();
        DungeonRooms.Info info = DungeonRooms.lookup(world, x, z);
        if (info != null) {
            room.name = info.name();
            room.type = info.type();
            room.secrets = info.secrets();
        }
        boolean entrance = "entrance".equals(room.type);
        if (!entrance && foundEntrance > 0) {
            return false;
        }
        int idx = (cx / 2) + (cz / 2) * 6;
        addRoom(idx, room);
        room = rooms[idx];
        if (entrance) {
            room.explored = true;
            foundEntrance = 0;
        }
        int[][] neighbors = {{0, -2, 0, -1}, {0, 2, 0, 1}, {-2, 0, -1, 0}, {2, 0, 1, 0}};
        for (int[] n : neighbors) {
            int rx = cx + n[0];
            int rz = cz + n[1];
            if (rx < 0 || rx > 10 || rz < 0 || rz > 10) {
                continue;
            }
            int dx = wx(cx + n[2]);
            int dz = wx(cz + n[3]);
            if (entrance) {
                if (!world.getBlockState(new BlockPos(dx, roof, dz)).isAir() && !world.getBlockState(new BlockPos(dx, 76, dz)).isAir()) {
                    Door d = new Door(cx + n[2], cz + n[3]);
                    d.type = "ENTRANCE";
                    doors.put(key(d.cx, d.cz), d);
                }
                continue;
            }
            int neighborRoof = DungeonRooms.roofHeight(world, dx, dz);
            if (Math.abs(neighborRoof - roof) <= 4) {
                int nidx = (rx / 2) + (rz / 2) * 6;
                Room nroom = rooms[nidx];
                if (nroom == null) {
                    room.tiles.add(nidx);
                    rooms[nidx] = room;
                } else if (!"entrance".equals(nroom.type) && nroom != room) {
                    merge(nroom, room);
                }
            }
        }
        return true;
    }

    private static void addRoom(int idx, Room room) {
        Room existing = rooms[idx];
        if (existing != null) {
            if (room.name == null) {
                merge(existing, room);
            } else {
                merge(room, existing);
            }
            return;
        }
        room.tiles.add(idx);
        rooms[idx] = room;
    }

    /** Merges b into a (DungeonScanner.mergeRooms); the entrance is never merged. */
    private static void merge(Room a, Room b) {
        if (a == b || "entrance".equals(a.type) || "entrance".equals(b.type)) {
            return;
        }
        for (int t : b.tiles) {
            a.tiles.add(t);
            rooms[t] = a;
        }
        if (a.name == null && b.name != null) {
            a.name = b.name;
            a.type = b.type;
            a.secrets = b.secrets;
        }
        a.seen |= b.seen;
        a.explored |= b.explored;
        if ("NONE".equals(a.checkmark)) {
            a.checkmark = b.checkmark;
        }
    }

    private static void identifyRooms() {
        for (Room r : rooms) {
            if (r == null || r.name != null) {
                continue;
            }
            for (int t : r.tiles) {
                int x = wx((t % 6) * 2);
                int z = wx((t / 6) * 2);
                if (!world.hasChunk(x >> 4, z >> 4)) {
                    continue;
                }
                DungeonRooms.Info info = DungeonRooms.lookup(world, x, z);
                if (info != null) {
                    r.name = info.name();
                    if ("unknown".equals(r.type) || "normal".equals(r.type)) {
                        r.type = info.type();
                    }
                    r.secrets = info.secrets();
                    break;
                }
            }
        }
    }

    /** DungeonDoor.check: block at y 69 decides opened state and type. */
    private static void checkDoors() {
        for (Door d : doors.values()) {
            if (d.opened) {
                continue;
            }
            int x = wx(d.cx);
            int z = wx(d.cz);
            if (!world.hasChunk(x >> 4, z >> 4)) {
                continue;
            }
            BlockState s = world.getBlockState(new BlockPos(x, 69, z));
            d.opened = s.isAir() || s.getBlock() == Blocks.BARRIER;
            var b = s.getBlock();
            if (b == Blocks.INFESTED_COBBLESTONE || b == Blocks.INFESTED_CHISELED_STONE_BRICKS || b == Blocks.INFESTED_CRACKED_STONE_BRICKS
                    || b == Blocks.INFESTED_DEEPSLATE || b == Blocks.INFESTED_MOSSY_STONE_BRICKS || b == Blocks.INFESTED_STONE
                    || b == Blocks.INFESTED_STONE_BRICKS) {
                d.type = "ENTRANCE";
            } else if (b == Blocks.COAL_BLOCK) {
                d.type = "WITHER";
                d.key = true;
            } else if (b == Blocks.DYED_TERRACOTTA.red()) {
                d.type = "BLOOD";
                d.key = true;
            } else if (!d.opened) {
                d.type = "NORMAL";
            }
        }
    }

    // ---- vanilla map (DungeonMapScanner) ----

    /** The dungeon map from hotbar slot 9 (the last one seen while the slot shows something else, e.g. arrows). */
    private static MapItemSavedData mapData(Minecraft mc) {
        MapId id = mc.player.getInventory().getItem(8).get(DataComponents.MAP_ID);
        if (id != null && (id.id() & 1000) == 0) {
            lastMap = id;
        }
        return lastMap == null ? null : mc.level.getMapData(lastMap);
    }

    private static void readMapItem(MapItemSavedData data) {
        int[] dims = floorDims();
        if (dims == null) {
            return;
        }
        byte[] colors = data.colors.clone();
        if (layout == null) {
            layout = detectLayout(colors, dims);
            if (layout == null) {
                return;
            }
        }
        updateRoomsAndDoors(colors);
    }

    private record Icon(double u, double v, float yaw, String name) {
        double distance(double pu, double pv) {
            return Math.hypot(u - pu, v - pv);
        }
    }

    /** Positions of all living teammates (DungeonMapScanner.updatePlayerIcons). */
    private static void updateMates(Minecraft mc, MapItemSavedData data) {
        double selfU = (mc.player.getX() + 200) / 32.0;
        double selfV = (mc.player.getZ() + 200) / 32.0;
        List<Icon> icons = new ArrayList<>();
        if (data != null && layout != null) {
            for (MapDecoration d : data.getDecorations()) {
                if (d.type().equals(MapDecorationTypes.PLAYER) || d.type().equals(MapDecorationTypes.PLAYER_OFF_MAP)
                        || d.type().equals(MapDecorationTypes.PLAYER_OFF_LIMITS)) {
                    double px = (d.x() + 128) / 2.0;
                    double pz = (d.y() + 128) / 2.0;
                    icons.add(new Icon((px - layout[2]) / layout[1], (pz - layout[3]) / layout[1], d.rot() * 22.5f,
                            d.name().map(n -> n.getString().replaceAll("\u00a7.", "").trim()).orElse("")));
                }
            }
        }
        markers.clear();
        for (Icon i : icons) {
            markers.add(new double[] {i.u, i.v});
        }

        String me = mc.player.getGameProfile().name();
        Map<String, Mate> next = new java.util.LinkedHashMap<>();
        for (var row : dev.cleansky.features.dungeons.LeapOverlay.party()) {
            if (row.name().equalsIgnoreCase(me) || row.cls().equals("DEAD")) {
                continue;
            }
            Mate old = mates.get(row.name());
            Mate m = old != null && old.cls.equals(row.cls()) ? old : new Mate(row.name(), row.cls());
            if (old != null && old != m) {
                m.u = old.u;
                m.v = old.v;
                m.su = old.su;
                m.sv = old.sv;
                m.yaw = old.yaw;
            }
            m.row = row.info();
            m.loaded = false;
            next.put(row.name(), m);
        }
        mates = next;
        List<Mate> others = new ArrayList<>(next.values());
        for (var p : mc.level.players()) {
            Mate m = p == mc.player ? null : next.get(p.getGameProfile().name());
            if (m != null) {
                m.loaded = true;
                m.yaw = p.getYRot();
                place(m, (p.getX() + 200) / 32.0, (p.getZ() + 200) / 32.0);
            }
        }
        if (icons.isEmpty() || others.isEmpty()) {
            return;
        }
        if (icons.size() > others.size()) {
            icons.remove(icons.stream().min(java.util.Comparator.comparingDouble(i -> i.distance(selfU, selfV))).orElseThrow());
        }
        List<Mate> open = new ArrayList<>(others);
        for (Mate m : others) {
            Icon named = icons.stream().filter(i -> i.name.equalsIgnoreCase(m.name)).findFirst().orElse(null);
            if (named != null) {
                assign(m, named);
                icons.remove(named);
                open.remove(m);
            }
        }
        // Without names the markers come in tab-list order; trust that only if it fits every player we can see.
        boolean inOrder = icons.size() == open.size();
        for (int i = 0; inOrder && i < open.size(); i++) {
            Mate m = open.get(i);
            inOrder = !m.loaded || icons.get(i).distance(m.u, m.v) < 0.6;
        }
        if (!inOrder) {
            take(open, icons, 0.6, true);
            take(open, icons, 0.4, false);
        }
        for (int i = 0; i < Math.min(open.size(), icons.size()); i++) {
            assign(open.get(i), icons.get(i));
        }
    }

    /** Gives each (loaded) mate the nearest marker within {@code max} rooms of their last position. */
    private static void take(List<Mate> open, List<Icon> icons, double max, boolean loadedOnly) {
        for (Mate m : List.copyOf(open)) {
            if (loadedOnly && !m.loaded || Double.isNaN(m.u)) {
                continue;
            }
            Icon best = icons.stream().min(java.util.Comparator.comparingDouble(i -> i.distance(m.u, m.v))).orElse(null);
            if (best != null && best.distance(m.u, m.v) < max) {
                assign(m, best);
                icons.remove(best);
                open.remove(m);
            }
        }
        if (loadedOnly) {
            open.removeIf(m -> m.loaded);
        }
    }

    private static void assign(Mate m, Icon i) {
        if (!m.loaded) {
            m.yaw = i.yaw;
            place(m, i.u, i.v);
        }
    }

    private static void place(Mate m, double u, double v) {
        if (Double.isNaN(m.u) || Math.hypot(u - m.su, v - m.sv) > 1.5) {
            m.su = u;
            m.sv = v;
        }
        m.u = u;
        m.v = v;
    }

    /** Grid position {cx, cz} of the unopened Blood door, if the map knows it. */
    public static int[] bloodDoor() {
        for (Door d : doors.values()) {
            if ("BLOOD".equals(d.type) && !d.opened) {
                return new int[] {d.cx, d.cz};
            }
        }
        return null;
    }

    /** A door that needs or needed a key, at grid position cx/cz; guess = one of several doors of the Fairy room. */
    public record KeyDoor(int cx, int cz, boolean blood, boolean fairy, boolean opened, boolean guess) {}

    /**
     * Every Wither, Fairy and Blood door known so far, opened ones included. The Fairy door's block can already be air
     * while it's still closed (the original works around the same thing), so the vanilla map's colour decides there. If a
     * door was opened before you ever saw it, the doors of the Fairy and Blood room are found through the room itself.
     */
    public static List<KeyDoor> keyDoors() {
        List<KeyDoor> out = new ArrayList<>();
        boolean fairyKnown = doors.values().stream().anyMatch(d -> d.key && nextTo(d, "fairy"));
        for (Door d : doors.values()) {
            boolean blood = "BLOOD".equals(d.type) || nextTo(d, "blood");
            boolean fairy = nextTo(d, "fairy");
            if ("ENTRANCE".equals(d.type) || !(d.key || blood || fairy && !fairyKnown)) {
                continue;
            }
            out.add(new KeyDoor(d.cx, d.cz, blood, fairy, d.opened && !d.mapLocked, !d.key && !blood));
        }
        return out;
    }

    private static boolean nextTo(Door d, String type) {
        boolean ew = (d.cx & 1) == 1;
        Room a = rooms[(ew ? d.cx - 1 : d.cx) / 2 + (ew ? d.cz : d.cz - 1) / 2 * 6];
        Room b = rooms[(ew ? d.cx + 1 : d.cx) / 2 + (ew ? d.cz : d.cz + 1) / 2 * 6];
        return a != null && type.equals(a.type) || b != null && type.equals(b.type);
    }

    private static int[] detectLayout(byte[] colors, int[] dims) {
        if (colors.length < 16384) {
            return null;
        }
        int entranceIndex = 0;
        int candidate = 0;
        while (entranceIndex < colors.length && colors[entranceIndex] != 30) {
            candidate++;
            entranceIndex = ((candidate & 7) << 4) + (candidate >> 3 << 11);
        }
        if (entranceIndex < 0 || entranceIndex >= colors.length) {
            return null;
        }
        int left = entranceIndex;
        int right = entranceIndex;
        while (left % 128 > 0 && colors[left - 1] == 30) {
            left--;
        }
        while ((right + 1) % 128 > 0 && right + 1 < colors.length && colors[right + 1] == 30) {
            right++;
        }
        int top = entranceIndex;
        int bottom = entranceIndex;
        while (top >= 128 && colors[top - 128] == 30) {
            top -= 128;
        }
        while (bottom + 128 < colors.length && colors[bottom + 128] == 30) {
            bottom += 128;
        }
        int leftX = left & 127;
        int rightX = right & 127;
        int topZ = top >> 7;
        int bottomZ = bottom >> 7;
        int roomSize = rightX - leftX + 1;
        if (roomSize < 6 || roomSize != bottomZ - topZ + 1) {
            return null;
        }
        int roomGap = roomSize + 4;
        int offsetX = leftX % roomGap;
        int offsetZ = topZ % roomGap;
        int mapWidth = roomGap * (dims[0] - 1) + roomSize;
        int mapHeight = roomGap * (dims[1] - 1) + roomSize;
        if (128 - mapWidth >= roomGap * 2) {
            offsetX += roomGap;
        }
        if (128 - mapHeight >= roomGap * 2) {
            offsetZ += roomGap;
        }
        return new int[] {roomSize, roomGap, offsetX, offsetZ};
    }

    private static byte at(byte[] c, int x, int z) {
        int i = x + z * 128;
        return i >= 0 && i < c.length ? c[i] : 0;
    }

    private static String roomType(byte color, String previous) {
        return switch (color) {
            case 30 -> "entrance";
            case 18 -> "blood";
            case 85 -> previous;
            case 74 -> "yellow";
            case 82 -> "fairy";
            case 63 -> "rare".equals(previous) ? "rare" : "normal";
            case 66 -> "puzzle";
            case 62 -> "trap";
            default -> "unknown";
        };
    }

    private static String checkmark(byte roomColor, byte centerColor, String previous) {
        if (roomColor == centerColor) {
            return "NONE";
        }
        return switch (centerColor) {
            case 34 -> "WHITE";
            case 30 -> "GREEN";
            case 18 -> "FAILED";
            case 119 -> "NONE".equals(previous) ? previous : "UNEXPLORED";
            default -> "NONE";
        };
    }

    private static boolean cleared(Room r) {
        return "WHITE".equals(r.checkmark) || "GREEN".equals(r.checkmark);
    }

    private static Room roomAt(double u, double v) {
        return u >= 0 && u < 6 && v >= 0 && v < 6 ? rooms[(int) v * 6 + (int) u] : null;
    }

    /** Names of the living players (you included) in this room. */
    private static List<String> inside(Room room) {
        List<String> out = new ArrayList<>();
        positions().forEach((name, r) -> {
            if (r == room) {
                out.add(name);
            }
        });
        return out;
    }

    private static Map<String, Room> positions() {
        Map<String, Room> out = new HashMap<>();
        var me = Minecraft.getInstance().player;
        if (me != null && dev.cleansky.features.dungeons.LeapOverlay.party().stream()
                .noneMatch(p -> p.cls().equals("DEAD") && p.name().equalsIgnoreCase(me.getGameProfile().name()))) {
            out.put(me.getGameProfile().name(), roomAt((me.getX() + 200) / 32.0, (me.getZ() + 200) / 32.0));
        }
        for (Mate m : mates.values()) {
            if (!Double.isNaN(m.u)) {
                out.put(m.name, roomAt(m.u, m.v));
            }
        }
        out.values().removeIf(java.util.Objects::isNull);
        return out;
    }

    /** Living players in a room that has secrets and no green checkmark yet, for TeamSummary's estimate. */
    public static List<String> playersWhereSecretsLeft() {
        List<String> out = new ArrayList<>();
        if (!DungeonState.inBoss()) {
            positions().forEach((name, r) -> {
                if (r.secrets > 0 && !"GREEN".equals(r.checkmark)) {
                    out.add(name);
                }
            });
        }
        return out;
    }

    private static void updateRoomsAndDoors(byte[] colors) {
        if (colors[0] != 0) {
            return;
        }
        int size = layout[0];
        int gap = layout[1];
        Set<Room> visited = new java.util.HashSet<>();
        for (int idx = 0; idx < 36; idx++) {
            int gx = idx % 6;
            int gz = idx / 6;
            int roomX = layout[2] + gx * gap;
            int roomZ = layout[3] + gz * gap;
            byte roomColor = at(colors, roomX, roomZ);
            byte centerColor = at(colors, roomX + size / 2 - 1, roomZ + size / 2 + 1);
            Room existing = rooms[idx];
            if (roomColor == 0 || (existing != null && !visited.add(existing))) {
                continue;
            }
            Room room = existing;
            if (room == null) {
                room = new Room();
                room.tiles.add(idx);
                rooms[idx] = room;
                visited.add(room);
            }
            room.seen = true;
            room.explored |= roomColor != 85;
            room.type = roomType(roomColor, room.type);
            if (!"GREEN".equals(room.checkmark)) {
                boolean before = cleared(room);
                room.checkmark = checkmark(roomColor, centerColor, room.checkmark);
                if (!before && cleared(room) && !"entrance".equals(room.type) && !"fairy".equals(room.type)) {
                    dev.cleansky.features.dungeons.TeamSummary.roomCleared(inside(room));
                }
            }
        }
        Iterator<Integer> it = unscannedDoors.iterator();
        while (it.hasNext()) {
            int k = it.next();
            int cx = k / 11;
            int cz = k % 11;
            int jointX = layout[2] + cx / 2 * gap + (cx & 1) * size;
            int jointZ = layout[3] + cz / 2 * gap + (cz & 1) * size;
            int doorX = jointX + (cz & 1) * size / 2;
            int doorZ = jointZ + (cx & 1) * size / 2;
            byte jointColor = at(colors, jointX, jointZ);
            byte doorColor = at(colors, doorX, doorZ);
            if (doorColor == 0) {
                continue;
            }
            if (jointColor == doorColor) {
                doors.remove(k);
                int ax = (cx & 1) == 1 ? cx - 1 : cx;
                int az = (cx & 1) == 1 ? cz : cz - 1;
                int bx = (cx & 1) == 1 ? cx + 1 : cx;
                int bz = (cx & 1) == 1 ? cz : cz + 1;
                int ia = ax / 2 + az / 2 * 6;
                int ib = bx / 2 + bz / 2 * 6;
                Room ra = rooms[ia];
                Room rb = rooms[ib];
                if (ra != null && rb != null) {
                    if (ia < ib) {
                        merge(ra, rb);
                    } else {
                        merge(rb, ra);
                    }
                    it.remove();
                } else if (ra != null || rb != null) {
                    Room r = ra != null ? ra : rb;
                    int t = ra != null ? ib : ia;
                    r.tiles.add(t);
                    rooms[t] = r;
                    it.remove();
                }
            } else {
                Door d = doors.computeIfAbsent(k, kk -> new Door(cx, cz));
                if (doorColor == 119) {
                    d.type = "WITHER";
                    d.opened = false;
                    d.key = true;
                    d.mapLocked = true;
                } else if (doorColor == 18) {
                    d.type = "BLOOD";
                    d.opened = false;
                    d.key = true;
                    it.remove();
                } else {
                    d.type = "NORMAL";
                    d.opened = true;
                    d.mapLocked = false;
                    it.remove();
                }
            }
        }
    }

    // ---- rendering ----

    private static int roomColor(String type) {
        return switch (type) {
            case "entrance" -> 0x007B00;
            case "normal" -> 0x72431B;
            case "fairy" -> 0xEF7EA3;
            case "blood" -> 0xFF0000;
            case "puzzle" -> 0xB04BD5;
            case "trap" -> 0xD57E32;
            case "yellow" -> 0xE2E232;
            case "rare" -> 0x00431B;
            default -> 0x404040;
        };
    }

    private static int darken(int rgb, double f) {
        int r = (int) (((rgb >> 16) & 255) * f + 0.5);
        int g = (int) (((rgb >> 8) & 255) * f + 0.5);
        int b = (int) ((rgb & 255) * f + 0.5);
        return (r << 16) | (g << 8) | b;
    }

    private static boolean visible(Room r) {
        return r != null && (r.seen || r.explored || Config.get().dungeonMapRenderHiddenRooms || Config.get().dungeonMapShowAllRooms);
    }

    private static int color(Room r) {
        int c = roomColor(r.type);
        return 0xFF000000 | (r.explored ? c : darken(c, Math.max(30, Math.min(100, Config.get().dungeonMapHiddenBrightness)) / 100.0));
    }

    private static void render(GuiGraphicsExtractor g) {
        if (dev.cleansky.features.dungeons.LeapOverlay.mapShown()) {
            return; // the same map is shown next to the leap menu
        }
        int cell = Math.max(6, (int) Math.round(10 * (Config.get().dungeonMapScale / 100.0)));
        draw(g, Config.get().dungeonMapX, Config.get().dungeonMapY, cell, false);
    }

    /** True while there is a map to draw. */
    public static boolean available() {
        return Config.get().dungeonMapEnabled && Minecraft.getInstance().player != null && floorDims() != null
                && ScoreboardUtil.inDungeon() && !DungeonState.inBoss();
    }

    /** Rooms {columns, rows} of this floor's map. */
    public static int[] size() {
        return floorDims();
    }

    /** Draws the map with {@code cell} px per room; returns the teammates' heads on it. {@code leap}: names, no footer. */
    public static List<Head> draw(GuiGraphicsExtractor g, int x0, int y0, int cell, boolean leap) {
        List<Head> drawnHeads = new ArrayList<>();
        if (!available()) {
            return drawnHeads;
        }
        Minecraft mc = Minecraft.getInstance();
        int[] dims = floorDims();
        int roomW = (int) Math.round(cell * 0.8);
        int gapW = cell - roomW;
        int doorW = Math.max(2, (int) Math.round(cell * 0.4));
        int pad = Math.max(1, (int) Math.round(cell * 0.1)) + gapW / 2;
        int border = 2;
        int w = dims[0] * cell - gapW + 2 * pad;
        int h = dims[1] * cell - gapW + 2 * pad;
        int borderColor = 0xFF000000 | (EspColor.rgb(Config.get().dungeonMapBorderColor) & 0xFFFFFF);
        g.fill(x0 - border, y0 - border, x0 + w + border, y0 + h + border, borderColor);
        g.fill(x0, y0, x0 + w, y0 + h, leap ? 0xF0101014 : 0xC0000000);
        int ox = x0 + pad;
        int oy = y0 + pad;
        for (int idx = 0; idx < 36; idx++) {
            Room r = rooms[idx];
            int gx = idx % 6;
            int gz = idx / 6;
            if (!visible(r) || gx >= dims[0] || gz >= dims[1]) {
                continue;
            }
            int rx = ox + gx * cell;
            int rz = oy + gz * cell;
            int c = color(r);
            g.fill(rx, rz, rx + roomW, rz + roomW, c);
            if (gx + 1 < 6 && rooms[idx + 1] == r) {
                g.fill(rx + roomW, rz, rx + cell, rz + roomW, c);
            }
            if (gz + 1 < 6 && idx + 6 < 36 && rooms[idx + 6] == r) {
                g.fill(rx, rz + roomW, rx + roomW, rz + cell, c);
                if (gx + 1 < 6 && rooms[idx + 1] == r && rooms[idx + 7] == r) {
                    g.fill(rx + roomW, rz + roomW, rx + cell, rz + cell, c);
                }
            }
        }
        for (Door d : doors.values()) {
            int ia;
            int ib;
            if ((d.cx & 1) == 1) {
                ia = (d.cx - 1) / 2 + d.cz / 2 * 6;
                ib = (d.cx + 1) / 2 + d.cz / 2 * 6;
            } else {
                ia = d.cx / 2 + (d.cz - 1) / 2 * 6;
                ib = d.cx / 2 + (d.cz + 1) / 2 * 6;
            }
            Room a = ia >= 0 && ia < 36 ? rooms[ia] : null;
            Room b = ib >= 0 && ib < 36 ? rooms[ib] : null;
            if (!visible(a) && !visible(b)) {
                continue;
            }
            int c = switch (d.type) {
                case "ENTRANCE" -> 0xFF007B00;
                case "WITHER" -> 0xFF000000;
                case "BLOOD" -> 0xFFFF0000;
                default -> {
                    Room ref = a != null && a.explored ? a : (b != null ? b : a);
                    yield ref != null ? color(ref) : 0xFF404040;
                }
            };
            if ((d.cx & 1) == 1) {
                int x = ox + (d.cx - 1) / 2 * cell + roomW;
                int z = oy + d.cz / 2 * cell + (roomW - doorW) / 2;
                g.fill(x, z, x + gapW, z + doorW, c);
            } else {
                int x = ox + d.cx / 2 * cell + (roomW - doorW) / 2;
                int z = oy + (d.cz - 1) / 2 * cell + roomW;
                g.fill(x, z, x + doorW, z + gapW, c);
            }
        }
        if (Config.get().dungeonMapRoomNames) {
            drawRoomLabels(g, mc, ox, oy, cell, roomW);
        } else if (Config.get().dungeonMapRenderCheckmark) {
            Set<Room> drawn = new java.util.HashSet<>();
            for (Room r : rooms) {
                if (!visible(r) || !drawn.add(r)) {
                    continue;
                }
                String mark;
                int col;
                switch (r.checkmark) {
                    case "WHITE" -> { mark = "✔"; col = 0xFFFFFFFF; }
                    case "GREEN" -> { mark = "✔"; col = 0xFF55FF55; }
                    case "FAILED" -> { mark = "✖"; col = 0xFFFF5555; }
                    case "UNEXPLORED" -> { mark = "?"; col = 0xFFAAAAAA; }
                    default -> { continue; }
                }
                double cxSum = 0;
                double czSum = 0;
                for (int t : r.tiles) {
                    cxSum += t % 6;
                    czSum += t / 6;
                }
                int mx = ox + (int) Math.round(cxSum / r.tiles.size() * cell + roomW / 2.0);
                int mz = oy + (int) Math.round(czSum / r.tiles.size() * cell + roomW / 2.0);
                g.text(mc.font, mark, mx - mc.font.width(mark) / 2, mz - 4, col);
            }
        }
        double selfU = (mc.player.getX() + 200) / 32.0;
        double selfV = (mc.player.getZ() + 200) / 32.0;
        boolean heads = Config.get().dungeonMapPlayerHeads || leap;
        int headSize = Math.max(6, (int) Math.round(cell * 0.5));
        if (mates.isEmpty()) {
            // no party in the tab list (yet): plain dots for the map's markers
            for (double[] m : markers) {
                if (Math.abs(m[0] - selfU) >= 0.25 || Math.abs(m[1] - selfV) >= 0.25) {
                    dot(g, ox + (float) (m[0] * cell), oy + (float) (m[1] * cell), 0xFFFFFFFF);
                }
            }
        }
        long now = System.nanoTime();
        double follow = 1 - Math.exp(-Math.min(1.0, (now - lastFrame) / 1.0E9) / 0.12);
        lastFrame = now;
        for (Mate m : mates.values()) {
            if (Double.isNaN(m.u)) {
                continue;
            }
            m.su = m.loaded ? m.u : m.su + (m.u - m.su) * follow;
            m.sv = m.loaded ? m.v : m.sv + (m.v - m.sv) * follow;
            if (m.su < -0.2 || m.sv < -0.2 || m.su > dims[0] + 0.2 || m.sv > dims[1] + 0.2) {
                continue;
            }
            float px = ox + (float) (m.su * cell);
            float pz = oy + (float) (m.sv * cell);
            if (heads) {
                int rgb = dev.cleansky.features.dungeons.LeapOverlay.classColor(m.cls);
                drawHead(g, skin(mc, m), px, pz, m.yaw, headSize, leap ? 0xFF000000 | rgb : 0xFF000000);
                drawnHeads.add(new Head(m.name, m.cls, px, pz, headSize));
            } else {
                dot(g, px, pz, 0xFFFFFFFF);
            }
        }
        float sx = ox + (float) (selfU * cell);
        float sz = oy + (float) (selfV * cell);
        var self = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        if (heads && self != null) {
            drawHead(g, self.getSkin(), sx, sz, mc.player.getYRot(), headSize, 0xFF55FF55);
        } else {
            dot(g, sx, sz, 0xFF55FF55);
        }
        if (leap) {
            return drawnHeads;
        }
        if (Config.get().dungeonMapSecretsFooter) {
            String need = dev.cleansky.features.dungeons.DungeonScore.secretsNeededText();
            String footer = need == null ? "\u00a77Secrets needed: \u00a7f?"
                    : need.equals("done") ? "\u00a77Secrets needed: \u00a7a\u2714 enough" : "\u00a77Secrets needed: \u00a7e" + need;
            g.fill(x0 - border, y0 + h + border, x0 + w + border, y0 + h + border + 11, 0xC0000000);
            g.text(mc.font, footer, x0 + w / 2 - mc.font.width(footer) / 2, y0 + h + border + 2, 0xFFFFFFFF);
        }
        return drawnHeads;
    }

    private static void dot(GuiGraphicsExtractor g, float x, float y, int c) {
        g.fill(Math.round(x) - 2, Math.round(y) - 2, Math.round(x) + 2, Math.round(y) + 2, c);
    }

    /** The player's own entry if the server still lists it, otherwise the head of their tab-list row. */
    private static net.minecraft.world.entity.player.PlayerSkin skin(Minecraft mc, Mate m) {
        var own = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(m.name);
        return (own != null ? own : m.row).getSkin();
    }

    /** A player's face, turned by their yaw, with a 1 px frame (green for you). */
    private static void drawHead(GuiGraphicsExtractor g, net.minecraft.world.entity.player.PlayerSkin skin,
                                 float x, float y, float yaw, int size, int frame) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate((float) Math.toRadians(yaw + 180f));
        g.fill(-size / 2 - 1, -size / 2 - 1, size / 2 + 1 + size % 2, size / 2 + 1 + size % 2, frame);
        net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g, skin, -size / 2, -size / 2, size);
        g.pose().popMatrix();
    }

    /** Room name + secrets per room: dark = not cleared, white = cleared, green = all secrets (red = failed, grey = unopened). */
    private static void drawRoomLabels(GuiGraphicsExtractor g, Minecraft mc, int ox, int oy, int cell, int roomW) {
        Set<Room> drawn = new java.util.HashSet<>();
        float s = Math.max(0.4f, Math.min(1f, cell / 30f));
        for (Room r : rooms) {
            if (!visible(r) || !drawn.add(r) || r.tiles.isEmpty()) {
                continue;
            }
            boolean allSecrets = r.checkmark.equals("GREEN") || r.secrets > 0 && r.found >= r.secrets;
            int uncleared = 0xFF000000 | (EspColor.rgb(Config.get().dungeonMapUnclearedColor) & 0xFFFFFF);
            int col = r.checkmark.equals("FAILED") ? 0xFFFF5555
                    : allSecrets ? 0xFF55FF55
                    : r.checkmark.equals("WHITE") ? 0xFFFFFFFF
                    : r.explored ? uncleared : 0xFFAAAAAA;
            boolean cleared = r.checkmark.equals("WHITE") || r.checkmark.equals("GREEN");
            List<String> lines = new ArrayList<>();
            String name = r.name != null ? r.name : switch (r.type) {
                case "entrance" -> "Entrance";
                case "blood" -> "Blood";
                case "fairy" -> "Fairy";
                case "trap" -> "Trap";
                case "puzzle" -> "Puzzle";
                default -> "?";
            };
            int minX = 6;
            int maxX = -1;
            double cxSum = 0;
            double czSum = 0;
            for (int t : r.tiles) {
                cxSum += t % 6;
                czSum += t / 6;
                minX = Math.min(minX, t % 6);
                maxX = Math.max(maxX, t % 6);
            }
            int maxW = (int) (((maxX - minX) * cell + roomW) / s) - 2;
            for (String word : name.split(" ")) {
                if (!lines.isEmpty() && mc.font.width(lines.get(lines.size() - 1) + " " + word) <= maxW) {
                    lines.set(lines.size() - 1, lines.get(lines.size() - 1) + " " + word);
                } else {
                    lines.add(word);
                }
            }
            if (r.secrets > 0) {
                lines.add(Math.max(0, r.found) + "/" + r.secrets + (cleared ? " \u2714" : ""));
            } else if (cleared) {
                lines.add("\u2714");
            }
            float mx = ox + (float) (cxSum / r.tiles.size() * cell + roomW / 2.0);
            float mz = oy + (float) (czSum / r.tiles.size() * cell + roomW / 2.0);
            int lh = mc.font.lineHeight;
            g.pose().pushMatrix();
            g.pose().translate(mx, mz);
            g.pose().scale(s, s);
            int y = -lines.size() * lh / 2;
            for (String line : lines) {
                g.text(mc.font, line, -mc.font.width(line) / 2, y, col, col != uncleared);
                y += lh;
            }
            g.pose().popMatrix();
        }
    }
}
