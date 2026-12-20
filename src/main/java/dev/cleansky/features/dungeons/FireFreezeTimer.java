package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.AlertBanner;
import dev.cleansky.util.ServerTicks;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;

import java.util.Locale;

/**
 * F3/M3 Fire Freeze timer (user request, <b>not in the original</b>): when The Professor says
 * "Oh? You found my Guardians' one weakness?", a 5 second countdown starts; at 0 it shows
 * "FIRE FREEZE NOW!" with a banner and ping. Counted in <b>server ticks</b> (100 ticks) from Hypixel's
 * ping packets, so lag doesn't make it fire too early; wall clock only if there are no pings.
 * The 5 s are the commonly used value. Purely visual.
 */
public final class FireFreezeTimer {
    private static final String TRIGGER = "[BOSS] The Professor: Oh? You found my Guardians' one weakness?";
    private static final int TICKS = 100;
    private static long startTick = -1;
    private static long startMs;
    private static boolean useServerTicks;
    private static boolean alerted;
    private static long doneAt;

    private FireFreezeTimer() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && Config.get().fireFreezeTimer
                    && message.getString().replaceAll("\u00a7.", "").trim().equals(TRIGGER)) {
                useServerTicks = ServerTicks.available();
                startTick = ServerTicks.now();
                startMs = System.currentTimeMillis();
                alerted = false;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (startTick >= 0 && !alerted && ticksLeft() <= 0) {
                alerted = true;
                doneAt = System.currentTimeMillis();
                AlertBanner.show("\u00a7b\u00a7lFIRE FREEZE!", "", 2.0F);
            }
            if (alerted && System.currentTimeMillis() - doneAt > 2_000L) {
                startTick = -1;
            }
        });
        MovableHud.register("fire_freeze", "Fire Freeze", (gw, gh) -> new int[] {gw / 2 - 50, gh / 2 + 46, 100, 10},
                (ctx, delta) -> {
                    if (startTick < 0 || !Config.get().fireFreezeTimer) {
                        return;
                    }
                    Minecraft mc = Minecraft.getInstance();
                    long left = ticksLeft();
                    String text = left > 0
                            ? "\u00a7bFire Freeze: \u00a7f" + String.format(Locale.ROOT, "%.2fs", left / 20.0)
                            : "\u00a7b\u00a7lFIRE FREEZE NOW!";
                    ctx.text(mc.font, text, ctx.guiWidth() / 2 - mc.font.width(text) / 2, ctx.guiHeight() / 2 + 46, 0xFFFFFFFF);
                });
    }

    private static long ticksLeft() {
        long passed = useServerTicks ? ServerTicks.now() - startTick : (System.currentTimeMillis() - startMs) / 50;
        return TICKS - passed;
    }
}
