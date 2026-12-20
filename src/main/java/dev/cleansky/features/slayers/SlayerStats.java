package dev.cleansky.features.slayers;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Locale;

/**
 * Slayer session stats and kill times (user request, <b>not in the original</b>): counts finished bosses
 * (same rules as the Slayer Counter: your quest complete, or a watched carry boss died), slayer XP, bosses
 * and XP per hour since the first boss of the session, the spawn-to-kill time (last / average / best) and
 * the minibosses that spawned near you. In memory only; {@code /cs slayer session reset} starts over.
 * Kill time of your own boss = "Slay the Boss!" in the sidebar until "SLAYER QUEST COMPLETE!"; of a carry
 * boss = first seen until it died (so it can be a bit shorter than the real fight).
 */
public final class SlayerStats {
    private static long sessionStart;
    private static int bosses;
    private static long xp;
    private static int minibosses;
    private static long lastKillMs = -1;
    private static long bestKillMs = -1;
    private static long killSumMs;
    private static int killCount;

    private SlayerStats() {}

    public static void init() {
        MovableHud.register("slayer_session", "Slayer Session", (gw, gh) -> new int[] {4, 220, 170, 50},
                (ctx, delta) -> render(ctx));
    }

    static void bossFinished(int gainedXp, long killMs) {
        if (sessionStart == 0) {
            sessionStart = System.currentTimeMillis();
        }
        bosses++;
        xp += gainedXp;
        if (killMs > 0 && killMs < 15 * 60_000L) {
            lastKillMs = killMs;
            bestKillMs = bestKillMs < 0 ? killMs : Math.min(bestKillMs, killMs);
            killSumMs += killMs;
            killCount++;
        }
    }

    static void minibossSpawned() {
        if (sessionStart == 0) {
            sessionStart = System.currentTimeMillis();
        }
        minibosses++;
    }

    public static void reset() {
        sessionStart = 0;
        bosses = 0;
        xp = 0;
        minibosses = 0;
        lastKillMs = -1;
        bestKillMs = -1;
        killSumMs = 0;
        killCount = 0;
        Chat.info("\u00a77Slayer session reset.");
    }

    public static void print() {
        if (sessionStart == 0) {
            Chat.info("\u00a77No slayer session yet (starts with the first finished boss).");
            return;
        }
        for (String line : lines()) {
            Chat.info(line);
        }
    }

    private static String[] lines() {
        double hours = Math.max(1.0 / 60, (System.currentTimeMillis() - sessionStart) / 3_600_000.0);
        return new String[] {
                "\u00a76Slayer Session \u00a78(" + time(System.currentTimeMillis() - sessionStart) + ")",
                "\u00a77Bosses: \u00a7f" + bosses + " \u00a78(" + String.format(Locale.ROOT, "%.1f", bosses / hours) + "/h)",
                "\u00a77XP: \u00a7f" + String.format(Locale.ROOT, "%,d", xp) + " \u00a78(" + String.format(Locale.ROOT, "%,d", (long) (xp / hours)) + "/h)",
                "\u00a77Kill: \u00a7f" + (lastKillMs > 0 ? time(lastKillMs) : "-") + " \u00a78avg \u00a7f"
                        + (killCount > 0 ? time(killSumMs / killCount) : "-") + " \u00a78best \u00a7a" + (bestKillMs > 0 ? time(bestKillMs) : "-"),
                "\u00a77Minibosses: \u00a7f" + minibosses};
    }

    private static void render(GuiGraphicsExtractor ctx) {
        if (!Config.get().slayerStatsHud || sessionStart == 0) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        String[] lines = lines();
        int w = 0;
        for (String l : lines) {
            w = Math.max(w, font.width(l));
        }
        w += 8;
        int h = lines.length * (font.lineHeight + 1) + 5;
        ctx.fill(4, 220, 4 + w, 220 + h, 0xA0000000);
        int y = 223;
        for (String l : lines) {
            ctx.text(font, l, 8, y, 0xFFFFFFFF);
            y += font.lineHeight + 1;
        }
    }

    static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? (s / 3600) + "h " + (s % 3600 / 60) + "m" : s >= 60 ? (s / 60) + "m " + (s % 60) + "s" : s + "s";
    }
}
