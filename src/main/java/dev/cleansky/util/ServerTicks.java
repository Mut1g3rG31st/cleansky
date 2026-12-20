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

    private static final long[] sampleTicks = new long[6];
    private static final long[] sampleTimes = new long[6];
    private static int sampleIndex;
    private static long lastSample;

    /** Server TPS over the last ~5 s (from the ping count), or -1 if no pings arrive. */
    public static double tps() {
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastSample >= 1000) {
            lastSample = nowMs;
            sampleIndex = (sampleIndex + 1) % sampleTicks.length;
            sampleTicks[sampleIndex] = ticks;
            sampleTimes[sampleIndex] = nowMs;
        }
        int oldest = (sampleIndex + 1) % sampleTicks.length;
        if (!available() || sampleTimes[oldest] == 0) {
            return -1;
        }
        double seconds = (sampleTimes[sampleIndex] - sampleTimes[oldest]) / 1000.0;
        return seconds <= 0 ? -1 : Math.min(20, (sampleTicks[sampleIndex] - sampleTicks[oldest]) / seconds);
    }

    public static long now() {
        return ticks;
    }

    /** True while pings arrive (Hypixel); otherwise timers fall back to the wall clock. */
    public static boolean available() {
        return System.currentTimeMillis() - lastPingAt < 1_000L;
    }
}
