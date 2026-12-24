package dev.cleansky.features.fishing;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Config;
import dev.cleansky.features.tracker.Achievements;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.AlertBanner;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sea creatures (user request, <b>not in the original</b>): how many you caught this session, per hour, and how many since the last
 * rare one, with an alert for rare ones. Chat lines from the SkyHanni-REPO (MIT). Read-only.
 */
public final class CreatureTracker {
    private static final long BREAK = 180_000;

    private record Creature(String name, boolean rare) {}

    private static Map<String, Creature> byLine;
    private static final Map<String, Integer> caught = new HashMap<>();
    private static int total;
    private static int sinceRare;
    private static long active;
    private static long last;
    private static long doubleHook;

    private CreatureTracker() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && (Config.get().creatureHud || Config.get().creatureAlert || Config.get().achievements)) {
                onChat(message.getString().replaceAll("\u00a7.", "").trim());
            }
        });
        MovableHud.register("sea_creatures", "Sea creatures", (gw, gh) -> new int[] {4, 4, 140, 80}, (ctx, delta) -> {
            if (!Config.get().creatureHud || total == 0 || System.currentTimeMillis() - last > 2 * BREAK) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int y = 4;
            ctx.text(font, "\u00a73\u00a7lSea creatures \u00a7f" + total + (active > 60_000 ? " \u00a77(" + Math.round(total * 3_600_000.0 / active) + "/h)" : ""), 4, y, 0xFFFFFFFF);
            ctx.text(font, "\u00a77Since the last rare one: \u00a7f" + sinceRare, 4, y + 10, 0xFFFFFFFF);
            List<Map.Entry<String, Integer>> top = caught.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(6).toList();
            for (int i = 0; i < top.size(); i++) {
                ctx.text(font, "\u00a7f" + top.get(i).getValue() + "x \u00a7b" + top.get(i).getKey(), 4, y + 20 + i * 10, 0xFFFFFFFF);
            }
        });
    }

    private static Map<String, Creature> lines() {
        if (byLine == null) {
            byLine = new HashMap<>();
            try (var in = new InputStreamReader(CreatureTracker.class.getResourceAsStream("/assets/cleansky/sea-creatures.json"), StandardCharsets.UTF_8)) {
                JsonObject all = JsonParser.parseReader(in).getAsJsonObject();
                all.entrySet().forEach(e -> byLine.put(e.getKey(), new Creature(e.getValue().getAsJsonArray().get(0).getAsString(), e.getValue().getAsJsonArray().get(1).getAsInt() == 1)));
            } catch (Exception e) {
                throw new IllegalStateException("Broken built-in sea-creatures.json", e);
            }
        }
        return byLine;
    }

    static void onChat(String text) {
        long now = System.currentTimeMillis();
        if (text.contains("Double Hook!")) {
            doubleHook = now;
            return;
        }
        Creature c = lines().get(text);
        if (c == null) {
            return;
        }
        int n = now - doubleHook < 1000 ? 2 : 1;
        doubleHook = 0;
        active += last == 0 ? 0 : Math.min(BREAK, now - last);
        last = now;
        total += n;
        caught.merge(c.name, n, Integer::sum);
        sinceRare = c.rare ? 0 : sinceRare + n;
        Achievements.add("creatures", n);
        if (c.rare && Config.get().creatureAlert) {
            AlertBanner.show("\u00a7d" + c.name, "\u00a77Rare sea creature", 1.5F);
        }
    }

    /** /cs creatures reset */
    public static void reset() {
        caught.clear();
        total = 0;
        sinceRare = 0;
        active = 0;
        last = 0;
        dev.cleansky.Chat.info("\u00a7aSea creatures reset.");
    }
}
