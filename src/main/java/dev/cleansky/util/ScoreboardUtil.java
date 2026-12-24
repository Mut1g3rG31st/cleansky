package dev.cleansky.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** Reads the sidebar scoreboard's visible lines, color codes stripped. Read-only, no side effects. */
public final class ScoreboardUtil {
    private ScoreboardUtil() {}

    private static List<String> cachedLines = List.of();
    private static Object cachedLevel;
    private static long cachedAt;

    /**
     * Sidebar lines, top to bottom. Cached for one tick (50 ms): many features ask every tick/frame, and
     * the sidebar can't change faster than the server sends it. The list is unmodifiable.
     */
    public static List<String> getSidebarLines() {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        if (mc.level == cachedLevel && now - cachedAt < 50_000_000L) {
            return cachedLines;
        }
        cachedLines = List.copyOf(readSidebarLines(mc.level));
        cachedLevel = mc.level;
        cachedAt = now;
        return cachedLines;
    }

    private static List<String> readSidebarLines(ClientLevel level) {
        if (level == null) {
            return List.of();
        }
        Scoreboard board = level.getScoreboard();
        Objective objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (objective == null) {
            return List.of();
        }
        Collection<PlayerScoreEntry> entries = board.listPlayerScores(objective);
        List<PlayerScoreEntry> ordered = new ArrayList<>(entries);
        ordered.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed());

        List<String> lines = new ArrayList<>(ordered.size());
        for (PlayerScoreEntry entry : ordered) {
            String owner = entry.owner();
            PlayerTeam team = board.getPlayersTeam(owner);
            Component prefix = team != null && team.getPlayerPrefix() != null ? team.getPlayerPrefix() : Component.empty();
            Component suffix = team != null && team.getPlayerSuffix() != null ? team.getPlayerSuffix() : Component.empty();
            MutableComponent visible = Component.empty().append(prefix).append(Component.literal(owner)).append(suffix);
            String clean = MenuText.stripColor(visible.getString());
            if (!clean.isEmpty()) {
                lines.add(clean);
            }
        }
        return lines;
    }

    /** The sidebar's title, color codes stripped, or "" if there is none. */
    public static String getSidebarTitle() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return "";
        }
        Objective objective = mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
        return objective == null ? "" : MenuText.stripColor(objective.getDisplayName().getString());
    }

    /** Same rule as the reference mod's Utils.inSkyblock: "SKYBLOCK" in the sidebar title or any line. */
    public static boolean inSkyblock() {
        if (getSidebarTitle().toUpperCase(java.util.Locale.ROOT).contains("SKYBLOCK")) {
            return true;
        }
        for (String line : getSidebarLines()) {
            if (line.toUpperCase(java.util.Locale.ROOT).contains("SKYBLOCK")) {
                return true;
            }
        }
        return false;
    }

    /** World in which "The Catacombs" was last seen, and its floor; kept until the world changes. */
    private static Object dungeonWorld;
    private static int dungeonWorldFloor = -1;
    private static Object simulatedWorld;
    private static int simulatedFloor;

    /** Practice arena in singleplayer: acts as if this world were a dungeon. @param floor -1 = off */
    public static void simulateDungeon(int floor) {
        simulatedWorld = floor < 0 ? null : net.minecraft.client.Minecraft.getInstance().level;
        simulatedFloor = floor;
    }

    /**
     * Same rule as the reference mod's Utils.inDungeon: a sidebar line contains "The Catacombs". Once seen, it
     * stays true for this world (a dungeon is its own world), so a sidebar that flickers for a moment doesn't
     * hide the map or switch features off mid-run.
     */
    public static boolean inDungeon() {
        Object level = net.minecraft.client.Minecraft.getInstance().level;
        if (level != null && (level == dungeonWorld || level == simulatedWorld)) {
            return true;
        }
        for (String line : getSidebarLines()) {
            if (line.toLowerCase(java.util.Locale.ROOT).contains("the catacombs")) {
                if (level != dungeonWorld) {
                    dungeonWorld = level;
                    dungeonWorldFloor = -1;
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Floor number from the sidebar line "The Catacombs (F7)" / "(M7)" (like the reference mod's map
     * feature): 0 for the Entrance, -1 if not in a dungeon or unknown.
     */
    public static int dungeonFloor() {
        Object level = net.minecraft.client.Minecraft.getInstance().level;
        if (level != null && level == simulatedWorld) {
            return simulatedFloor;
        }
        if (level != null && level == dungeonWorld && dungeonWorldFloor >= 0) {
            return dungeonWorldFloor;
        }
        int floor = readFloor();
        if (floor >= 0 && level != null && inDungeon() && level == dungeonWorld) {
            dungeonWorldFloor = floor;
        }
        return floor;
    }

    private static int readFloor() {
        for (String line : getSidebarLines()) {
            int open = line.indexOf('(');
            int close = line.indexOf(')', open + 1);
            if (line.contains("The Catacombs") && open >= 0 && close > open) {
                String code = line.substring(open + 1, close).trim();
                if (code.equals("E")) {
                    return 0;
                }
                if (code.length() == 2 && (code.charAt(0) == 'F' || code.charAt(0) == 'M') && Character.isDigit(code.charAt(1))) {
                    return code.charAt(1) - '0';
                }
            }
        }
        return -1;
    }
}
