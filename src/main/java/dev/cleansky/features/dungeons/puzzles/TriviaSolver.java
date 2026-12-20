package dev.cleansky.features.dungeons.puzzles;

import com.google.gson.JsonElement;
import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.MenuText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Trivia (Quiz) Solver: highlights the correct answer block and says "a/b/c is the correct answer!"
 * 500 ms after the question. Port of the reference mod's TriviaSolver: same answer file, same option
 * blocks (A 20/70/6, B 15/70/9, C 10/70/6 in room coordinates), "What SkyBlock year is it?" computed
 * from the clock. Fill 0.48, outline 1.0 (0.022), green.
 *
 * <p>Fixes over the original (user report "doesn't know all answers"): an answer may list several candidates
 * (the first that appears among the options wins). The longest matching question wins (not the first one in the file), and when several option
 * lines match, the best-ranked answer wins (not the last line). If the room scan hasn't recognised the Quiz room,
 * Oruo's chat lines start the solver anyway (chat answer only; the block needs the room's rotation).
 */
public final class TriviaSolver {
    private static final int[][] POS = {{20, 70, 6}, {15, 70, 9}, {10, 70, 6}};
    private static Map<String, List<String>> answers;
    private static List<String> expectedAnswers;
    private static int correctOption = -1;
    private static int correctRank = Integer.MAX_VALUE;
    private static long chatTriviaUntil;
    private static String lastUnknown;
    private static boolean inTrivia;
    private static long announceAfterMillis;
    private static boolean announcementSent;

    private TriviaSolver() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (Config.get().triviaSolver) {
                DungeonRooms.Room room = DungeonRooms.current();
                inTrivia = (room != null && "puzzle".equals(room.type()) && "Quiz".equals(room.name()))
                        || System.currentTimeMillis() < chatTriviaUntil;
                if (!inTrivia) {
                    resetAnswers();
                } else {
                    announceIfReady();
                }
            } else if (inTrivia) {
                inTrivia = false;
                resetAnswers();
            }
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> handleMessage(message.getString()));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> handleMessage(message.getString()));
        WorldRender.register(frame -> {
            if (!Config.get().triviaSolver || !inTrivia || correctOption < 0) {
                return;
            }
            DungeonRooms.Room room = DungeonRooms.current();
            if (room == null || !room.hasRotation()) {
                return;
            }
            int[] rel = POS[correctOption];
            int[] world = room.fromComp(rel[0], rel[2]);
            AABB box = new AABB(new BlockPos(world[0], rel[1], world[1]));
            Esp.box(frame, box, 0F, 1F, 0F, 0.48F, 1.0F, Config.get().dungeonESPThroughWalls, 0.022F, true);
        });
    }

    /** Ⓐⓐ / Ⓑⓑ / Ⓒⓒ to 0/1/2, else -1. */
    private static int option(char c) {
        return switch (c) {
            case '\u24B6', '\u24D0' -> 0;
            case '\u24B7', '\u24D1' -> 1;
            case '\u24B8', '\u24D2' -> 2;
            default -> -1;
        };
    }

    private static Map<String, List<String>> answers() {
        if (answers == null) {
            Map<String, List<String>> map = new LinkedHashMap<>();
            for (var e : PuzzleData.load("quizAnswers.json").getAsJsonObject().entrySet()) {
                List<String> list = new ArrayList<>();
                for (JsonElement a : e.getValue().getAsJsonArray()) {
                    list.add(a.getAsString());
                }
                map.put(e.getKey(), list);
            }
            answers = map;
        }
        return answers;
    }

    private static void handleMessage(String raw) {
        String message = MenuText.stripColor(raw).trim();
        if (message.startsWith("[STATUE] Oruo the Omniscient:") && Config.get().triviaSolver
                && dev.cleansky.util.ScoreboardUtil.inDungeon()) {
            chatTriviaUntil = System.currentTimeMillis() + 120_000L;
            inTrivia = true;
        }
        if (!inTrivia) {
            return;
        }
        if (message.startsWith("[STATUE] Oruo the Omniscient:") && message.endsWith("correctly!")) {
            if (message.contains("answered the final question")) {
                chatTriviaUntil = 0L;
                inTrivia = false;
                resetAnswers();
            } else if (message.contains("answered Question #")) {
                correctOption = -1;
                correctRank = Integer.MAX_VALUE;
            }
            return;
        }
        int opt = message.isEmpty() ? -1 : option(message.charAt(0));
        if (opt >= 0) {
            if (expectedAnswers == null) {
                return;
            }
            String text = message.substring(1).trim().toLowerCase(Locale.ROOT);
            for (int rank = 0; rank < expectedAnswers.size(); rank++) {
                String a = expectedAnswers.get(rank).toLowerCase(Locale.ROOT);
                if (text.equals(a) || text.endsWith(" " + a) || text.endsWith(a)) {
                    if (rank < correctRank) {
                        correctRank = rank;
                        correctOption = opt;
                    }
                    break;
                }
            }
            return;
        }
        List<String> found = null;
        if (message.equals("What SkyBlock year is it?")) {
            long year = (System.currentTimeMillis() / 1000L - 1560276000L) / 446400L + 1L;
            found = List.of("Year " + year);
        } else {
            String lower = message.toLowerCase(Locale.ROOT);
            int bestLen = -1;
            for (var e : answers().entrySet()) {
                String key = e.getKey().toLowerCase(Locale.ROOT);
                if (lower.contains(key) && key.length() > bestLen) {
                    bestLen = key.length();
                    found = e.getValue();
                }
            }
        }
        if (found == null) {
            if (message.endsWith("?") && message.length() > 12 && !message.contains(":") && !message.startsWith("[") && !message.equals(lastUnknown)) {
                lastUnknown = message;
                PuzzleData.chat("\u00a7cQuiz: unknown question \u00a77\"" + message + "\"\u00a7c \u2013 tell me the answer and I'll add it.");
            }
            return;
        }
        expectedAnswers = found;
        correctOption = -1;
        correctRank = Integer.MAX_VALUE;
        announceAfterMillis = System.nanoTime() / 1_000_000L + 500L;
        announcementSent = false;
    }

    private static void announceIfReady() {
        if (announcementSent || announceAfterMillis == 0L || System.nanoTime() / 1_000_000L < announceAfterMillis || correctOption < 0) {
            return;
        }
        announcementSent = true;
        PuzzleData.chat("§e" + (char) ('a' + correctOption) + " §ais the correct answer!");
    }

    private static void resetAnswers() {
        expectedAnswers = null;
        correctOption = -1;
        correctRank = Integer.MAX_VALUE;
        announceAfterMillis = 0L;
        announcementSent = false;
    }
}
