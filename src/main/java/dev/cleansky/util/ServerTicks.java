package dev.cleansky.util;

import net.minecraft.client.Minecraft;

/**
 * Server tick counter from Hypixel's ping packets (one per server tick; read by WaterBoardClockMixin, id
 * only). Timers that count server ticks stay right when the server lags, unlike wall-clock timers.
 */
public final class ServerTicks {
    private static long ticks;
    private static long lastPingAt;

    private ServerTicks() {}

    public static void onPing(int id) {
        if (id != 0 && Minecraft.getInstance().isSameThread()) {
            ticks++;
            lastPingAt = System.currentTimeMillis();
        }
    }

    public static long now() {
        return ticks;
    }

    /** True while pings arrive (Hypixel); otherwise timers fall back to the wall clock. */
    public static boolean available() {
        return System.currentTimeMillis() - lastPingAt < 1_000L;
    }
}
