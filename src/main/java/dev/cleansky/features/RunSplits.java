package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Run splits for dungeons and Kuudra (user request, <b>not in the original</b>). The split points (chat
 * lines) come from Odin's SplitsManager (github.com/odtheking/OdinFabric, BSD 3-Clause, see
 * THIRD_PARTY_DATA.md); the code is CleanSky's own.
 *
 * <p>A run is armed by "Starting in 1 second." (dungeon floor from the sidebar, Kuudra tier from
 * "Kuudra's Hollow (T5)"). Each split starts at its chat line and ends at the next one; the last row is
 * the total. Personal bests per segment are kept in the config ({@code splitBests}, key e.g. "F7 Maxor").
 * When the run ends, every segment is listed in your own chat. Read-only, sends nothing.
 */
public final class RunSplits {
    private record Def(Pattern pattern, String name) {}

    private static final class Split {
        final Def def;
        long at;

        Split(Def def) {
            this.def = def;
        }
    }

    private static Def d(String regex, String name) {
        return new Def(Pattern.compile(regex), name);
    }

    private static final Def MORT = d("\\[NPC] Mort: Here, I found this map when I first entered the dungeon\\.|"
            + "\\[NPC] Mort: Right-click the Orb for spells, and Left-click \\(or Drop\\) to use your Ultimate!", "\u00a72Blood Open");
    private static final Def BLOOD_OPEN = d("^\\[BOSS] The Watcher: (Congratulations, you made it through the Entrance\\.|"
            + "Ah, you've finally arrived\\.|Ah, we meet again\\.\\.\\.|So you made it this far\\.\\.\\. interesting\\.|"
            + "You've managed to scratch and claw your way here, eh\\?|I'm starting to get tired of seeing you around here\\.\\.\\.|"
            + "Oh\\.\\. hello\\?|Things feel a little more roomy now, eh\\?)$|^The BLOOD DOOR has been opened!$", "\u00a7bBlood Clear");
    private static final Def PORTAL = d("\\[BOSS] The Watcher: You have proven yourself\\. You may pass\\.", "\u00a7dPortal Entry");
    private static final Def CLEARED = d("^\\s*\u2620 Defeated (.+) in 0?([\\dhms ]+?)\\s*(\\(NEW RECORD!\\))?$", "\u00a79Total");

    private static final List<List<Def>> FLOORS = List.of(
            List.of(),
            List.of(d("^\\[BOSS] Bonzo: Gratz for making it this far, but I'm basically unbeatable\\.$", "\u00a7cBonzo's Sike"),
                    d("\\[BOSS] Bonzo: Oh I'm dead!", "\u00a74Cleared")),
            List.of(d("^\\[BOSS] Scarf: This is where the journey ends for you, Adventurers\\.$", "\u00a7cScarf's minions"),
                    d("^\\[BOSS] Scarf: Did you forget\\? I was taught by the best! Let's dance\\.$", "\u00a74Cleared")),
            List.of(d("^\\[BOSS] The Professor: I was burdened with terrible news recently\\.\\.\\.$", "\u00a7cThe Guardians"),
                    d("^\\[BOSS] The Professor: Oh\\? You found my Guardians' one weakness\\?$", "\u00a7aThe Professor"),
                    d("^\\[BOSS] The Professor: What\\?! My Guardian power is unbeatable!$", "\u00a74Cleared")),
            List.of(d("^\\[BOSS] Thorn: Welcome Adventurers! I am Thorn, the Spirit! And host of the Vegan Trials!$", "\u00a74Cleared")),
            List.of(d("^\\[BOSS] Livid: Welcome, you've arrived right on time\\. I am Livid, the Master of Shadows\\.$", "\u00a74Cleared")),
            List.of(d("^\\[BOSS] Sadan: So you made it all the way here\\.\\.\\. Now you wish to defy me\\? Sadan\\?!$", "\u00a7cTerracottas"),
                    d("^\\[BOSS] Sadan: ENOUGH!$", "\u00a7aGiants"),
                    d("^\\[BOSS] Sadan: You did it\\. I understand now, you have earned my respect\\.$", "\u00a74Cleared")),
            List.of(d("^\\[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!$", "\u00a75Maxor"),
                    d("\\[BOSS] Storm: Pathetic Maxor, just like expected\\.", "\u00a73Storm"),
                    d("\\[BOSS] Goldor: Who dares trespass into my domain\\?", "\u00a76Terminals"),
                    d("The Core entrance is opening!", "\u00a77Goldor"),
                    d("\\[BOSS] Necron: You went further than any human before, congratulations\\.", "\u00a7cNecron"),
                    d("^\\[BOSS] Wither King: You\\.\\.\\. again\\?$", "\u00a74Cleared")));

    private static final Def ELLE_START = d("^\\[NPC] Elle: Okay adventurers, I will go and fish up Kuudra!$", "\u00a72Supplies");
    private static final Def ELLE_SUPPLIES = d("^\\[NPC] Elle: OMG! Great work collecting my supplies!$", "\u00a7bBuild");
    private static final String BALLISTA = "^\\[NPC] Elle: Phew! The Ballista is finally ready! It should be strong enough to tank Kuudra's blows now!$";
    private static final Def ELLE_POW = d("^\\[NPC] Elle: POW! SURELY THAT'S IT! I don't think he has any more in him!$", "\u00a74Cleared");
    private static final Def ELLE_END = d("^\\[NPC] Elle: Good job everyone\\. A hard fought battle come to an end\\. "
            + "Let's get out of here before we run into any more trouble!$", "\u00a79Total");
    private static final List<Def> KUUDRA = List.of(ELLE_START, ELLE_SUPPLIES, d(BALLISTA, "\u00a7cStun"), ELLE_POW, ELLE_END);
    private static final List<Def> KUUDRA_T5 = List.of(ELLE_START, ELLE_SUPPLIES, d(BALLISTA, "\u00a7dEaten"),
            d("^(?!Elle has been eaten by Kuudra!$)(.{1,16}) has been eaten by Kuudra!$", "\u00a7cStun"),
            d("^(.{1,16}) destroyed one of Kuudra's pods!$", "\u00a74DPS"), ELLE_POW, ELLE_END);

    private static final Pattern KUUDRA_TIER = Pattern.compile("Kuudra's Hollow \\(T(\\d)\\)");

    private static final List<Split> splits = new ArrayList<>();
    private static String runKey = "";
    private static Object world;
    /** Best segments as they were when the run started. */
    private static java.util.Map<String, Long> bestsAtStart = java.util.Map.of();

    private RunSplits() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay || !Config.get().runSplits && !Config.get().runStats) {
                return;
            }
            String text = message.getString().replaceAll("\u00a7.", "").trim();
            if (text.equals("Starting in 1 second.")) {
                start();
            } else {
                onMessage(text);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != world) {
                world = mc.level;
                splits.clear();
            }
        });
        MovableHud.register("run_splits", "Run Splits", (gw, gh) -> new int[] {4, gh / 2 - 40, 120, 80}, (ctx, delta) -> {
            if (!Config.get().runSplits || splits.isEmpty()) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int x = 4;
            int y = ctx.guiHeight() / 2 - 40;
            List<long[]> rows = rows();
            for (int i = 0; i < splits.size(); i++) {
                long[] r = rows.get(i);
                String time = r[0] < 0 ? "\u00a78-" : (r[1] == 1 ? "\u00a7e" : "\u00a7f") + format(r[0]);
                ctx.text(font, splits.get(i).def.name() + "\u00a77: " + time, x, y, 0xFFFFFFFF);
                y += 10;
            }
            String pace = Config.get().splitPace ? pace(rows) : null;
            if (pace != null) {
                ctx.text(font, pace, x, y, 0xFFFFFFFF);
            }
        });
    }

    /** Finished segments against their best times; the running one counts once it is over its best. Null = nothing to compare. */
    private static String pace(List<long[]> rows) {
        long diff = 0;
        boolean any = false;
        for (int i = 0; i < splits.size() - 1; i++) {
            Long best = bestsAtStart.get(runKey + " " + splits.get(i).def.name().replaceAll("\u00a7.", ""));
            long ms = rows.get(i)[0];
            boolean running = rows.get(i)[1] == 1;
            if (best != null && ms >= 0 && (!running || ms > best)) {
                diff += ms - best;
                any = true;
            }
        }
        return !any ? null : "\u00a77Pace: " + (diff <= 0 ? "\u00a7a-" : "\u00a7c+") + format(Math.abs(diff));
    }

    private static void start() {
        Integer kuudraTier = kuudraTier();
        List<Def> defs = new ArrayList<>();
        if (kuudraTier != null) {
            defs.addAll(kuudraTier == 5 ? KUUDRA_T5 : KUUDRA);
            runKey = "T" + kuudraTier;
        } else if (ScoreboardUtil.inDungeon()) {
            int floor = ScoreboardUtil.dungeonFloor();
            if (floor < 0 || floor >= FLOORS.size()) {
                return;
            }
            boolean master = ScoreboardUtil.getSidebarLines().stream().anyMatch(l -> l.contains("The Catacombs (M"));
            runKey = floor == 0 ? "E" : (master ? "M" : "F") + floor;
            defs.add(MORT);
            defs.add(BLOOD_OPEN);
            defs.add(PORTAL);
            defs.addAll(FLOORS.get(floor));
            defs.add(CLEARED);
        } else {
            return;
        }
        RunStats.start();
        bestsAtStart = java.util.Map.copyOf(Config.get().splitBests);
        splits.clear();
        for (Def def : defs) {
            splits.add(new Split(def));
        }
    }

    private static Integer kuudraTier() {
        for (String line : ScoreboardUtil.getSidebarLines()) {
            Matcher m = KUUDRA_TIER.matcher(line);
            if (m.find()) {
                return Integer.parseInt(m.group(1));
            }
        }
        return null;
    }

    private static void onMessage(String text) {
        for (int i = 0; i < splits.size(); i++) {
            Split s = splits.get(i);
            if (s.at != 0 || !s.def.pattern().matcher(text).matches()) {
                continue;
            }
            s.at = System.currentTimeMillis();
            if (i == 0) {
                return;
            }
            long segment = s.at - splits.get(i - 1).at;
            if (splits.get(i - 1).at != 0) {
                announce(splits.get(i - 1).def.name(), segment);
            }
            if (i == splits.size() - 1 && splits.get(0).at != 0) {
                announce(s.def.name(), s.at - splits.get(0).at);
                RunStats.finish(runKey, s.at - splits.get(0).at);
            }
            return;
        }
    }

    /** Chat line for one finished segment, with a new personal best marked. */
    private static void announce(String name, long ms) {
        RunStats.split(name, ms);
        if (!Config.get().runSplits) {
            return;
        }
        String key = runKey + " " + name.replaceAll("\u00a7.", "");
        java.util.Map<String, Long> bests = Config.get().splitBests;
        Long best = bests.get(key);
        String suffix;
        if (best == null || ms < best) {
            bests.put(key, ms);
            Config.save();
            suffix = best == null ? "" : " \u00a7d\u00a7l(PB, was " + format(best) + ")";
        } else {
            suffix = " \u00a78(PB " + format(best) + ")";
        }
        Chat.info("\u00a76" + runKey + " " + name + " \u00a77took \u00a76" + format(ms) + suffix);
    }

    /** Per row {time in ms or -1, 1 if this is the running segment}. Last row = total. */
    private static List<long[]> rows() {
        List<long[]> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        Split first = splits.get(0);
        Split last = splits.get(splits.size() - 1);
        boolean running = false;
        for (int i = 0; i < splits.size() - 1; i++) {
            Split s = splits.get(i);
            Split next = splits.get(i + 1);
            if (s.at == 0) {
                out.add(new long[] {-1, 0});
            } else if (next.at != 0) {
                out.add(new long[] {next.at - s.at, 0});
            } else if (!running) {
                running = true;
                out.add(new long[] {now - s.at, 1});
            } else {
                out.add(new long[] {-1, 0});
            }
        }
        out.add(first.at == 0 ? new long[] {-1, 0} : new long[] {(last.at != 0 ? last.at : now) - first.at, 0});
        return out;
    }

    private static String format(long ms) {
        long s = ms / 1000;
        return (s >= 60 ? s / 60 + "m " : "") + s % 60 + "." + (ms % 1000) / 100 + "s";
    }
}
