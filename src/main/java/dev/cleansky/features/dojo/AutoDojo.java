package dev.cleansky.features.dojo;

import dev.cleansky.Config;
import dev.cleansky.util.MenuText;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dojo challenge detection and a live status HUD (points, time bank, elapsed time). Modeled on the
 * reference mod's AutoDojo: same scoreboard-based detection ("Dojo Arena" on the sidebar), same chat
 * trigger ("Test of ... OBJECTIVES" naming one of the 5 trackable challenges, "Your Rank:" to reset),
 * same six challenges and the same points/time-bank regexes.
 *
 * This is the framework only - no discipline plays itself yet. That's the next milestones, smallest
 * first (Mastery, then Discipline, then the two biggest: Force and Swiftness).
 *
 * Simplifications vs. the reference mod: the HUD sits at a fixed spot (no drag-to-reposition system
 * here), and there's no TPS line (the original reads that from a separate "Melody" feature this
 * project doesn't have yet).
 */
public final class AutoDojo {
    public enum Challenge {
        FORCE("Force"), STAMINA("Stamina"), MASTERY("Mastery"),
        DISCIPLINE("Discipline"), SWIFTNESS("Swiftness"), CONTROL("Control");

        private final String keyphrase;

        Challenge(String keyphrase) {
            this.keyphrase = keyphrase;
        }

        public String keyphrase() {
            return keyphrase;
        }
    }

    private static final Pattern POINTS = Pattern.compile("Points:\\s*(-?[\\d,]+)(?:\\s*\\([^)]+\\))?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_BANK = Pattern.compile(
            "(?:Time|Time Bank):\\s*([0-9]+(?:\\.[0-9]+)?s?)(?:\\s*\\(([+-]?[0-9]+(?:\\.[0-9]+)?s?)\\))?",
            Pattern.CASE_INSENSITIVE);
    private static final int SCAN_TIMEOUT_TICKS = 60;

    private static boolean dojoActive;
    private static Challenge currentChallenge;
    private static int scanTimer;
    private static long challengeStartedAtMs;

    /** Test arenas only ({@link SwiftnessTestArena}, {@link DojoTestArena}): challenge runs without the Hypixel sidebar. */
    private static boolean simulated;
    private static int simulatedPing;
    private static List<String> simulatedLines = List.of();

    private AutoDojo() {}

    /** Pretends the challenge is running (singleplayer test arena, not in the original). */
    static void startSimulation(Challenge challenge) {
        reset();
        simulated = true;
        dojoActive = true;
        currentChallenge = challenge;
        challengeStartedAtMs = System.currentTimeMillis();
    }

    static void setSimulatedLines(List<String> lines) {
        simulatedLines = lines;
    }

    /** Delay a test arena simulates, so the macros can allow for it like for a real ping. */
    static void setSimulatedPing(int ms) {
        simulatedPing = ms;
    }

    /** Ping in ms, 0 if unknown. */
    static int ping() {
        if (simulated) {
            return simulatedPing;
        }
        Minecraft mc = Minecraft.getInstance();
        var info = mc.getConnection() == null || mc.player == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 0 : Math.max(info.getLatency(), dev.cleansky.util.Ping.ms()); // Hypixel's tab list says about 1 ms
    }

    /** The sidebar, or what a test arena shows instead. */
    static List<String> scoreLines() {
        return simulated ? simulatedLines : ScoreboardUtil.getSidebarLines();
    }

    static void stopSimulation() {
        if (simulated) {
            reset();
        }
    }

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> reset());
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> onChatMessage(message.getString()));
        ClientTickEvents.END_CLIENT_TICK.register(AutoDojo::tick);
        dev.cleansky.gui.MovableHud.register("dojo_hud", "Dojo HUD", (gw, gh) -> new int[] {6, 6, 140, 60}, AutoDojo::render);
    }

    public static boolean isDojoActive() {
        return dojoActive;
    }

    public static Challenge currentChallenge() {
        return currentChallenge;
    }

    /** True while this specific challenge is the one currently detected as active. */
    public static boolean isChallengeActive(Challenge challenge) {
        return dojoActive && currentChallenge == challenge;
    }

    /** True if a menu/inventory screen is open, so automation should pause rather than click blindly. */
    public static boolean isAutomationBlockedByScreen() {
        return Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?>;
    }

    private static String subtitle = "";

    /** Small status line a discipline can show under the Dojo HUD (e.g. "Sneak to pause"). */
    public static void setSubtitle(String text) {
        subtitle = text;
    }

    public static String getSubtitle() {
        return subtitle;
    }

    private static void reset() {
        simulated = false;
        simulatedLines = List.of();
        simulatedPing = 0;
        dojoActive = false;
        currentChallenge = null;
        scanTimer = 0;
        challengeStartedAtMs = 0L;
        subtitle = "";
    }

    private static void onChatMessage(String text) {
        if (simulated || !Config.get().dojoChallengeTracking) {
            return;
        }
        if (MenuText.normalize(text).contains("test of") && text.toUpperCase(Locale.ROOT).contains("OBJECTIVES")) {
            for (Challenge challenge : Challenge.values()) {
                if (challenge != Challenge.STAMINA && MenuText.normalize(text).contains(challenge.keyphrase().toLowerCase(Locale.ROOT))) {
                    currentChallenge = challenge;
                    scanTimer = SCAN_TIMEOUT_TICKS;
                    dojoActive = false;
                    challengeStartedAtMs = 0L;
                    break;
                }
            }
        } else if (text.contains("Your Rank:")) {
            reset();
        }
    }

    private static boolean scoreboardShowsDojoArena() {
        for (String line : ScoreboardUtil.getSidebarLines()) {
            if (line.toLowerCase(Locale.ROOT).contains("dojo arena")) {
                return true;
            }
        }
        return false;
    }

    private static void tick(Minecraft mc) {
        if (simulated) {
            return;
        }
        if (!Config.get().dojoChallengeTracking) {
            reset();
            return;
        }
        boolean arenaPresent = scoreboardShowsDojoArena();
        if (scanTimer > 0) {
            scanTimer--;
            if (arenaPresent) {
                dojoActive = true;
                challengeStartedAtMs = System.currentTimeMillis();
                scanTimer = 0;
            } else if (scanTimer == 0) {
                reset();
            }
        }
        if (dojoActive && !arenaPresent) {
            reset();
        }
    }

    private static String points() {
        for (String line : scoreLines()) {
            Matcher m = POINTS.matcher(line);
            if (m.find()) {
                return m.group(1).replace(",", "");
            }
        }
        return "?";
    }

    private static String timeBank() {
        for (String line : scoreLines()) {
            Matcher m = TIME_BANK.matcher(line);
            if (m.find()) {
                String value = m.group(1);
                return value.toLowerCase(Locale.ROOT).endsWith("s") ? value : value + "s";
            }
        }
        return "?";
    }

    private static String elapsed() {
        if (challengeStartedAtMs <= 0L) {
            return "0:00";
        }
        long seconds = Math.max(0L, (System.currentTimeMillis() - challengeStartedAtMs) / 1000L);
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    private static void render(GuiGraphicsExtractor context, DeltaTracker deltaTracker) {
        if (!(Config.get().dojoChallengeTracking || simulated) || !dojoActive || currentChallenge == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String title = "\u00a7bDojo: \u00a7f" + currentChallenge.keyphrase();
        String line2 = "\u00a77Time elapsed: \u00a7f" + elapsed();
        String line3 = "\u00a77Points: \u00a7f" + points();
        String line4 = currentChallenge == Challenge.CONTROL ? "\u00a77Time Bank: \u00a7f" + timeBank() : null;
        String line5 = subtitle.isEmpty() ? null : subtitle;

        int x = 6;
        int y = 6;
        int rowH = mc.font.lineHeight + 2;
        List<String> lines = new ArrayList<>(List.of(title, line2, line3));
        if (line4 != null) {
            lines.add(line4);
        }
        if (line5 != null) {
            lines.add(line5);
        }
        int width = 0;
        for (String line : lines) {
            width = Math.max(width, mc.font.width(line));
        }
        width += 10;
        int height = 6 + lines.size() * rowH;
        context.fill(x, y, x + width, y + height, 0x90000000);
        for (int i = 0; i < lines.size(); i++) {
            context.text(mc.font, lines.get(i), x + 5, y + 4 + i * rowH, 0xFFFFFFFF);
        }
    }
}
