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

    public static List<String> getSidebarLines() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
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
}
