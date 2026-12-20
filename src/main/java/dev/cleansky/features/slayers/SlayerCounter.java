package dev.cleansky.features.slayers;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Slayer Counter for carries (user request, <b>not in the original</b>). Started with
 * {@code /cs slayer bosses <n>} (n bosses left), {@code /cs slayer xpgained <n>} (until n slayer XP were
 * gained) or {@code /cs slayer xpontop <target> <current>} (from current to target total XP); shown as a HUD
 * and saved in the config until it is done or {@code /cs slayer reset}.
 *
 * Only finished bosses count: your own quest when chat says "SLAYER QUEST COMPLETE!", someone else's boss
 * when one you hit dies (not when it just despawns or goes out of range); see {@link SlayerFocus}.
 *
 * XP per boss is the base slayer XP of its tier (T1-T5: 5/25/100/500/1500, Riftstalker 10/25/60/120/150),
 * without buffs (e.g. Aatrox). The tier comes from your own quest in the sidebar ("Revenant Horror IV"); for
 * carried bosses that can't be read from the name tag, so "Atoned Horror" counts as T5 and everything else
 * uses the "Carry tier" setting.
 */
public final class SlayerCounter {
    private static final int[] XP_STANDARD = {5, 25, 100, 500, 1500};
    private static final int[] XP_VAMPIRE = {10, 25, 60, 120, 150};
    private static final Pattern TIER = Pattern.compile("\\s([IVX]+)$");

    private SlayerCounter() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                onChat(message.getString());
            }
        });
        dev.cleansky.gui.MovableHud.register("slayer_counter", "Slayer Counter", (gw, gh) -> new int[] {Config.get().slayerCounterX, Config.get().slayerCounterY, 170, 43}, (dx, dy) -> { Config.get().slayerCounterX = Math.max(0, Config.get().slayerCounterX + dx); Config.get().slayerCounterY = Math.max(0, Config.get().slayerCounterY + dy); }, SlayerCounter::render);
    }

    /** True while a counter is running. */
    public static boolean active() {
        return !"off".equals(Config.get().slayerCounterMode);
    }

    // ---- commands ----

    public static void startBosses(long n) {
        start("bosses", n, 0);
        Chat.info("\u00a7aSlayer Counter: \u00a7f" + n + "\u00a7a bosses to go.");
    }

    public static void startXp(long xp) {
        start("xp", xp, 0);
        Chat.info("\u00a7aSlayer Counter: \u00a7f" + fmt(xp) + "\u00a7a slayer XP to gain.");
    }

    public static void startXpOnTop(long target, long current) {
        if (target <= current) {
            Chat.info("\u00a7cTarget XP must be higher than the current XP.");
            return;
        }
        start("xp", target - current, current);
        Chat.info("\u00a7aSlayer Counter: \u00a7f" + fmt(current) + "\u00a7a \u2192 \u00a7f" + fmt(target)
                + "\u00a7a XP (" + fmt(target - current) + " to gain).");
    }

    private static void start(String mode, long goal, long base) {
        Config cfg = Config.get();
        cfg.slayerCounterMode = mode;
        cfg.slayerCounterGoal = goal;
        cfg.slayerCounterProgress = 0;
        cfg.slayerCounterBosses = 0;
        cfg.slayerCounterBaseXp = base;
        Config.save();
    }

    public static void reset() {
        Config.get().slayerCounterMode = "off";
        Config.save();
        Chat.info("\u00a77Slayer Counter stopped.");
    }

    public static void status() {
        if (!active()) {
            Chat.info("\u00a77Slayer Counter is off. \u00a7a/cs slayer bosses <n>\u00a77, \u00a7a/cs slayer xpgained <n>\u00a77, "
                    + "\u00a7a/cs slayer xpontop <target> <current>\u00a77, \u00a7a/cs slayer reset");
            return;
        }
        Chat.info("\u00a77Slayer Counter: \u00a7f" + summary());
    }

    // ---- counting ----

    private static void onChat(String raw) {
        if (!raw.replaceAll("\u00a7.", "").contains("SLAYER QUEST COMPLETE!")) {
            return;
        }
        String boss = SlayerSpawnOverlay.bossName();
        int xp = xpFor(boss, boss);
        SlayerStats.bossFinished(xp, SlayerSpawnOverlay.bossUpMs());
        if (active()) {
            count(xp, "your " + (boss.isEmpty() ? "boss" : boss));
        }
    }

    /** A watched boss of someone else has died. {@code labels} are its name-tag lines. */
    static void onCarryKill(List<String> labels, long killMs) {
        String joined = String.join(" ", labels).replaceAll("\u00a7.", "");
        int xp = xpFor("", joined);
        SlayerStats.bossFinished(xp, killMs);
        if (active()) {
            count(xp, "carried boss");
        }
    }

    private static int xpFor(String sidebarBoss, String text) {
        boolean vampire = text.contains("Riftstalker") || text.contains("Bloodfiend");
        int tier;
        Matcher m = TIER.matcher(sidebarBoss.trim());
        if (m.find()) {
            tier = roman(m.group(1));
        } else if (text.contains("Atoned Horror")) {
            tier = 5;
        } else {
            tier = Config.get().slayerCarryTier;
        }
        tier = Math.max(1, Math.min(5, tier));
        return (vampire ? XP_VAMPIRE : XP_STANDARD)[tier - 1];
    }

    private static int roman(String r) {
        return switch (r) {
            case "I" -> 1;
            case "II" -> 2;
            case "III" -> 3;
            case "IV" -> 4;
            default -> 5;
        };
    }

    private static void count(int xp, String what) {
        Config cfg = Config.get();
        cfg.slayerCounterBosses++;
        cfg.slayerCounterProgress += "bosses".equals(cfg.slayerCounterMode) ? 1 : xp;
        cfg.slayerCounterLastXp = xp;
        boolean done = cfg.slayerCounterProgress >= cfg.slayerCounterGoal;
        Chat.info("\u00a7aSlayer Counter: \u00a77+" + ("bosses".equals(cfg.slayerCounterMode) ? "1 boss" : fmt(xp) + " XP")
                + " (" + what + ") \u00a78\u2192 \u00a7f" + summary());
        if (done) {
            Chat.info("\u00a76\u00a7lSlayer Counter finished! \u00a7e" + cfg.slayerCounterBosses + " bosses done.");
            cfg.slayerCounterMode = "off";
        }
        Config.save();
    }

    private static String summary() {
        Config cfg = Config.get();
        long left = Math.max(0, cfg.slayerCounterGoal - cfg.slayerCounterProgress);
        if ("bosses".equals(cfg.slayerCounterMode)) {
            return cfg.slayerCounterProgress + "/" + cfg.slayerCounterGoal + " bosses, " + left + " left";
        }
        String s = fmt(cfg.slayerCounterProgress) + "/" + fmt(cfg.slayerCounterGoal) + " XP, " + fmt(left) + " left";
        int per = cfg.slayerCounterLastXp > 0 ? cfg.slayerCounterLastXp : XP_STANDARD[Math.max(1, Math.min(5, cfg.slayerCarryTier)) - 1];
        s += " (~" + (left + per - 1) / per + " bosses)";
        if (cfg.slayerCounterBaseXp > 0) {
            s += ", total " + fmt(cfg.slayerCounterBaseXp + cfg.slayerCounterProgress) + "/"
                    + fmt(cfg.slayerCounterBaseXp + cfg.slayerCounterGoal);
        }
        return s;
    }

    // ---- HUD ----

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker delta) {
        Config cfg = Config.get();
        if (!active() || !cfg.slayerCounterHud) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        long left = Math.max(0, cfg.slayerCounterGoal - cfg.slayerCounterProgress);
        boolean bosses = "bosses".equals(cfg.slayerCounterMode);
        String title = "\u00a76Slayer Counter";
        String line1 = bosses
                ? "\u00a7f" + left + " \u00a77bosses left \u00a78(" + cfg.slayerCounterProgress + "/" + cfg.slayerCounterGoal + ")"
                : "\u00a7f" + fmt(left) + " \u00a77XP left \u00a78(" + fmt(cfg.slayerCounterProgress) + "/" + fmt(cfg.slayerCounterGoal) + ")";
        String line2;
        if (bosses) {
            line2 = "\u00a77Done: \u00a7f" + cfg.slayerCounterBosses;
        } else {
            int per = cfg.slayerCounterLastXp > 0 ? cfg.slayerCounterLastXp
                    : XP_STANDARD[Math.max(1, Math.min(5, cfg.slayerCarryTier)) - 1];
            line2 = "\u00a77~\u00a7f" + (left + per - 1) / per + " \u00a77bosses \u00a78(" + per + " XP each), done: "
                    + cfg.slayerCounterBosses;
            if (cfg.slayerCounterBaseXp > 0) {
                line2 += " \u00a78| total " + fmt(cfg.slayerCounterBaseXp + cfg.slayerCounterProgress);
            }
        }
        double fraction = cfg.slayerCounterGoal <= 0 ? 0 : Math.min(1.0, (double) cfg.slayerCounterProgress / cfg.slayerCounterGoal);
        int w = Math.max(Math.max(font.width(title), font.width(line1)), Math.max(font.width(line2), 110)) + 8;
        int h = 3 * (font.lineHeight + 2) + 10;
        int x = Math.max(0, Math.min(cfg.slayerCounterX, ctx.guiWidth() - w));
        int y = Math.max(0, Math.min(cfg.slayerCounterY, ctx.guiHeight() - h));
        ctx.fill(x, y, x + w, y + h, 0xA0000000);
        int ty = y + 3;
        ctx.text(font, title, x + 4, ty, 0xFFFFFFFF);
        ty += font.lineHeight + 2;
        ctx.fill(x + 4, ty, x + w - 4, ty + 4, 0xFF333333);
        ctx.fill(x + 4, ty, x + 4 + (int) ((w - 8) * fraction), ty + 4, 0xFFFFAA00);
        ty += 7;
        ctx.text(font, line1, x + 4, ty, 0xFFFFFFFF);
        ty += font.lineHeight + 2;
        ctx.text(font, line2, x + 4, ty, 0xFFFFFFFF);
    }

    private static String fmt(long v) {
        return String.format(Locale.ROOT, "%,d", v);
    }
}
