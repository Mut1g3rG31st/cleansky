package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.mixin.PlayerTabOverlayAccessor;
import dev.cleansky.util.AlertBanner;
import dev.cleansky.util.ScoreboardUtil;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Timer HUD (user request, <b>not in the original</b>): booster cookie and God Potion (text below the tab list), forge slots (tab
 * list widget, only shown on some islands, so the end times are remembered) and the next events, computed from the SkyBlock calendar.
 * The server only names big units ("3d 4h"), so those are the least time left until the text changes. Read-only.
 */
public final class Timers {
    private static final String TIME = "((?:\\d+\\s*(?:d|h|m|s)[a-z]*[ ,]*)+)";
    private static final Pattern COOKIE = Pattern.compile("Cookie Buff:?\\s*" + TIME, Pattern.CASE_INSENSITIVE);
    private static final Pattern POTION = Pattern.compile("God Potion(?: active!)?:?\\s*" + TIME, Pattern.CASE_INSENSITIVE);
    private static final Pattern FORGE = Pattern.compile("^(\\d)\\)\\s*(.+?)(?::\\s*(.+))?$");
    private static final Pattern UNIT = Pattern.compile("(\\d+)\\s*([dhms])", Pattern.CASE_INSENSITIVE);
    /** Start of SkyBlock year 1; a day lasts 20 minutes, a month 31 days, a year 12 months. */
    private static final long EPOCH = 1_560_275_700_000L;
    private static final long DAY = 1_200_000L;
    private static final long YEAR = DAY * 31 * 12;
    private static final long HOUR = 3_600_000L;

    /** Month counted from 0 = Early Spring. */
    private record Event(String name, int month, int day, int days) {}

    private static final List<Event> EVENTS = List.of(new Event("\u00a7bTraveling Zoo", 3, 1, 3), new Event("\u00a7bTraveling Zoo", 9, 1, 3),
            new Event("\u00a76Spooky Festival", 7, 29, 3), new Event("\u00a7cSeason of Jerry", 11, 24, 3), new Event("\u00a7dNew Year", 11, 29, 3));

    /** @param end when it is over or, for events, when it starts */
    record Row(String name, long end, String done) {}

    private static int ticks;
    private static long lastCheck;

    private Timers() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++ticks % 20 != 0 || mc.player == null || !ScoreboardUtil.inSkyblock() || !Config.get().timerHud && !Config.get().timerAlerts) {
                return;
            }
            Component footer = ((PlayerTabOverlayAccessor) mc.gui.hud.getTabList()).cleanSky$footer();
            read(footer == null ? "" : footer.getString().replaceAll("\u00a7.", ""), TabList.lines(), System.currentTimeMillis());
            alerts();
        });
        MovableHud.register("timers", "Timers", (gw, gh) -> new int[] {4, 60, 150, 90}, (ctx, delta) -> {
            if (!Config.get().timerHud || !ScoreboardUtil.inSkyblock()) {
                return;
            }
            var font = Minecraft.getInstance().font;
            long now = System.currentTimeMillis();
            int y = 60;
            for (Row r : rows(now)) {
                ctx.text(font, r.name + "\u00a77: " + (r.end <= now ? r.done : "\u00a7f" + format(r.end - now)), 4, y, 0xFFFFFFFF);
                y += 10;
            }
        });
    }

    static List<Row> rows(long now) {
        List<Row> out = new ArrayList<>();
        Map<String, Long> ends = Config.get().timerEnds;
        if (ends.containsKey("cookie")) {
            out.add(new Row("\u00a76Cookie", ends.get("cookie"), "\u00a7cexpired"));
        }
        if (ends.containsKey("potion")) {
            out.add(new Row("\u00a7cGod Potion", ends.get("potion"), "\u00a7cexpired"));
        }
        ends.forEach((name, end) -> {
            if (name.startsWith("forge")) {
                out.add(new Row("\u00a7e" + name.substring(name.indexOf(' ') + 1), end, "\u00a7aready"));
            }
        });
        if (Config.get().timerEvents) {
            // the auction starts at xx:55 every hour
            long auction = Math.floorDiv(now + 5 * 60_000L, HOUR) * HOUR + 55 * 60_000L;
            out.add(new Row("\u00a75Dark Auction", auction, ""));
            List<Row> events = new ArrayList<>();
            for (Event e : EVENTS) {
                long offset = (e.month * 31L + e.day - 1) * DAY;
                long start = EPOCH + Math.floorDiv(now - EPOCH, YEAR) * YEAR + offset;
                long end = start + e.days * DAY;
                if (now >= start && now < end) {
                    events.add(new Row(e.name, start, "\u00a7anow \u00a77(" + format(end - now) + ")"));
                } else {
                    events.add(new Row(e.name, now >= end ? start + YEAR : start, ""));
                }
            }
            events.sort(java.util.Comparator.comparingLong(Row::end));
            out.addAll(events.subList(0, 3));
        }
        return out;
    }

    static void read(String footer, List<String> tab, long now) {
        Map<String, Long> ends = Config.get().timerEnds;
        String all = footer + "\n" + String.join("\n", tab);
        boolean changed = store(ends, "cookie", COOKIE.matcher(all), now) | store(ends, "potion", POTION.matcher(all), now);
        int at = -1;
        for (int i = 0; i < tab.size(); i++) {
            if (tab.get(i).trim().startsWith("Forges")) {
                at = i;
            }
        }
        for (int i = at + 1; at >= 0 && i < tab.size(); i++) {
            Matcher m = FORGE.matcher(tab.get(i).trim());
            if (!m.matches()) {
                break;
            }
            String slot = "forge" + m.group(1) + " ";
            String key = slot + m.group(2);
            boolean empty = m.group(3) == null;
            changed |= ends.keySet().removeIf(k -> k.startsWith(slot) && (empty || !k.equals(key)));
            if (!empty && m.group(3).toLowerCase(java.util.Locale.ROOT).startsWith("ready")) {
                if (ends.getOrDefault(key, Long.MAX_VALUE) > now) {
                    ends.put(key, now);
                    changed = true;
                }
            } else if (!empty) {
                changed |= store(ends, key, Pattern.compile(TIME).matcher(m.group(3)), now);
            }
        }
        if (changed) {
            Config.save();
        }
    }

    /** Keeps the known end while the text still fits it; "17h" means 17:00 to 17:59. */
    private static boolean store(Map<String, Long> ends, String key, Matcher text, long now) {
        if (!text.find()) {
            return false;
        }
        long left = 0;
        long smallest = 1000;
        Matcher m = UNIT.matcher(text.group(1));
        while (m.find()) {
            smallest = switch (Character.toLowerCase(m.group(2).charAt(0))) {
                case 'd' -> 86_400_000L;
                case 'h' -> HOUR;
                case 'm' -> 60_000L;
                default -> 1000L;
            };
            left += Long.parseLong(m.group(1)) * smallest;
        }
        Long old = ends.get(key);
        if (old != null && old - now >= left - 2000 && old - now <= left + smallest + 2000) {
            return false;
        }
        ends.put(key, now + left);
        return true;
    }

    private static void alerts() {
        long now = System.currentTimeMillis();
        if (Config.get().timerAlerts && lastCheck != 0) {
            Config.get().timerEnds.forEach((name, end) -> {
                boolean forge = name.startsWith("forge");
                long at = forge ? end : end - 10 * 60_000L;
                if (at > lastCheck && at <= now) {
                    AlertBanner.show(forge ? "\u00a7aForge ready" : name.equals("cookie") ? "\u00a76Booster Cookie" : "\u00a7cGod Potion",
                            forge ? "\u00a7f" + name.substring(name.indexOf(' ') + 1) : "\u00a77runs out in 10 minutes", 1);
                }
            });
        }
        lastCheck = now;
    }

    static String format(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s >= 86_400) {
            return s / 86_400 + "d " + s % 86_400 / 3600 + "h";
        }
        return s >= 3600 ? s / 3600 + "h " + s % 3600 / 60 + "m" : s >= 60 ? s / 60 + "m " + s % 60 + "s" : s + "s";
    }
}
