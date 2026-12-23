package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.Settings;
import dev.cleansky.util.Island;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Setting profiles (user request, <b>not in the original</b>): Default, Dungeon, Slayer and Farming each keep their own switches, numbers and
 * HUD places. What you change belongs to the active profile; a new one starts as a copy. By hand, or automatically by island and
 * slayer quest. Looks (Skins & Camo), texts, keys and the profile settings themselves are shared.
 */
public final class Profiles {
    public static final List<String> NAMES = List.of("Default", "Dungeon", "Slayer", "Farming");
    private static final Set<String> SHARED = Set.of("Profiles", "Settings", "Player Model", "Emotes", "Model Swap", "Kill Effects", "Trails & Aura");
    private static final int WAIT_TICKS = 60;

    /** Saved values; plain fields, part of the config file. */
    public static final class Saved {
        /** "category/name" -> value, 0/1 for switches */
        public Map<String, Integer> values = new HashMap<>();
        public Map<String, String> hudOffsets = new HashMap<>();
        public Map<String, Integer> hudScales = new HashMap<>();
    }

    private static String wanted = "";
    private static int stable;

    private Profiles() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (!Config.get().profilesAuto || mc.player == null || !ScoreboardUtil.inSkyblock()) {
                stable = 0;
                return;
            }
            String now = fitting();
            if (now == null || !now.equals(wanted)) {
                wanted = now == null ? "" : now;
                stable = 0;
            } else if (++stable == WAIT_TICKS && !now.equals(Config.get().profile)) {
                use(now);
            }
        });
    }

    /** The profile for where you are, or null while the island isn't known yet. */
    private static String fitting() {
        String island = Island.current();
        if (ScoreboardUtil.inDungeon() || island.equals("Dungeon Hub") || island.equals("Catacombs")) {
            return "Dungeon";
        }
        if (island.isEmpty()) {
            return null;
        }
        if (island.equals("Garden") || island.equals("The Farming Islands")) {
            return "Farming";
        }
        return ScoreboardUtil.getSidebarLines().stream().anyMatch(l -> l.contains("Slayer Quest")) ? "Slayer" : "Default";
    }

    public static void command(String name) {
        for (String n : NAMES) {
            if (n.equalsIgnoreCase(name)) {
                use(n);
                return;
            }
        }
        Chat.info("\u00a7cProfiles: " + String.join(", ", NAMES));
    }

    public static void use(String name) {
        Config c = Config.get();
        if (!NAMES.contains(name)) {
            return;
        }
        if (name.equals(c.profile)) {
            Chat.info("\u00a77Profile \u00a7a" + name + " \u00a77is already active.");
            return;
        }
        c.profiles.put(c.profile, current());
        Saved to = c.profiles.get(name);
        c.profile = name;
        if (to != null) {
            each((key, setting) -> {
                Integer v = to.values.get(key);
                if (v == null) {
                    return; // newer than the profile
                }
                if (setting instanceof Settings.Toggle t && t.get().getAsBoolean() != (v != 0)) {
                    t.set().accept(v != 0);
                } else if (setting instanceof Settings.IntValue i && i.get().getAsInt() != v) {
                    i.set().accept(Math.max(i.min(), Math.min(i.max(), v)));
                }
            });
            c.hudOffsets.clear();
            c.hudOffsets.putAll(to.hudOffsets);
            c.hudScales.clear();
            c.hudScales.putAll(to.hudScales);
        }
        Config.save();
        Chat.info("\u00a77Profile: \u00a7a" + name + (to == null ? " \u00a77(new, starts as a copy)" : ""));
    }

    private static Saved current() {
        Saved s = new Saved();
        each((key, setting) -> {
            if (setting instanceof Settings.Toggle t) {
                s.values.put(key, t.get().getAsBoolean() ? 1 : 0);
            } else if (setting instanceof Settings.IntValue i) {
                s.values.put(key, i.get().getAsInt());
            }
        });
        s.hudOffsets.putAll(Config.get().hudOffsets);
        s.hudScales.putAll(Config.get().hudScales);
        return s;
    }

    private static void each(java.util.function.BiConsumer<String, Settings.Setting> action) {
        for (var e : Settings.categories().entrySet()) {
            if (SHARED.contains(e.getKey())) {
                continue;
            }
            for (Settings.Setting s : new ArrayList<>(e.getValue())) {
                if (!Settings.locked(e.getKey(), s)) {
                    action.accept(e.getKey() + "/" + s.name(), s);
                }
            }
        }
    }
}
