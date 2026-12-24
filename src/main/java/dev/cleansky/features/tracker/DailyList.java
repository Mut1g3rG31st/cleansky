package dev.cleansky.features.tracker;

import dev.cleansky.Config;
import dev.cleansky.features.Extras;
import dev.cleansky.gui.ListScreen;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Daily list (user request, <b>not in the original</b>): your own list of daily tasks to tick off ({@code /cs daily}, click), per profile.
 * Experiments, four commissions and Fetchur are ticked from their chat lines if the list has an entry with that word.
 */
public final class DailyList {
    private static final long HOUR = 3_600_000L;
    private static final Pattern EXPERIMENT = Pattern.compile("^You claimed the (?:Superpairs|Chronomatron|Ultrasequencer) rewards!$");
    private static final Pattern COMMISSION = Pattern.compile("^.+ Commission Complete! Visit the King to claim your rewards!$");
    private static final Pattern FETCHUR = Pattern.compile("^\\[NPC] Fetchur: thanks thats probably what i needed.*", Pattern.CASE_INSENSITIVE);

    private DailyList() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && Config.get().dailyHud) {
                onChat(message.getString().replaceAll("\u00a7.", "").trim());
            }
        });
        MovableHud.register("daily", "Daily list", (gw, gh) -> new int[] {gw - 124, gh - 124, 120, 60}, (ctx, delta) -> {
            if (!Config.get().dailyHud || !ScoreboardUtil.inSkyblock() || ScoreboardUtil.inDungeon()) {
                return;
            }
            List<String> open = items().stream().filter(i -> !done(i)).toList();
            if (open.isEmpty()) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int x = ctx.guiWidth() - 124;
            int y = ctx.guiHeight() - 124;
            ctx.text(font, "\u00a7e\u00a7lToday \u00a77" + left(), x, y, 0xFFFFFFFF);
            for (String i : open) {
                y += 10;
                ctx.text(font, "\u00a77- \u00a7f" + i + progress(i), x, y, 0xFFFFFFFF);
            }
        });
    }

    static void onChat(String text) {
        if (EXPERIMENT.matcher(text).matches()) {
            tick("experiment");
        } else if (FETCHUR.matcher(text).matches()) {
            tick("fetchur");
        } else if (COMMISSION.matcher(text).matches()) {
            String key = Extras.profile() + "commissions:" + day();
            Extras.get().counts.keySet().removeIf(k -> k.contains("|commissions:") && !k.endsWith(":" + day()));
            if (Extras.count(key, 1) >= 4) {
                tick("commission");
            }
        }
    }

    private static String progress(String item) {
        int n = Extras.get().counts.getOrDefault(Extras.profile() + "commissions:" + day(), 0);
        return n > 0 && item.toLowerCase().contains("commission") ? " \u00a77" + Math.min(n, 4) + "/4" : "";
    }

    private static void tick(String word) {
        items().stream().filter(i -> i.toLowerCase().contains(word) && !done(i)).forEach(DailyList::toggle);
    }

    static List<String> items() {
        List<String> out = new ArrayList<>();
        for (String s : Config.get().dailyItems.split(",")) {
            if (!s.isBlank()) {
                out.add(s.trim());
            }
        }
        return out;
    }

    private static long day() {
        return Math.floorDiv(System.currentTimeMillis() - Config.get().dailyResetHour * HOUR, 24 * HOUR);
    }

    private static String left() {
        long ms = (day() + 1) * 24 * HOUR + Config.get().dailyResetHour * HOUR - System.currentTimeMillis();
        return ms / HOUR + "h " + ms % HOUR / 60_000 + "m";
    }

    private static boolean done(String item) {
        return Extras.get().daily.getOrDefault(Extras.profile() + item, -1L) == day();
    }

    private static void toggle(String item) {
        Extras.get().daily.put(Extras.profile() + item, done(item) ? -1L : day());
        Extras.changed();
    }

    public static void open() {
        ListScreen.open("Daily list", "Click to tick off. The entries are in the settings under Tracker.", () -> items().stream()
                .map(i -> new ListScreen.Row(null, (done(i) ? "\u00a7a\u2714 \u00a77" : "\u00a7c\u2718 \u00a7f") + i + progress(i), "", "", () -> toggle(i))).toList());
    }
}
