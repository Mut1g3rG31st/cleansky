package dev.cleansky.features.custommobesp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Config;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The Custom Mob ESP list (name filter + hex color), stored as JSON in the CleanSky config.
 * Same limits and normalisation as the reference mod's CustomMobEspStore: max 100 entries,
 * names max 64 chars (trimmed, whitespace collapsed, unique ignoring case), colors #RRGGBB,
 * default #FF5555.
 */
public final class CustomMobEspStore {
    public static final String DEFAULT_COLOR = "#FF5555";
    public static final int MAX_NAME_LENGTH = 64;
    public static final int MAX_ENTRIES = 100;

    public record Definition(String name, String color) {}
    public enum AddResult { ADDED, EMPTY, TOO_LONG, DUPLICATE, FULL }

    private static volatile List<Definition> entries = List.of();
    private static String loadedSource;

    private CustomMobEspStore() {}

    public static List<Definition> snapshot() {
        ensureLoaded();
        return entries;
    }

    public static synchronized AddResult add(String rawName) {
        ensureLoaded();
        String name = normalizeName(rawName);
        if (name.isEmpty()) {
            return AddResult.EMPTY;
        }
        if (name.length() > MAX_NAME_LENGTH) {
            return AddResult.TOO_LONG;
        }
        for (Definition d : entries) {
            if (d.name().equalsIgnoreCase(name)) {
                return AddResult.DUPLICATE;
            }
        }
        if (entries.size() >= MAX_ENTRIES) {
            return AddResult.FULL;
        }
        List<Definition> next = new ArrayList<>(entries);
        next.add(new Definition(name, DEFAULT_COLOR));
        set(next);
        return AddResult.ADDED;
    }

    public static synchronized Definition removeAt(int index) {
        ensureLoaded();
        if (index < 0 || index >= entries.size()) {
            return null;
        }
        List<Definition> next = new ArrayList<>(entries);
        Definition removed = next.remove(index);
        set(next);
        return removed;
    }

    public static synchronized boolean updateColor(int index, String rawColor) {
        ensureLoaded();
        if (index < 0 || index >= entries.size()) {
            return false;
        }
        String color = normalizeColor(rawColor);
        Definition current = entries.get(index);
        if (current.color().equals(color)) {
            return false;
        }
        List<Definition> next = new ArrayList<>(entries);
        next.set(index, new Definition(current.name(), color));
        set(next);
        return true;
    }

    /** True if the text is a full #RRGGBB / RRGGBB color (for live validation in the editor). */
    public static boolean isValidColor(String raw) {
        String clean = raw.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        return clean.matches("(?i)[0-9A-F]{6}");
    }

    public static int rgb(String color) {
        try {
            return Integer.parseInt(color.startsWith("#") ? color.substring(1) : color, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return 0xFFFFFF;
        }
    }

    private static void set(List<Definition> next) {
        entries = List.copyOf(next);
        JsonArray arr = new JsonArray();
        for (Definition d : entries) {
            JsonObject o = new JsonObject();
            o.addProperty("name", normalizeName(d.name()));
            o.addProperty("color", normalizeColor(d.color()));
            arr.add(o);
        }
        loadedSource = arr.toString();
        Config.get().customMobEspEntriesJson = loadedSource;
        Config.save();
    }

    private static synchronized void ensureLoaded() {
        String raw = Config.get().customMobEspEntriesJson;
        if (raw != null && raw.equals(loadedSource)) {
            return;
        }
        List<Definition> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try {
            for (JsonElement el : JsonParser.parseString(raw == null ? "[]" : raw).getAsJsonArray()) {
                if (!el.isJsonObject() || out.size() >= MAX_ENTRIES) {
                    continue;
                }
                JsonObject o = el.getAsJsonObject();
                String name = o.has("name") ? normalizeName(o.get("name").getAsString()) : "";
                if (name.isEmpty() || name.length() > MAX_NAME_LENGTH || !seen.add(name.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                String color = o.has("color") ? normalizeColor(o.get("color").getAsString()) : DEFAULT_COLOR;
                out.add(new Definition(name, color));
            }
        } catch (RuntimeException ignored) {
            // broken JSON: empty list, like the original
        }
        entries = List.copyOf(out);
        loadedSource = raw;
    }

    static String normalizeName(String raw) {
        return raw.trim().replaceAll("\\s+", " ");
    }

    static String normalizeColor(String raw) {
        String clean = raw.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        clean = clean.toUpperCase(Locale.ROOT);
        return clean.matches("[0-9A-F]{6}") ? "#" + clean : DEFAULT_COLOR;
    }
}
