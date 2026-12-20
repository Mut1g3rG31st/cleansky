package dev.cleansky.features.slayers;

import dev.cleansky.Config;
import dev.cleansky.gui.Theme;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Slayer Spawn Overlay (user request, <b>not in the original</b>): while a Slayer quest runs, shows the
 * boss, a progress bar of the quest XP from the sidebar ("(1,234/2,400) Combat XP") and an estimate when
 * the boss spawns. The estimate is the remaining XP divided by your XP rate over the last 2 minutes, so it
 * only appears after the first kills and is a guess, not a timer from Hypixel. When the sidebar says
 * "Slay the Boss!" it shows that the boss is up and for how long. Read-only: sidebar only, no clicks.
 */
public final class SlayerSpawnOverlay {
    private static final Pattern PROGRESS = Pattern.compile(
            "\\(?\\s*([\\d.,]+[kKmM]?)\\s*/\\s*([\\d.,]+[kKmM]?)\\s*\\)?\\s*(Combat XP|Kills)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BOSS = Pattern.compile(
            "^(Revenant Horror|Tarantula Broodfather|Sven Packmaster|Voidgloom Seraph|Inferno Demonlord|Riftstalker Bloodfiend)"
                    + "\\s+[IVX]+$", Pattern.CASE_INSENSITIVE);
    private static final long RATE_WINDOW_MS = 120_000L;

    private enum State { NONE, PROGRESS, BOSS, SLAIN }

    private record Sample(long time, double xp) {}

    private static final ArrayDeque<Sample> samples = new ArrayDeque<>();
    private static State state = State.NONE;
    private static String boss = "";
    private static String unit = "Combat XP";
    private static double xp;
    private static double needed;
    private static long questStartedAt;
    private static long bossSpawnedAt;
    /** Time the previous boss took from quest start to spawn, shown for comparison. */
    private static long lastSpawnDurationMs = -1;
    private static int tickCounter;

    private SlayerSpawnOverlay() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++tickCounter >= 5) {
                tickCounter = 0;
                update();
            }
        });
        dev.cleansky.gui.MovableHud.register("slayer_spawn", "Slayer Spawn Overlay", (gw, gh) -> new int[] {Config.get().slayerSpawnOverlayX, Config.get().slayerSpawnOverlayY, 160, 43}, (dx, dy) -> { Config.get().slayerSpawnOverlayX = Math.max(0, Config.get().slayerSpawnOverlayX + dx); Config.get().slayerSpawnOverlayY = Math.max(0, Config.get().slayerSpawnOverlayY + dy); }, SlayerSpawnOverlay::render);
    }

    private static void update() {
        if (!(Config.get().slayerSpawnOverlayEnabled || SlayerCounter.active() || SlayerAlerts.wanted())
                || !ScoreboardUtil.inSkyblock()) {
            reset();
            return;
        }
        List<String> lines = ScoreboardUtil.getSidebarLines();
        int quest = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).trim().equalsIgnoreCase("Slayer Quest")) {
                quest = i;
                break;
            }
        }
        if (quest < 0) {
            reset();
            return;
        }
        String newBoss = "";
        State newState = State.NONE;
        long now = System.currentTimeMillis();
        for (int i = quest + 1; i < Math.min(lines.size(), quest + 4); i++) {
            String line = lines.get(i).trim();
            if (BOSS.matcher(line).matches()) {
                newBoss = line;
                continue;
            }
            if (line.equalsIgnoreCase("Slay the Boss!")) {
                newState = State.BOSS;
            } else if (line.equalsIgnoreCase("Boss slain!")) {
                newState = State.SLAIN;
            } else {
                Matcher m = PROGRESS.matcher(line);
                if (m.find()) {
                    double cur = parse(m.group(1));
                    double max = parse(m.group(2));
                    if (max > 0) {
                        newState = State.PROGRESS;
                        if (state != State.PROGRESS || !newBoss.equals(boss) || cur < xp) {
                            // New quest (or a reset): start counting again.
                            samples.clear();
                            questStartedAt = now;
                        }
                        if (samples.isEmpty() || samples.peekLast().xp() != cur) {
                            samples.addLast(new Sample(now, cur));
                        }
                        xp = cur;
                        needed = max;
                        unit = m.group(3).equalsIgnoreCase("Kills") ? "Kills" : "Combat XP";
                    }
                }
            }
        }
        if (newState == State.BOSS && state != State.BOSS) {
            bossSpawnedAt = now;
            SlayerAlerts.ownBossSpawned(newBoss.isEmpty() ? boss : newBoss);
            if (state == State.PROGRESS && questStartedAt > 0) {
                lastSpawnDurationMs = now - questStartedAt;
            }
        }
        while (samples.size() > 2 && now - samples.peekFirst().time() > RATE_WINDOW_MS) {
            samples.pollFirst();
        }
        state = newState;
        if (!newBoss.isEmpty()) {
            boss = newBoss;
        }
    }

    /** How long your own boss has been up (from "Slay the Boss!"), or -1. */
    public static long bossUpMs() {
        return bossSpawnedAt > 0 ? System.currentTimeMillis() - bossSpawnedAt : -1;
    }

    /** Last boss of your own quest from the sidebar, e.g. "Revenant Horror IV", or "". */
    public static String bossName() {
        return boss;
    }

    private static void reset() {
        state = State.NONE;
        samples.clear();
        questStartedAt = 0;
    }

    private static double parse(String s) {
        String t = s.replace(",", "").toLowerCase(Locale.ROOT);
        double factor = 1;
        if (t.endsWith("k")) {
            factor = 1_000;
            t = t.substring(0, t.length() - 1);
        } else if (t.endsWith("m")) {
            factor = 1_000_000;
            t = t.substring(0, t.length() - 1);
        }
        try {
            return Double.parseDouble(t) * factor;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** XP per second over the sample window, or 0 if not known yet. */
    private static double rate() {
        if (samples.size() < 2) {
            return 0;
        }
        Sample first = samples.peekFirst();
        Sample last = samples.peekLast();
        long dt = System.currentTimeMillis() - first.time();
        if (dt < 3_000 || last.xp() <= first.xp()) {
            return 0;
        }
        return (last.xp() - first.xp()) / (dt / 1000.0);
    }

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker delta) {
        Config cfg = Config.get();
        if (!cfg.slayerSpawnOverlayEnabled || state == State.NONE) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        String title = "\u00a7c" + (boss.isEmpty() ? "Slayer Quest" : boss);
        String line2;
        String line3;
        double fraction;
        long now = System.currentTimeMillis();
        switch (state) {
            case BOSS -> {
                fraction = 1;
                line2 = "\u00a74\u00a7lBOSS SPAWNED! \u00a7fSlay the Boss!";
                line3 = "\u00a77Up for \u00a7f" + time(now - bossSpawnedAt)
                        + (lastSpawnDurationMs > 0 ? " \u00a78(spawned after " + time(lastSpawnDurationMs) + ")" : "");
            }
            case SLAIN -> {
                fraction = 1;
                line2 = "\u00a7aBoss slain!";
                line3 = "\u00a77Talk to Maddox or start a new quest.";
            }
            default -> {
                fraction = Math.min(1, xp / needed);
                line2 = "\u00a7f" + num(xp) + "\u00a77/\u00a7f" + num(needed) + " \u00a77" + unit
                        + " \u00a78(" + (int) Math.floor(fraction * 100) + "%)";
                double left = Math.max(0, needed - xp);
                double rate = rate();
                if (rate > 0) {
                    line3 = "\u00a77Spawns in \u00a7e~" + time((long) (left / rate * 1000)) + " \u00a78("
                            + num(left) + " left, " + String.format(Locale.ROOT, "%.1f", rate) + "/s)";
                } else {
                    line3 = "\u00a77Spawns in \u00a78? \u00a77(" + num(left) + " left, kill a few mobs)";
                }
            }
        }
        int w = Math.max(Math.max(font.width(title), font.width(line2)), Math.max(font.width(line3), 120)) + 8;
        int x = Math.max(0, Math.min(cfg.slayerSpawnOverlayX, ctx.guiWidth() - w));
        int y = Math.max(0, Math.min(cfg.slayerSpawnOverlayY, ctx.guiHeight() - 46));
        int h = 3 * (font.lineHeight + 2) + 10;
        ctx.fill(x, y, x + w, y + h, 0xA0000000);
        int ty = y + 3;
        ctx.text(font, title, x + 4, ty, 0xFFFFFFFF);
        ty += font.lineHeight + 2;
        // Progress bar.
        int barW = w - 8;
        ctx.fill(x + 4, ty, x + 4 + barW, ty + 4, 0xFF333333);
        int barColor = state == State.BOSS ? 0xFFFF5555 : Theme.ACCENT;
        ctx.fill(x + 4, ty, x + 4 + (int) (barW * fraction), ty + 4, barColor);
        ty += 7;
        ctx.text(font, line2, x + 4, ty, 0xFFFFFFFF);
        ty += font.lineHeight + 2;
        ctx.text(font, line3, x + 4, ty, 0xFFFFFFFF);
    }

    private static String num(double v) {
        if (v >= 10_000) {
            return String.format(Locale.ROOT, "%.1fk", v / 1000.0);
        }
        return String.format(Locale.ROOT, "%,d", (long) v);
    }

    private static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 60 ? (s / 60) + "m " + (s % 60) + "s" : s + "s";
    }
}
