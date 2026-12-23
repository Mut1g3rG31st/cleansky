package dev.cleansky.util;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.util.Util;

import java.util.Arrays;

/**
 * Real latency. Hypixel writes about 1 ms for everyone into the tab list, so it has to be measured: every two seconds,
 * and only while something shows or uses the ping, the game's own ping request (the packet behind F3 + 3) goes to the
 * server you're on. It holds nothing but a time stamp, which comes back unchanged.
 */
public final class Ping {
    private static final long[] SAMPLES = new long[5];
    private static volatile int count;
    private static long wantedUntil;
    private static long nextRequest;
    private static ClientPacketListener connection;

    private Ping() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.getConnection() != connection) {
                connection = mc.getConnection();
                count = 0;
            }
            long now = Util.getMillis();
            if (connection != null && mc.player != null && now < wantedUntil && now >= nextRequest) {
                nextRequest = now + 2_000;
                connection.send(new ServerboundPingRequestPacket(now));
            }
        });
    }

    /** Median of the last answers in ms, -1 until the first one. Asking for it keeps the measuring going. */
    public static synchronized int ms() {
        wantedUntil = Util.getMillis() + 5_000;
        int n = Math.min(count, SAMPLES.length);
        if (n == 0) {
            return -1;
        }
        long[] s = Arrays.copyOf(SAMPLES, n);
        Arrays.sort(s);
        return (int) s[n / 2];
    }

    /** May run on the network thread, so waiting for the next tick isn't measured. */
    public static synchronized void onPong(long time) {
        long ms = Util.getMillis() - time;
        if (ms >= 0 && ms < 30_000) {
            SAMPLES[count++ % SAMPLES.length] = ms;
        }
    }
}
