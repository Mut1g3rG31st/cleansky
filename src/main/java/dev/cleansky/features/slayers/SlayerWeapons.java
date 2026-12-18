package dev.cleansky.features.slayers;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Weapons the Slayer Clicker reacts to - same list and name matching as the reference mod's SlayerWeapons. */
public final class SlayerWeapons {
    public static final List<String> NAMES = List.of("Atomsplit Katana", "Deathripper Dagger", "Edible Mace",
            "Firedust Dagger", "Halberd of the Shredded", "Jinxed Voodoo Doll", "Juju Shortbow", "Kindlebane Dagger",
            "Mawdredge Dagger", "Mosquito Shortbow", "Pooch Sword", "Pyrochaos Dagger", "Reaper Falchion", "Reaper Scythe",
            "Recluse Fang", "Revenant Falchion", "Scorpion Foil", "Shaman Sword", "Silver-Laced Karambit",
            "Silver-Twist Karambit", "Sinseeker Scythe", "Spider Shortbow", "Steak Stake", "Sting",
            "Super Sharp 'n Stabby Steak Stake", "Tarantula Fang", "Terminator", "Twilight Dagger", "Voidedge Katana",
            "Voidwalker Katana", "Voodoo Doll", "Vorpal Katana");
    private static final Pattern FORMATTING = Pattern.compile("[\u00a7\ufffd][0-9A-FK-ORX]", Pattern.CASE_INSENSITIVE);
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern TRAILING_STARS = Pattern.compile("[\\s\u272a\u2605\u2726\u269a]+$");
    private static final List<String> ACCEPTED = new ArrayList<>();

    static {
        List<String> all = new ArrayList<>(NAMES);
        all.addAll(List.of("Axe of the Shredded", "Halbred of the Shredded", "Scorpion Bow", "Mosquito Bow"));
        for (String n : all) {
            ACCEPTED.add(normalize(n));
        }
    }

    private SlayerWeapons() {}

    private static String normalize(String name) {
        String s = SPACES.matcher(FORMATTING.matcher(name).replaceAll("")).replaceAll(" ").replace('\u2019', '\'').trim();
        return s.toLowerCase(Locale.ROOT);
    }

    /** Exact name, or a reforged name ending in " <weapon>", ignoring color codes and trailing stars. */
    public static boolean matches(String name) {
        String plain = TRAILING_STARS.matcher(normalize(name)).replaceAll("").stripTrailing();
        for (String a : ACCEPTED) {
            if (plain.equals(a) || plain.endsWith(" " + a)) {
                return true;
            }
        }
        return false;
    }
}
