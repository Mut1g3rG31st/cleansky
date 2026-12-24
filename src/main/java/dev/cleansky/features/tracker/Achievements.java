package dev.cleansky.features.tracker;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.Extras;
import dev.cleansky.features.RunStats;
import dev.cleansky.gui.ListScreen;
import dev.cleansky.util.AlertBanner;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * CleanSky achievements (user request, <b>not in the original</b>), just for fun and only on your computer: {@code /cs achievements}.
 * They count from the moment they are turned on.
 */
public final class Achievements {
    private record Goal(String name, String text, String counter, int need) {}

    private static final List<Goal> GOALS = List.of(
            new Goal("First steps", "Finish a dungeon or Kuudra run", "runs", 1),
            new Goal("Regular", "Finish 50 runs", "runs", 50),
            new Goal("No life", "Finish 500 runs", "runs", 500),
            new Goal("Careful", "3 dungeon runs in a row without a death", "deathless", 3),
            new Goal("Untouchable", "10 dungeon runs in a row without a death", "deathless", 10),
            new Goal("S+", "300 score", "splus", 1),
            new Goal("S+ machine", "300 score 25 times", "splus", 25),
            new Goal("Secret agent", "Team finds 1,000 secrets", "secrets", 1000),
            new Goal("Need for speed", "Dungeon run under 5 minutes", "fast", 1),
            new Goal("Money printer", "Reward chest with 10M profit", "bigchest", 1),
            new Goal("Lucky", "First rare drop", "drops", 1),
            new Goal("RNG carried", "First \"Pray to RNGesus\" or insane drop", "insane", 1),
            new Goal("Archaeologist", "Dig 100 Griffin burrows", "burrows", 100),
            new Goal("Inquisitive", "Dig up a rare Diana creature", "rarediana", 1),
            new Goal("Angler", "Catch 100 sea creatures", "creatures", 100),
            new Goal("Trophy hunter", "Catch a diamond trophy fish", "diamondfish", 1),
            new Goal("Soul seeker", "Find 10 fairy souls", "souls", 10),
            new Goal("Ghostbuster", "Beat your own ghost in the Swiftness arena", "ghost", 1));

    private Achievements() {}

    public static void add(String counter, int amount) {
        if (Config.get().achievements && amount > 0) {
            check(counter, Extras.count(counter, amount));
        }
    }

    private static void check(String counter, int now) {
        for (Goal g : GOALS) {
            if (g.counter.equals(counter) && now >= g.need && !Extras.get().achievements.containsKey(g.name)) {
                Extras.get().achievements.put(g.name, System.currentTimeMillis());
                AlertBanner.show("\u00a76" + g.name, "\u00a7eAchievement: \u00a7f" + g.text, 1.8F);
                Chat.info("\u00a76\u00a7lAchievement! \u00a7e" + g.name + " \u00a77- " + g.text);
            }
        }
    }

    public static void onRun(RunStats.Run r) {
        add("runs", 1);
        if (r.floor.startsWith("T")) {
            return;
        }
        if (Config.get().achievements && r.deaths > 0) {
            Extras.get().counts.put("deathless", 0);
        } else {
            add("deathless", 1);
        }
        add("splus", r.score >= 300 ? 1 : 0);
        add("secrets", r.secrets);
        add("fast", r.ms < 300_000 ? 1 : 0);
    }

    public static void open() {
        ListScreen.open("Achievements", "Only on your computer.", () -> GOALS.stream().map(g -> {
            boolean done = Extras.get().achievements.containsKey(g.name);
            int now = Math.min(g.need, Extras.get().counts.getOrDefault(g.counter, 0));
            return new ListScreen.Row(new ItemStack(done ? Items.DIAMOND : Items.COAL), (done ? "\u00a7a" : "\u00a7f") + g.name, "\u00a77" + g.text,
                    done ? "\u00a7a\u2714" : "\u00a77" + now + "/" + g.need, null);
        }).toList());
    }
}
