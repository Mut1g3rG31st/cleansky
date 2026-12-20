package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import dev.cleansky.util.ServerTicks;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Terracotta spawn timer (user request, <b>not in the original</b>): in the F6/M6 boss (Sadan), a killed
 * Terracotta leaves a flower pot, and a new Terracotta spawns there after a fixed time. When a flower pot
 * appears near you, a countdown is shown above it: 15 s on F6, 12 s on M6, counted in server ticks (stays
 * right when the server lags; wall clock if there are no ping packets). The durations are the commonly
 * used values, not read from Hypixel. Purely visual.
 */
public final class TerracottaTimer {
    private static final int RADIUS = 26;
    private static final Map<BlockPos, Long> timers = new HashMap<>();
    private static Set<BlockPos> lastPots = new HashSet<>();
    private static ClientLevel world;
    private static int tick;

    private TerracottaTimer() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(TerracottaTimer::onTick);
        WorldText.register(TerracottaTimer::texts);
    }

    private static boolean active() {
        return Config.get().terracottaTimer && ScoreboardUtil.inDungeon() && DungeonState.inBoss()
                && ScoreboardUtil.dungeonFloor() == 6;
    }

    private static long nowTicks() {
        return ServerTicks.available() ? ServerTicks.now() : System.currentTimeMillis() / 50;
    }

    private static void onTick(Minecraft mc) {
        if (mc.level != world) {
            world = mc.level;
            timers.clear();
            lastPots = new HashSet<>();
        }
        if (!active() || mc.level == null || mc.player == null || tick++ % 4 != 0) {
            return;
        }
        int seconds = master() ? 12 : 15;
        Set<BlockPos> pots = new HashSet<>();
        BlockPos c = mc.player.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-RADIUS, -6, -RADIUS), c.offset(RADIUS, 6, RADIUS))) {
            if (mc.level.getBlockState(p).is(Blocks.FLOWER_POT)) {
                BlockPos ip = p.immutable();
                pots.add(ip);
                if (!lastPots.contains(ip)) {
                    timers.put(ip, nowTicks() + seconds * 20L);
                }
            }
        }
        timers.keySet().removeIf(p -> !pots.contains(p));
        lastPots = pots;
    }

    private static boolean master() {
        for (String line : ScoreboardUtil.getSidebarLines()) {
            if (line.contains("The Catacombs") && line.contains("(M")) {
                return true;
            }
        }
        return false;
    }

    private static List<WorldText.Text> texts() {
        if (timers.isEmpty() || !active()) {
            return List.of();
        }
        long now = nowTicks();
        List<WorldText.Text> out = new ArrayList<>();
        for (Map.Entry<BlockPos, Long> e : timers.entrySet()) {
            long left = e.getValue() - now;
            if (left < -20) {
                continue;
            }
            double s = Math.max(0, left) / 20.0;
            int color = s > 5 ? 0xFF55FF55 : s > 2 ? 0xFFFFFF55 : 0xFFFF5555;
            BlockPos p = e.getKey();
            out.add(WorldText.timer(String.format(Locale.ROOT, "%.1fs", s), p.getX() + 0.5, p.getY() + 1.5, p.getZ() + 0.5,
                    1.2F, color));
        }
        return out;
    }
}
