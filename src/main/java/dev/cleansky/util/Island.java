package dev.cleansky.util;

import java.util.regex.Pattern;

/** The current SkyBlock island from the tab list ("Area: Hub", "Dungeon: Catacombs"), cached for a second. */
public final class Island {
    private static final Pattern AREA = Pattern.compile("^(?:Area|Dungeon)\\s*:\\s*(.+)$", Pattern.CASE_INSENSITIVE);
    private static String cached = "";
    private static long readAt;

    private Island() {}

    public static String current() {
        long now = System.currentTimeMillis();
        if (now - readAt > 1000) {
            readAt = now;
            String s = TabList.find(AREA);
            cached = s == null ? "" : s.trim();
        }
        return cached;
    }

    public static boolean is(String name) {
        return !name.isEmpty() && current().equalsIgnoreCase(name);
    }
}
