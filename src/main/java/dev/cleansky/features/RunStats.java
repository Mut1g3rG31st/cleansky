package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.features.dungeons.DungeonScore;
import dev.cleansky.features.prices.ItemPrices;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.Island;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Run statistics (user request, <b>not in the original</b>): remembers every finished dungeon and Kuudra run with time, splits (from
 * {@link RunSplits}), team score, secrets and deaths (team numbers from the tab list) and the profit of reward chests you open with the Croesus
 * prices. Chests count for the latest run, even if you open an older one. Shown in {@link dev.cleansky.gui.RunStatsScreen} and a HUD.
 */
public final class RunStats {
    private static final Pattern SCORE = Pattern.compile("Team Score: (\\d+)");
    private static final int MOST = 3000;
    /** A longer break than this doesn't count for "per hour" and starts a new session. */
    private static final long BREAK = 30 * 60_000L;

    /** One finished run; plain fields, saved as JSON. */
    public static final class Run {
        public String floor = "";
        public long at;
        public long ms;
        public int score;
        public int secrets;
        public int deaths;
        public double profit;
        public Map<String, Long> splits = new LinkedHashMap<>();
        /** "Catacombs", "Mage" ... -> XP */
        public Map<String, Double> xp = new LinkedHashMap<>();
    }

    private static List<Run> runs;
    private static final Map<String, Long> splits = new LinkedHashMap<>();
    private static Object openedChest;

    private RunStats() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay || !Config.get().runStats || runs().isEmpty()) {
                return;
            }
            Matcher m = SCORE.matcher(message.getString().replaceAll("\u00a7.", ""));
            Run last = runs().getLast();
            if (m.find() && System.currentTimeMillis() - last.at < 60_000) {
                last.score = Integer.parseInt(m.group(1));
                Config.saveRuns(runs());
            }
        });
        MovableHud.register("run_stats", "Run statistics", (gw, gh) -> new int[] {4, gh / 2 + 50, 130, 50}, (ctx, delta) -> {
            if (!Config.get().runStats || !Config.get().runStatsHud || !ScoreboardUtil.inDungeon() && !Island.is("Dungeon Hub")) {
                return;
            }
            List<Run> now = session();
            if (now.isEmpty()) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int y = ctx.guiHeight() / 2 + 50;
            ctx.text(font, "\u00a76\u00a7lSession \u00a77" + now.size() + " runs", 4, y, 0xFFFFFFFF);
            ctx.text(font, "\u00a77Average: \u00a7f" + time(now.stream().mapToLong(r -> r.ms).sum() / now.size()), 4, y + 10, 0xFFFFFFFF);
            ctx.text(font, "\u00a77Secrets: \u00a7f" + one(now.stream().mapToInt(r -> r.secrets).average().orElse(0)) + " \u00a77Deaths: \u00a7f"
                    + one(now.stream().mapToInt(r -> r.deaths).average().orElse(0)), 4, y + 20, 0xFFFFFFFF);
            double profit = now.stream().mapToDouble(r -> r.profit).sum();
            ctx.text(font, "\u00a77Profit: \u00a7e" + coins(profit) + " \u00a77(" + coins(perHour(now, profit)) + "/h)", 4, y + 30, 0xFFFFFFFF);
        });
    }

    public static List<Run> runs() {
        if (runs == null) {
            runs = Config.loadRuns();
        }
        return runs;
    }

    static void start() {
        splits.clear();
    }

    static void split(String name, long ms) {
        splits.put(name.replaceAll("\u00a7.", ""), ms);
    }

    static void finish(String floor, long ms) {
        if (!Config.get().runStats) {
            return;
        }
        Run r = new Run();
        r.floor = floor;
        r.at = System.currentTimeMillis();
        r.ms = ms;
        if (!floor.startsWith("T")) {
            r.score = DungeonScore.score();
            r.secrets = DungeonScore.secrets();
            r.deaths = DungeonScore.deaths();
        }
        r.splits.putAll(splits);
        runs().add(r);
        while (runs().size() > MOST) {
            runs().removeFirst();
        }
        Config.saveRuns(runs());
        dev.cleansky.features.dungeons.RunReview.onRun(r);
        dev.cleansky.features.tracker.Achievements.onRun(r);
    }

    /** "Open Reward Chest" was clicked; every menu counts once. */
    public static void onChest(Object screen, double profit) {
        if (Config.get().runStats && screen != openedChest && !runs().isEmpty()) {
            openedChest = screen;
            runs().getLast().profit += profit;
            Config.saveRuns(runs());
        }
    }

    /** The runs since the last long break. */
    public static List<Run> session() {
        List<Run> all = runs();
        int from = all.size();
        long next = System.currentTimeMillis();
        while (from > 0 && next - all.get(from - 1).at < BREAK) {
            from--;
            next = all.get(from).at - all.get(from).ms;
        }
        return all.subList(from, all.size());
    }

    /** Coins per hour including the time between runs, but not long breaks. */
    public static double perHour(List<Run> list, double profit) {
        long time = 0;
        long before = 0;
        for (Run r : list) {
            time += r.at - before < BREAK + r.ms ? Math.max(r.ms, r.at - before) : r.ms;
            before = r.at;
        }
        return time == 0 ? 0 : profit * 3_600_000 / time;
    }

    public static String time(long ms) {
        return ms / 60_000 + ":" + String.format("%02d", ms / 1000 % 60);
    }

    public static String coins(double v) {
        return v == 0 ? "0" : v < 0 ? "-" + ItemPrices.coins(-v) : ItemPrices.coins(v);
    }

    public static String one(double v) {
        return String.format(java.util.Locale.ROOT, "%.1f", v);
    }
}
