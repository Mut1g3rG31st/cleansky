package dev.cleansky.features.dungeons;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * Blood room timer (user request, <b>not in the original</b>): starts with The Watcher's first line when
 * the blood room is opened and stops at "You have proven yourself. You may pass." (blood done), then shows
 * how long the blood room took for 10 seconds (and in your own chat).
 */
public final class BloodTimer {
    private static final String WATCHER = "[BOSS] The Watcher:";
    private static final String DONE = "You have proven yourself. You may pass.";
    private static long startedAt;
    private static long doneAt;
    private static ClientLevel world;

    private BloodTimer() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay || !Config.get().bloodTimer) {
                return;
            }
            String text = message.getString().replaceAll("\u00a7.", "").trim();
            if (!text.startsWith(WATCHER)) {
                return;
            }
            long now = System.currentTimeMillis();
            if (startedAt == 0) {
                startedAt = now;
                doneAt = 0;
            }
            if (text.contains(DONE) && doneAt == 0) {
                doneAt = now;
                Chat.info("\u00a7cBlood room done in \u00a7f" + time(doneAt - startedAt));
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != world) {
                world = mc.level;
                startedAt = 0;
                doneAt = 0;
            }
        });
        MovableHud.register("blood_timer", "Blood Timer", (gw, gh) -> new int[] {gw / 2 - 50, 16, 100, 10}, (ctx, delta) -> {
            if (!Config.get().bloodTimer || startedAt == 0) {
                return;
            }
            long now = System.currentTimeMillis();
            if (doneAt > 0 && now - doneAt > 10_000) {
                return;
            }
            String text = doneAt > 0 ? "\u00a7cBlood done: \u00a7a" + time(doneAt - startedAt)
                    : "\u00a7cBlood: \u00a7f" + time(now - startedAt);
            var font = Minecraft.getInstance().font;
            ctx.text(font, text, ctx.guiWidth() / 2 - font.width(text) / 2, 16, 0xFFFFFFFF);
        });
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return (s >= 60 ? s / 60 + "m " : "") + s % 60 + "." + (ms % 1000) / 100 + "s";
    }
}
