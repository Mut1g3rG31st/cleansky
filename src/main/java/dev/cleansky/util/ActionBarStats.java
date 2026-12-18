package dev.cleansky.util;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads current/max Vitality from Hypixel's action bar (the line above the hotbar). Same regex as
 * the reference mod's ActionBarUtil (number / number followed by the vitality glyph U+E028).
 * Read-only: it looks at the message and always lets it through.
 */
public final class ActionBarStats {
    private static final String DECIMAL = "(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]+)?";
    private static final Pattern VITALITY = Pattern.compile(
            "(?<![0-9.,/+-])(" + DECIMAL + ")\\s*/\\s*(" + DECIMAL + ")\\s*[\ue028]");
    private static final Pattern COLOR = Pattern.compile("\u00a7.");

    private static Double currentVitality;
    private static long updatedAtNanos;

    private ActionBarStats() {}

    public static void init() {
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (overlay) {
                String text = COLOR.matcher(message.getString()).replaceAll("");
                Matcher m = VITALITY.matcher(text);
                if (m.find()) {
                    try {
                        currentVitality = Double.parseDouble(m.group(1).replace(",", ""));
                        updatedAtNanos = System.nanoTime();
                    } catch (NumberFormatException ignored) {
                        // keep last known value
                    }
                }
            }
            return true;
        });
    }

    /** Last seen vitality, or null if none seen in the last 2 seconds (same freshness rule as the original). */
    public static Double currentVitality() {
        if (currentVitality == null || System.nanoTime() - updatedAtNanos > 2_000_000_000L) {
            return null;
        }
        return currentVitality;
    }

    public static long updatedAtNanos() {
        return updatedAtNanos;
    }
}
