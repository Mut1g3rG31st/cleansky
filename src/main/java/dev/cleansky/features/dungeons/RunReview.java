package dev.cleansky.features.dungeons;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.Extras;
import dev.cleansky.features.RunStats;
import dev.cleansky.features.RunStats.Run;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * After a run: how it compares with your average on that floor and which part cost the most time; and {@code /cs cata [level]}: how many
 * runs are left to a Catacombs level, from the XP of your own runs (user requests, <b>not in the original</b>). Needs "Run statistics".
 * The level comes from the tab list, the XP from the lines at the end of a run.
 */
public final class RunReview {
    private static final Pattern XP = Pattern.compile("^\\+([\\d,.]+) (Catacombs|Archer|Mage|Berserk|Healer|Tank) Experience");
    private static final Pattern LEVEL = Pattern.compile("^(Catacombs|Archer|Mage|Berserk|Healer|Tank) (\\d+): ([\\d.]+)%");
    private static final int COMPARE = 20;
    private static JsonArray steps;
    private static int ticks;

    private RunReview() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            Matcher m = XP.matcher(message.getString().replaceAll("\u00a7.", "").trim());
            if (!overlay && Config.get().runStats && !RunStats.runs().isEmpty() && m.find()) {
                Run last = RunStats.runs().getLast();
                if (System.currentTimeMillis() - last.at < 60_000) {
                    last.xp.merge(m.group(2), Double.parseDouble(m.group(1).replace(",", "")), Double::sum);
                    Config.saveRuns(RunStats.runs());
                }
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++ticks % 100 == 0 && mc.player != null) {
                for (String line : TabList.lines()) {
                    Matcher m = LEVEL.matcher(line.trim());
                    if (m.find()) {
                        double level = Integer.parseInt(m.group(2)) + Double.parseDouble(m.group(3)) / 100;
                        if (!Double.valueOf(level).equals(Extras.get().levels.put(Extras.profile() + m.group(1), level))) {
                            Extras.changed();
                        }
                    }
                }
            }
        });
    }

    /** The run is already in the list. */
    public static void onRun(Run r) {
        if (!Config.get().runReview) {
            return;
        }
        List<Run> before = new ArrayList<>();
        for (int i = RunStats.runs().size() - 2; i >= 0 && before.size() < COMPARE; i--) {
            if (RunStats.runs().get(i).floor.equals(r.floor)) {
                before.add(RunStats.runs().get(i));
            }
        }
        Chat.info("\u00a76" + r.floor + " \u00a7f" + RunStats.time(r.ms) + (before.isEmpty() ? " \u00a77- your first one with statistics" : " \u00a77against your last " + before.size() + ":"));
        if (before.isEmpty()) {
            return;
        }
        double avg = before.stream().mapToLong(b -> b.ms).average().orElse(0);
        Chat.info("\u00a77Time: " + compare((avg - r.ms) / 1000, "s faster", "s slower"));
        if (!r.floor.startsWith("T")) {
            Chat.info("\u00a77Secrets: \u00a7f" + r.secrets + " \u00a77(" + compare(r.secrets - before.stream().mapToInt(b -> b.secrets).average().orElse(0), " more", " fewer")
                    + "\u00a77), deaths: \u00a7f" + r.deaths + " \u00a77(" + compare(before.stream().mapToInt(b -> b.deaths).average().orElse(0) - r.deaths, " fewer", " more") + "\u00a77)");
        }
        String worst = null;
        double most = 1000;
        for (var e : r.splits.entrySet()) {
            double usual = before.stream().filter(b -> b.splits.get(e.getKey()) != null).mapToLong(b -> b.splits.get(e.getKey())).average().orElse(-1);
            if (!e.getKey().equals("Total") && usual >= 0 && e.getValue() - usual > most) {
                most = e.getValue() - usual;
                worst = e.getKey();
            }
        }
        if (worst != null) {
            Chat.info("\u00a77Most time lost: \u00a7c" + worst + " \u00a77(+" + RunStats.one(most / 1000) + " s)");
        }
    }

    private static String compare(double better, String good, String bad) {
        return Math.abs(better) < 0.05 ? "\u00a77like always" : better > 0 ? "\u00a7a" + RunStats.one(better) + good : "\u00a7c" + RunStats.one(-better) + bad;
    }

    // ---- /cs cata ----

    /** XP needed from one level (with fraction) to another. */
    static double xpBetween(double from, double to) {
        if (steps == null) {
            try (var in = new InputStreamReader(RunReview.class.getResourceAsStream("/assets/cleansky/leveling.json"), StandardCharsets.UTF_8)) {
                steps = JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("catacombs");
            } catch (Exception e) {
                throw new IllegalStateException("Broken built-in leveling.json", e);
            }
        }
        double sum = 0;
        for (int l = (int) from; l < to; l++) {
            double step = steps.get(Math.min(l, steps.size() - 1)).getAsDouble();
            sum += step * (Math.min(to, l + 1) - Math.max(from, l));
        }
        return sum;
    }

    /** @param target 0 = next level */
    public static void cata(int target) {
        Double level = Extras.get().levels.get(Extras.profile() + "Catacombs");
        if (level == null) {
            Chat.info("\u00a7cYour Catacombs level isn't known yet. \u00a77Look at the tab list in the Dungeon Hub once (widget \"Dungeons\").");
            return;
        }
        int goal = target <= level ? (int) Math.floor(level) + 1 : target;
        double xp = xpBetween(level, goal);
        Chat.info("\u00a76Catacombs " + String.format(Locale.ROOT, "%.2f", level) + " \u00a77-> \u00a76" + goal + "\u00a77: \u00a7f" + String.format(Locale.ROOT, "%,.0f", xp) + " XP");
        Map<String, double[]> floors = new TreeMap<>();
        for (Run r : RunStats.runs()) {
            double v = r.xp.getOrDefault("Catacombs", 0.0);
            if (v > 0) {
                double[] f = floors.computeIfAbsent(r.floor, k -> new double[3]);
                f[0]++;
                f[1] += v;
                f[2] += r.ms;
            }
        }
        if (floors.isEmpty()) {
            Chat.info("\u00a77No run with XP yet. Turn on \"Run statistics\" and finish one.");
        }
        floors.forEach((floor, f) -> {
            double runs = Math.ceil(xp * f[0] / f[1]);
            Chat.info("\u00a7a" + floor + "\u00a77: \u00a7f" + String.format(Locale.ROOT, "%,.0f", runs) + " runs \u00a77(" + String.format(Locale.ROOT, "%,.0f", f[1] / f[0]) + " XP each, about "
                    + String.format(Locale.ROOT, "%,.1f", runs * f[2] / f[0] / 3_600_000) + " h in the dungeon)");
        });
    }
}
