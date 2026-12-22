package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Wither Door Highlight: boxes unopened Wither and Blood doors in dungeons - green once your team
 * has a key, red otherwise. Port of the reference mod's WitherDoorHighlight: key counting from the
 * same four chat messages, box x-1..x+2 / y 69..73 / z-1..z+2 around the door, fill 0.2, outline
 * 0.8, thickness 0.05, through walls; mode "first door" (default) or "all doors".
 *
 * <p>Simplification: the original takes its doors from its full dungeon map scanner. CleanSky
 * checks the same fixed door grid itself (components between rooms, world x/z = -185 + 16*c,
 * door block at y 69: coal = Wither, red terracotta = Blood, air/barrier = opened). "First door"
 * prefers a door next to a room you have stood in (the original uses the map's explored rooms).
 *
 * <p>User request, <b>not in the original</b>: "Blood Door ESP" draws the Blood door on its own, whatever the
 * Wither Door settings say: own colour, thicker outline, label with distance, green and with a tracer once the
 * Blood key is there. The door is also taken from the dungeon map while its chunk isn't loaded. Wither and Blood
 * keys are counted separately (the original has one counter for both).
 *
 * <p>User request, <b>not in the original</b>: "Key doors: until walked through" keeps every Wither, Fairy and Blood door
 * marked after it was opened (blue) until you stood on both sides of it. Doors opened before their chunk was loaded and
 * the Fairy door come from the dungeon map ({@code DungeonMap.keyDoors}).
 */
public final class WitherDoorHighlight {
    private static final Pattern KEY_OBTAINED = Pattern.compile(".+ has obtained (Wither|Blood) Key!");
    private static final Pattern KEY_PICKED_UP = Pattern.compile("A (Wither|Blood) Key was picked up!");
    private static final Pattern WITHER_DOOR_OPENED = Pattern.compile(".+ opened a WITHER door!");
    private static final Pattern BLOOD_DOOR_OPENED = Pattern.compile("The BLOOD DOOR has been opened!");

    private record Door(int cx, int cz, int wx, int wz, boolean blood) {}

    private static int keys;
    private static boolean bloodKey;
    private static boolean bloodOpened;
    private static boolean wasInDungeon;
    private static String lastMessage = "";
    private static int lastMessageTick = Integer.MIN_VALUE;
    /** Unopened Wither/Blood doors, in grid scan order. */
    private static final Map<Long, Door> doors = new LinkedHashMap<>();
    /** Every Wither/Blood door seen in this run, opened ones included. */
    private static final Map<Long, Door> seen = new LinkedHashMap<>();
    private static final Set<Long> openedDoors = new HashSet<>();
    private static final Set<Long> visitedRooms = new HashSet<>();
    private static ClientLevel world;
    private static int scanTicks;

    private WitherDoorHighlight() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(WitherDoorHighlight::tick);
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> handleMessage(message.getString()));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> handleMessage(message.getString()));
        WorldRender.register(WitherDoorHighlight::render);
        dev.cleansky.render.WorldText.register(WitherDoorHighlight::labels);
    }

    private static void reset() {
        keys = 0;
        bloodKey = false;
        bloodOpened = false;
        wasInDungeon = false;
        lastMessage = "";
        lastMessageTick = Integer.MIN_VALUE;
        doors.clear();
        seen.clear();
        openedDoors.clear();
        visitedRooms.clear();
    }

    private static void handleMessage(String raw) {
        if (!enabled() || !ScoreboardUtil.inDungeon()) {
            return;
        }
        String message = raw.replaceAll("(?i)\u00a7[0-9A-FK-OR]", "").trim();
        var player = Minecraft.getInstance().player;
        int tick = player != null ? player.tickCount : Integer.MIN_VALUE;
        if (message.equals(lastMessage) && tick == lastMessageTick) {
            return; // same line via CHAT and GAME in one tick
        }
        lastMessage = message;
        lastMessageTick = tick;
        var obtained = KEY_OBTAINED.matcher(message);
        var pickedUp = KEY_PICKED_UP.matcher(message);
        String key = obtained.matches() ? obtained.group(1) : pickedUp.matches() ? pickedUp.group(1) : null;
        if ("Blood".equals(key)) {
            bloodKey = true;
        } else if (key != null) {
            keys++;
        } else if (WITHER_DOOR_OPENED.matcher(message).matches()) {
            keys = Math.max(keys - 1, 0);
        } else if (BLOOD_DOOR_OPENED.matcher(message).matches()) {
            bloodKey = false;
            bloodOpened = true;
            doors.values().removeIf(Door::blood);
        }
    }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    private static void tick(Minecraft mc) {
        boolean inDungeon = ScoreboardUtil.inDungeon();
        if (inDungeon != wasInDungeon || mc.level != world) {
            keys = 0;
            bloodKey = false;
            bloodOpened = false;
            wasInDungeon = inDungeon;
            world = mc.level;
            doors.clear();
            seen.clear();
            openedDoors.clear();
            visitedRooms.clear();
        }
        if (!enabled() || !inDungeon || mc.level == null || mc.player == null) {
            return;
        }
        // room the player stands in (rooms sit on even/even grid components)
        int rx = Math.floorDiv((int) Math.floor(mc.player.getX()) + 200, 32) * 2;
        int rz = Math.floorDiv((int) Math.floor(mc.player.getZ()) + 200, 32) * 2;
        if (rx >= 0 && rx <= 10 && rz >= 0 && rz <= 10 && !dev.cleansky.util.DungeonState.inBoss()) {
            visitedRooms.add(key(rx, rz));
        }
        if (++scanTicks < 10) {
            return;
        }
        scanTicks = 0;
        for (int cx = 0; cx <= 10; cx++) {
            for (int cz = 0; cz <= 10; cz++) {
                if (((cx & 1) ^ (cz & 1)) != 1) {
                    continue; // not a door slot
                }
                long k = key(cx, cz);
                if (openedDoors.contains(k)) {
                    continue;
                }
                int wx = -185 + 16 * cx;
                int wz = -185 + 16 * cz;
                BlockPos pos = new BlockPos(wx, 69, wz);
                if (!mc.level.hasChunkAt(pos)) {
                    continue;
                }
                BlockState state = mc.level.getBlockState(pos);
                Block block = state.getBlock();
                boolean special = block == Blocks.COAL_BLOCK || block == Blocks.DYED_TERRACOTTA.red();
                boolean blood = block != Blocks.COAL_BLOCK;
                if (special && !(blood && bloodOpened)) {
                    doors.putIfAbsent(k, new Door(cx, cz, wx, wz, blood));
                    seen.putIfAbsent(k, doors.get(k));
                } else if (doors.containsKey(k) && (state.isAir() || block == Blocks.BARRIER)) {
                    doors.remove(k);
                    openedDoors.add(k);
                }
            }
        }
    }

    private static boolean nextToVisitedRoom(Door d) {
        if ((d.cx() & 1) == 1) {
            return visitedRooms.contains(key(d.cx() - 1, d.cz())) || visitedRooms.contains(key(d.cx() + 1, d.cz()));
        }
        return visitedRooms.contains(key(d.cx(), d.cz() - 1)) || visitedRooms.contains(key(d.cx(), d.cz() + 1));
    }

    /** A door in the "until walked through" mode. */
    private record Marked(Door door, boolean fairy, boolean opened) {}

    /** You stood in the room cells on both sides (the cells meet right behind the door block). */
    private static boolean passed(int cx, int cz) {
        return (cx & 1) == 1 ? visitedRooms.contains(key(cx - 1, cz)) && visitedRooms.contains(key(cx + 1, cz))
                : visitedRooms.contains(key(cx, cz - 1)) && visitedRooms.contains(key(cx, cz + 1));
    }

    private static List<Marked> marked() {
        Map<Long, Marked> out = new LinkedHashMap<>();
        for (Door d : seen.values()) {
            long k = key(d.cx(), d.cz());
            out.put(k, new Marked(d, false, openedDoors.contains(k) || d.blood() && bloodOpened));
        }
        var mapDoors = dev.cleansky.features.dungeons.map.DungeonMap.keyDoors();
        boolean throughFairy = mapDoors.stream().anyMatch(m -> m.guess() && passed(m.cx(), m.cz()));
        for (var m : mapDoors) {
            if (m.guess() && throughFairy) {
                continue; // it was one of the Fairy room's doors, and you've been through one
            }
            Door d = new Door(m.cx(), m.cz(), -185 + 16 * m.cx(), -185 + 16 * m.cz(), m.blood());
            out.put(key(m.cx(), m.cz()), new Marked(d, m.fairy(), m.blood() ? bloodOpened || m.opened() : m.opened()));
        }
        out.values().removeIf(m -> passed(m.door().cx(), m.door().cz())
                || !(m.door().blood() && Config.get().bloodDoorHighlight || Config.get().witherDoorHighlightEnabled));
        return List.copyOf(out.values());
    }

    private static boolean untilPassed() {
        return Config.get().keyDoorsUntilPassed && enabled() && ScoreboardUtil.inDungeon() && !dev.cleansky.util.DungeonState.inBoss();
    }

    private static int markedColor(Marked m) {
        if (m.opened()) {
            return 0x55AAFF;
        }
        if (m.door().blood()) {
            return bloodKey ? 0x55FF55 : Config.get().bloodDoorHighlight ? dev.cleansky.render.EspColor.rgb(Config.get().bloodDoorColor) : 0xFF0000;
        }
        return keys > 0 ? 0x55FF55 : 0xFF3030;
    }

    private static void renderMarked(WorldRender.Frame frame) {
        for (Marked m : marked()) {
            Door d = m.door();
            int rgb = markedColor(m);
            float r = ((rgb >> 16) & 255) / 255F;
            float g = ((rgb >> 8) & 255) / 255F;
            float b = (rgb & 255) / 255F;
            boolean strong = d.blood() && Config.get().bloodDoorHighlight;
            AABB box = new AABB(d.wx() - 1, 69, d.wz() - 1, d.wx() + 2, 73, d.wz() + 2);
            Esp.box(frame, box, r, g, b, strong ? 0.35F : 0.2F, strong ? 1F : 0.8F, true, strong ? 0.1F : 0.05F, true);
            if (strong && bloodKey && !m.opened() && Config.get().bloodDoorTracer) {
                tracer(frame, box, r, g, b);
            }
        }
    }

    private static void tracer(WorldRender.Frame frame, AABB box, float r, float g, float b) {
        var camera = frame.camera();
        var origin = frame.cameraPos().add(camera.getNearPlane(1.0F).getPointOnPlane(0.0F, 0.0F).normalize().scale(0.25));
        Esp.tracer(frame, origin, box.getCenter(), camera.getFov(), Minecraft.getInstance().getWindow().getHeight(), r, g, b);
    }

    private static List<dev.cleansky.render.WorldText.Text> markedLabels(net.minecraft.client.player.LocalPlayer player) {
        List<dev.cleansky.render.WorldText.Text> out = new java.util.ArrayList<>();
        for (Marked m : marked()) {
            Door d = m.door();
            String name = d.blood() ? Config.get().bloodDoorHighlight ? "BLOOD DOOR" : null : m.fairy() ? "FAIRY DOOR" : null;
            if (name == null) {
                continue;
            }
            boolean hasKey = !m.opened() && (d.blood() ? bloodKey : keys > 0);
            double dist = Math.sqrt(player.distanceToSqr(d.wx() + 0.5, 71, d.wz() + 0.5));
            float scale = (float) Math.max(1.4, dist / 14.0);
            out.add(dev.cleansky.render.WorldText.timer("\u00a7l" + name + (m.opened() ? " \u00a7b\u00a7lOPEN" : hasKey ? " \u00a7a\u00a7lKEY" : "")
                    + " \u00a7f" + (int) dist + "m", d.wx() + 0.5, 74.2, d.wz() + 0.5, scale, 0xFF000000 | markedColor(m)));
        }
        return out;
    }

    public static boolean enabled() {
        return Config.get().witherDoorHighlightEnabled || Config.get().bloodDoorHighlight;
    }

    /** The unopened Blood door: from the world, or from the dungeon map while its chunk isn't loaded; or null. */
    private static Door bloodDoor() {
        if (bloodOpened) {
            return null;
        }
        for (Door d : doors.values()) {
            if (d.blood()) {
                return d;
            }
        }
        int[] c = dev.cleansky.features.dungeons.map.DungeonMap.bloodDoor();
        return c == null || openedDoors.contains(key(c[0], c[1])) ? null
                : new Door(c[0], c[1], -185 + 16 * c[0], -185 + 16 * c[1], true);
    }

    private static boolean showBlood() {
        return Config.get().bloodDoorHighlight && ScoreboardUtil.inDungeon() && !dev.cleansky.util.DungeonState.inBoss();
    }

    private static void render(WorldRender.Frame frame) {
        if (!enabled() || !ScoreboardUtil.inDungeon()) {
            return;
        }
        if (Config.get().keyDoorsUntilPassed) {
            if (untilPassed()) {
                renderMarked(frame);
            }
            return;
        }
        if (showBlood()) {
            Door d = bloodDoor();
            if (d != null) {
                int rgb = bloodKey ? 0x55FF55 : dev.cleansky.render.EspColor.rgb(Config.get().bloodDoorColor);
                float r = ((rgb >> 16) & 255) / 255F;
                float g = ((rgb >> 8) & 255) / 255F;
                float b = (rgb & 255) / 255F;
                AABB box = new AABB(d.wx() - 1, 69, d.wz() - 1, d.wx() + 2, 73, d.wz() + 2);
                Esp.box(frame, box, r, g, b, 0.35F, 1F, true, 0.1F, true);
                if (bloodKey && Config.get().bloodDoorTracer) {
                    tracer(frame, box, r, g, b);
                }
            }
        }
        if (!Config.get().witherDoorHighlightEnabled) {
            return;
        }
        List<Door> candidates = doors.values().stream().filter(d -> !d.blood() || !Config.get().bloodDoorHighlight).toList();
        if (candidates.isEmpty()) {
            return;
        }
        List<Door> show = Config.get().witherDoorHighlightAllDoors ? candidates
                : List.of(candidates.stream().filter(WitherDoorHighlight::nextToVisitedRoom).findFirst().orElse(candidates.get(0)));
        for (Door d : show) {
            boolean hasKey = d.blood() ? bloodKey : keys > 0;
            AABB box = new AABB(d.wx() - 1, 69, d.wz() - 1, d.wx() + 2, 73, d.wz() + 2);
            Esp.box(frame, box, hasKey ? 0F : 1F, hasKey ? 1F : 0F, 0F, 0.2F, 0.8F, true, 0.05F, true);
        }
    }

    private static List<dev.cleansky.render.WorldText.Text> labels() {
        var player = Minecraft.getInstance().player;
        if (Config.get().keyDoorsUntilPassed) {
            return player != null && untilPassed() ? markedLabels(player) : List.of();
        }
        Door d = player == null || !showBlood() ? null : bloodDoor();
        if (d == null) {
            return List.of();
        }
        double dist = Math.sqrt(player.distanceToSqr(d.wx() + 0.5, 71, d.wz() + 0.5));
        int rgb = bloodKey ? 0x55FF55 : dev.cleansky.render.EspColor.rgb(Config.get().bloodDoorColor);
        // grows with the distance so it stays readable from across the dungeon
        float scale = (float) Math.max(1.4, dist / 14.0);
        return List.of(dev.cleansky.render.WorldText.timer("\u00a7lBLOOD DOOR" + (bloodKey ? " \u00a7a\u00a7lKEY" : "") + " \u00a7f" + (int) dist + "m",
                d.wx() + 0.5, 74.2, d.wz() + 0.5, scale, 0xFF000000 | rgb));
    }
}
