package dev.cleansky.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the tab list (display names, colour codes stripped) in the order the game shows it (same sort as
 * vanilla's PlayerTabOverlay: tab-list order, spectators last, team name, profile name), so "the line after
 * X" works. Read-only.
 */
public final class TabList {
    private TabList() {}

    /** A tab line and the entry it belongs to (Hypixel gives a player's row that player's head). */
    public record Row(String line, PlayerInfo info) {}

    private static List<String> cached = List.of();
    private static List<Row> cachedRows = List.of();
    private static Object cachedConnection;
    private static long cachedAt;

    /** Tab lines in display order, cached for one tick (50 ms). The list is unmodifiable. */
    public static List<String> lines() {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        if (mc.getConnection() == cachedConnection && now - cachedAt < 50_000_000L) {
            return cached;
        }
        cachedRows = List.copyOf(read(mc));
        cached = cachedRows.stream().map(Row::line).toList();
        cachedConnection = mc.getConnection();
        cachedAt = now;
        return cached;
    }

    /** Like {@link #lines()}, with the entries. */
    public static List<Row> rows() {
        lines();
        return cachedRows;
    }

    private static List<Row> read(Minecraft mc) {
        List<Row> out = new ArrayList<>();
        if (mc.getConnection() == null) {
            return out;
        }
        List<PlayerInfo> infos = new ArrayList<>(mc.getConnection().getListedOnlinePlayers());
        infos.sort(java.util.Comparator.<PlayerInfo>comparingInt(i -> -i.getTabListOrder())
                .thenComparingInt(i -> i.getGameMode() == net.minecraft.world.level.GameType.SPECTATOR ? 1 : 0)
                .thenComparing(i -> i.getTeam() != null ? i.getTeam().getName() : "")
                .thenComparing(i -> i.getProfile().name(), String::compareToIgnoreCase));
        for (PlayerInfo info : infos) {
            Component d = info.getTabListDisplayName();
            if (d != null) {
                String s = d.getString().replaceAll("\u00a7.", "").trim();
                if (!s.isEmpty()) {
                    out.add(new Row(s, info));
                }
            }
        }
        return out;
    }

    /** First group of the first line matching {@code pattern}, or null. */
    public static String find(Pattern pattern) {
        for (String line : lines()) {
            Matcher m = pattern.matcher(line);
            if (m.find()) {
                return m.group(1);
            }
        }
        return null;
    }
}
