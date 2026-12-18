package dev.cleansky.util;

import java.util.regex.Pattern;

/** Strips color codes and lowercases, so menu titles/buttons/messages can be compared reliably. */
public final class MenuText {
    private static final Pattern COLOR_CODES = Pattern.compile("\u00a7.");

    private MenuText() {}

    public static String normalize(String raw) {
        return stripColor(raw).toLowerCase();
    }

    /** Like normalize(), but keeps the original case (for displaying text, not just matching it). */
    public static String stripColor(String raw) {
        return COLOR_CODES.matcher(raw).replaceAll("").trim();
    }
}
