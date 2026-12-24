package dev.cleansky.features.pv;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** XP tables from the NEU repo (MIT, bundled as leveling.json): skill, runecrafting, social, Catacombs, slayer. */
final class Leveling {
    private static JsonObject data;

    private Leveling() {}

    static JsonObject table() {
        return data();
    }

    private static JsonObject data() {
        if (data == null) {
            try (InputStream in = Leveling.class.getResourceAsStream("/assets/cleansky/leveling.json")) {
                data = in == null ? new JsonObject() : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (Exception e) {
                data = new JsonObject();
            }
        }
        return data;
    }

    /** Level with fraction (e.g. 47.35) from per-level XP steps. */
    private static double fromSteps(JsonArray steps, double xp, int cap) {
        int level = 0;
        for (int i = 0; i < steps.size() && level < cap; i++) {
            double need = steps.get(i).getAsDouble();
            if (xp < need) {
                return level + xp / need;
            }
            xp -= need;
            level++;
        }
        return level;
    }

    static double skill(String skill, double xp) {
        JsonObject d = data();
        int cap = cap(skill);
        String table = switch (skill) {
            case "runecrafting" -> "runecrafting_xp";
            case "social" -> "social";
            case "catacombs" -> "catacombs";
            default -> "leveling_xp";
        };
        if (!d.has(table)) {
            return 0;
        }
        return fromSteps(d.getAsJsonArray(table), xp, cap);
    }

    /** Highest level of a skill ("catacombs" also for the classes). */
    static int cap(String skill) {
        JsonObject d = data();
        return d.has("leveling_caps") && d.getAsJsonObject("leveling_caps").has(skill)
                ? d.getAsJsonObject("leveling_caps").get(skill).getAsInt() : 50;
    }

    /** {progress to the next slayer level 0-1, XP it needs in total (0 = max level)} */
    static double[] slayerNext(String boss, double xp) {
        JsonObject d = data();
        if (!d.has("slayer_xp") || !d.getAsJsonObject("slayer_xp").has(boss)) {
            return new double[] {0, 0};
        }
        double from = 0;
        for (var e : d.getAsJsonObject("slayer_xp").getAsJsonArray(boss)) {
            double need = e.getAsDouble();
            if (xp < need) {
                return new double[] {(xp - from) / (need - from), need};
            }
            from = need;
        }
        return new double[] {1, 0};
    }

    /** Slayer level: thresholds are cumulative. */
    static int slayer(String boss, double xp) {
        JsonObject d = data();
        if (!d.has("slayer_xp") || !d.getAsJsonObject("slayer_xp").has(boss)) {
            return 0;
        }
        JsonArray t = d.getAsJsonObject("slayer_xp").getAsJsonArray(boss);
        int level = 0;
        for (int i = 0; i < t.size(); i++) {
            if (xp >= t.get(i).getAsDouble()) {
                level = i + 1;
            }
        }
        return level;
    }
}
