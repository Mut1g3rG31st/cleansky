package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dungeon score / secrets / crypts HUD (user request, <b>not in the original</b>): reads the tab list
 * ("Secrets Found: 23", "Secrets Found: 45.5%", "Crypts: 3", deaths, failed puzzles) and the sidebar
 * ("Cleared: 63%") and estimates the score with Hypixel's public formula: skill (20 + 80 x cleared - 10 per
 * failed puzzle - 2 per death), exploration (60 x cleared + 40 x secrets/required), speed assumed 100, bonus
 * (crypts up to 5, +2 for the Mimic on F6/F7). Secrets needed for full exploration: total x required % of
 * the floor (E/F1 30, F2 40, F3 50, F4 60, F5 70, F6 85, F7/M 100) minus found.
 * It's an estimate: time penalties aren't known to the client. Paul's EZPZ perk (+10) is a switch in the settings.
 */
public final class DungeonScore {
    private static final Pattern SECRETS = Pattern.compile("Secrets Found:\\s*(\\d+)$");
    private static final Pattern SECRETS_PCT = Pattern.compile("Secrets Found:\\s*([\\d.]+)%");
    private static final Pattern CRYPTS = Pattern.compile("Crypts:\\s*(\\d+)");
    private static final Pattern DEATHS = Pattern.compile("(?:Team )?Deaths:\\s*\\(?(\\d+)\\)?");
    private static final Pattern CLEARED = Pattern.compile("Cleared:\\s*(\\d+)%");

    static int secretsFound;
    static double secretsPct;
    static int crypts;
    static int deaths;
    static int failedPuzzles;
    static int cleared;
    static int score;
    static int secretsNeeded = -1;
    private static int tick;

    private DungeonScore() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (tick++ % 10 == 0 && ScoreboardUtil.inDungeon()) {
                update();
            }
        });
        MovableHud.register("dungeon_score", "Dungeon Score", (gw, gh) -> new int[] {gw - 124, 60, 120, 62},
                (ctx, delta) -> render(ctx));
    }

    private static int intOf(String s) {
        try {
            return s == null ? 0 : Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void update() {
        List<String> tab = TabList.lines();
        secretsFound = 0;
        secretsPct = 0;
        crypts = 0;
        deaths = 0;
        failedPuzzles = 0;
        for (String l : tab) {
            Matcher m;
            if ((m = SECRETS.matcher(l)).find()) {
                secretsFound = intOf(m.group(1));
            } else if ((m = SECRETS_PCT.matcher(l)).find()) {
                secretsPct = Double.parseDouble(m.group(1));
            } else if ((m = CRYPTS.matcher(l)).find()) {
                crypts = intOf(m.group(1));
            } else if ((m = DEATHS.matcher(l)).find()) {
                deaths = intOf(m.group(1));
            }
            if (l.contains("[\u2716]")) {
                failedPuzzles++;
            }
        }
        cleared = 0;
        for (String l : ScoreboardUtil.getSidebarLines()) {
            Matcher m = CLEARED.matcher(l);
            if (m.find()) {
                cleared = intOf(m.group(1));
            }
        }
        int floor = ScoreboardUtil.dungeonFloor();
        double required = requiredPct(floor, master());
        double room = cleared / 100.0;
        int skill = (int) Math.max(20, Math.min(100, 20 + Math.floor(80 * room) - 10 * failedPuzzles - 2 * deaths));
        int explore = (int) (Math.floor(60 * room) + Math.floor(40 * Math.min(1, secretsPct / required)));
        int bonus = Math.min(5, crypts) + (floor >= 6 && MimicHelper.killed() ? 2 : 0)
                + (Config.get().dungeonScorePaul ? 10 : 0);
        score = skill + explore + 100 + bonus;
        if (secretsPct > 0) {
            int total = (int) Math.round(secretsFound / (secretsPct / 100.0));
            secretsNeeded = Math.max(0, (int) Math.ceil(total * required / 100.0) - secretsFound);
        } else {
            secretsNeeded = -1;
        }
    }

    private static boolean master() {
        for (String line : ScoreboardUtil.getSidebarLines()) {
            if (line.contains("The Catacombs") && line.contains("(M")) {
                return true;
            }
        }
        return false;
    }

    private static double requiredPct(int floor, boolean master) {
        if (master) {
            return 100;
        }
        return switch (floor) {
            case 0, 1 -> 30;
            case 2 -> 40;
            case 3 -> 50;
            case 4 -> 60;
            case 5 -> 70;
            case 6 -> 85;
            default -> 100;
        };
    }

    public static int score() {
        return score;
    }

    public static int secrets() {
        return secretsFound;
    }

    public static int crypts() {
        return crypts;
    }

    public static int deaths() {
        return deaths;
    }

    /** "12 more" / "done" for the map footer, or null if unknown. */
    public static String secretsNeededText() {
        return secretsNeeded < 0 ? null : secretsNeeded == 0 ? "done" : secretsNeeded + " more";
    }

    private static void render(GuiGraphicsExtractor ctx) {
        if (!Config.get().dungeonScoreHud || !ScoreboardUtil.inDungeon()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        String grade = score >= 300 ? "\u00a76S+" : score >= 270 ? "\u00a7eS" : score >= 230 ? "\u00a7aA" : "\u00a7cB";
        String[] lines = {
                "\u00a77Score: \u00a7f~" + score + " " + grade + (Config.get().dungeonScorePaul ? " \u00a78(Paul)" : ""),
                "\u00a77Secrets: \u00a7f" + secretsFound + " \u00a78(" + (secretsNeeded < 0 ? "?" : secretsNeeded == 0 ? "\u00a7aenough" : secretsNeeded + " needed") + "\u00a78)",
                "\u00a77Crypts: " + (crypts >= 5 ? "\u00a7a" : "\u00a7c") + crypts + "\u00a77/5",
                "\u00a77Deaths: \u00a7f" + deaths + (failedPuzzles > 0 ? " \u00a77Puzzles failed: \u00a7c" + failedPuzzles : ""),
                "\u00a77Mimic: " + (MimicHelper.killed() ? "\u00a7a\u2714" : "\u00a7c\u2716") + " \u00a77Cleared: \u00a7f" + cleared + "%"};
        int w = 0;
        for (String l : lines) {
            w = Math.max(w, font.width(l));
        }
        int x = ctx.guiWidth() - w - 8;
        int y = 60;
        ctx.fill(x - 4, y - 3, ctx.guiWidth() - 4, y + lines.length * (font.lineHeight + 1) + 2, 0xA0000000);
        for (String l : lines) {
            ctx.text(font, l, x, y, 0xFFFFFFFF);
            y += font.lineHeight + 1;
        }
    }
}
