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

import java.util.ArrayList;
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
 */
public final class WitherDoorHighlight {
    private static final Pattern KEY_OBTAINED = Pattern.compile(".+ has obtained (?:Wither|Blood) Key!");
    private static final Pattern KEY_PICKED_UP = Pattern.compile("A (?:Wither|Blood) Key was picked up!");
    private static final Pattern WITHER_DOOR_OPENED = Pattern.compile(".+ opened a WITHER door!");
    private static final Pattern BLOOD_DOOR_OPENED = Pattern.compile("The BLOOD DOOR has been opened!");

    private record Door(int cx, int cz, int wx, int wz) {}

    private static int keys;
    private static boolean wasInDungeon;
    private static String lastMessage = "";
    private static int lastMessageTick = Integer.MIN_VALUE;
    /** Unopened Wither/Blood doors, in grid scan order. */
    private static final Map<Long, Door> doors = new LinkedHashMap<>();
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
    }

    private static void reset() {
        keys = 0;
        wasInDungeon = false;
        lastMessage = "";
        lastMessageTick = Integer.MIN_VALUE;
        doors.clear();
        openedDoors.clear();
        visitedRooms.clear();
    }

    private static void handleMessage(String raw) {
        if (!Config.get().witherDoorHighlightEnabled || !ScoreboardUtil.inDungeon()) {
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
        if (KEY_OBTAINED.matcher(message).matches() || KEY_PICKED_UP.matcher(message).matches()) {
            keys++;
        } else if (WITHER_DOOR_OPENED.matcher(message).matches() || BLOOD_DOOR_OPENED.matcher(message).matches()) {
            keys = Math.max(keys - 1, 0);
        }
    }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    private static void tick(Minecraft mc) {
        boolean inDungeon = ScoreboardUtil.inDungeon();
        if (inDungeon != wasInDungeon || mc.level != world) {
            keys = 0;
            wasInDungeon = inDungeon;
            world = mc.level;
            doors.clear();
            openedDoors.clear();
            visitedRooms.clear();
        }
        if (!Config.get().witherDoorHighlightEnabled || !inDungeon || mc.level == null || mc.player == null) {
            return;
        }
        // room the player stands in (rooms sit on even/even grid components)
        int rx = Math.floorDiv((int) Math.floor(mc.player.getX()) + 200, 32) * 2;
        int rz = Math.floorDiv((int) Math.floor(mc.player.getZ()) + 200, 32) * 2;
        if (rx >= 0 && rx <= 10 && rz >= 0 && rz <= 10) {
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
                if (special) {
                    doors.putIfAbsent(k, new Door(cx, cz, wx, wz));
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

    private static void render(WorldRender.Frame frame) {
        if (!Config.get().witherDoorHighlightEnabled || !ScoreboardUtil.inDungeon() || doors.isEmpty()) {
            return;
        }
        boolean hasKey = keys > 0;
        float red = hasKey ? 0F : 1F;
        float green = hasKey ? 1F : 0F;
        List<Door> show = new ArrayList<>();
        if (Config.get().witherDoorHighlightAllDoors) {
            show.addAll(doors.values());
        } else {
            Door first = doors.values().stream().filter(WitherDoorHighlight::nextToVisitedRoom).findFirst()
                    .orElse(doors.values().iterator().next());
            show.add(first);
        }
        for (Door d : show) {
            AABB box = new AABB(d.wx() - 1, 69, d.wz() - 1, d.wx() + 2, 73, d.wz() + 2);
            Esp.box(frame, box, red, green, 0F, 0.2F, 0.8F, true, 0.05F, true);
        }
    }
}
