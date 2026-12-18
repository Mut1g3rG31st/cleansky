package dev.cleansky.features.slayers;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the nametag lines above a slayer boss - same names and regexes as the reference mod's SlayerBossLabels. */
public final class SlayerBossLabels {
    public static final Set<String> BOSS_NAMES = Set.of("Revenant Horror", "Atoned Horror", "Tarantula Broodfather",
            "Conjoined Brood", "Sven Packmaster", "Voidgloom Seraph", "Inferno Demonlord", "Bloodfiend");
    private static final Pattern COLOR = Pattern.compile("\u00a7.");
    private static final Pattern OWNER = Pattern.compile("^([A-Za-z0-9_]{1,16})'s?\\s+SLAYER BOSS$", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEGACY_OWNER = Pattern.compile("^Spawned by:\\s*(?:\\[[^]]+]\\s*)?([A-Za-z0-9_]{1,16})$", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIMER = Pattern.compile("^\\d{1,2}:\\d{2}$");
    private static final Pattern HEALTH = Pattern.compile("([0-9][0-9.,]*)(?:[kKmMbB])?\\s*[\u2764\u2665]|([0-9]+)\\s+Hits", Pattern.CASE_INSENSITIVE);

    /** Timer line (may be null) and the boss name/health line, both with color codes. */
    public record Lines(String timeColored, String bottomColored) {}

    private SlayerBossLabels() {}

    public static String plain(String text) {
        return COLOR.matcher(text).replaceAll("").replace('\u2019', '\'').trim();
    }

    public static String ownerName(String text) {
        String value = plain(text);
        Matcher m = OWNER.matcher(value);
        if (m.matches()) {
            return m.group(1);
        }
        m = LEGACY_OWNER.matcher(value);
        return m.matches() ? m.group(1) : null;
    }

    public static boolean isTimer(String text) {
        return TIMER.matcher(plain(text)).matches();
    }

    public static boolean isBossLine(String text) {
        String value = plain(text);
        String lower = value.toLowerCase(Locale.ROOT);
        boolean named = false;
        for (String n : BOSS_NAMES) {
            if (lower.contains(n.toLowerCase(Locale.ROOT))) {
                named = true;
                break;
            }
        }
        return named && HEALTH.matcher(value).find();
    }

    public static boolean isZeroHealth(String text) {
        Matcher m = HEALTH.matcher(plain(text));
        if (!m.find()) {
            return false;
        }
        String num = m.group(1) != null && !m.group(1).isEmpty() ? m.group(1) : m.group(2);
        try {
            return Double.parseDouble(num.replace(",", "")) == 0.0;
        } catch (NumberFormatException | NullPointerException e) {
            return false;
        }
    }

    /** The boss lines for a body, but only if one of them says it is your boss; null if dead or not yours. */
    public static Lines select(String playerName, List<String> lines) {
        boolean mine = false;
        for (String l : lines) {
            String owner = ownerName(l);
            if (owner != null && owner.equalsIgnoreCase(playerName)) {
                mine = true;
                break;
            }
        }
        if (!mine) {
            return null;
        }
        String bottom = null;
        for (String l : lines) {
            if (isBossLine(l)) {
                bottom = l;
                break;
            }
        }
        if (bottom == null || isZeroHealth(bottom)) {
            return null;
        }
        String timer = null;
        for (String l : lines) {
            if (isTimer(l)) {
                timer = l;
                break;
            }
        }
        return new Lines(timer, bottom);
    }

    public static String display(Lines lines) {
        return lines.timeColored() != null
                ? "\u00a7c(" + plain(lines.timeColored()) + ")\u00a7r " + lines.bottomColored()
                : lines.bottomColored();
    }
}
