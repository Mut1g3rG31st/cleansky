package dev.cleansky.features.dungeons.puzzles;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

/** Reads a built-in puzzle data file (same JSON files as the reference mod) from the mod's own jar. */
final class PuzzleData {
    private PuzzleData() {}

    static JsonElement load(String file) {
        InputStream in = PuzzleData.class.getResourceAsStream("/assets/cleansky/dungeons/puzzles/" + file);
        if (in == null) {
            throw new IllegalStateException("Missing built-in puzzle data " + file);
        }
        try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(r);
        } catch (Exception ex) {
            throw new IllegalStateException("Broken built-in puzzle data " + file, ex);
        }
    }

    static void chat(String message) {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player != null) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§b[CleanSky] §r" + message));
        }
    }
}
