package dev.cleansky.features.crimson;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.Island;
import dev.cleansky.util.TabList;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Crimson Isle quest helper (user request, <b>not in the original</b>; like SkyHanni's reputation helper):
 * <ul>
 *   <li>HUD with today's faction quests (dailies) from the tab list's "Faction Quests:" widget, done ones
 *       green; with the quest type (Fishing, Rescue, Fetch, Dojo, Miniboss, Kuudra).</li>
 *   <li>Waypoints for open quests that have a place (minibosses, Dojo, Kuudra key NPC, some fishing spots).</li>
 *   <li>Rescue missions: while a "Rescue Mission" quest is open (or "Always show rescue starts" is on), the start
 *       of every rescue path of both factions is marked ("Rescue A (Mage)"); standing at a start picks that path
 *       automatically. The path is drawn from where you are, the next point is labelled, the hostage at the end.
 *       {@code /cs rescue <barb|mage> <S1|S2|A|B|C|D>} picks a path by hand, {@code /cs rescue off} hides it.</li>
 * </ul>
 * Quest names, places and rescue paths are bundled from the SkyHanni repo (MIT). Reads the tab list only.
 */
public final class CrimsonQuests {
    private record Quest(String name, String type, double[] pos) {}
    private record Shown(String line, Quest quest, boolean done) {}

    private static List<Quest> quests;
    private static Map<String, Map<String, List<Vec3>>> rescue;
    private static List<Shown> shown = List.of();
    private static List<Vec3> path;
    private static String pathName = "";
    private static long readAt;
    private static int progress;

    private CrimsonQuests() {}

    private static boolean onIsle() {
        return Island.is("Crimson Isle");
    }

    private static JsonObject load(String file) {
        try (InputStream in = CrimsonQuests.class.getResourceAsStream("/assets/cleansky/crimson/" + file)) {
            return in == null ? new JsonObject() : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private static List<Quest> quests() {
        if (quests == null) {
            List<Quest> list = new ArrayList<>();
            for (var type : load("CrimsonIsleReputation.json").entrySet()) {
                for (var q : type.getValue().getAsJsonObject().entrySet()) {
                    var loc = q.getValue().getAsJsonObject().getAsJsonArray("location");
                    double[] pos = loc != null && loc.size() == 3
                            ? new double[] {loc.get(0).getAsDouble(), loc.get(1).getAsDouble(), loc.get(2).getAsDouble()} : null;
                    list.add(new Quest(q.getKey(), type.getKey(), pos));
                }
            }
            list.sort((a, b) -> b.name().length() - a.name().length()); // longest name first when matching
            quests = list;
        }
        return quests;
    }

    private static Map<String, Map<String, List<Vec3>>> rescue() {
        if (rescue == null) {
            Map<String, Map<String, List<Vec3>>> map = new LinkedHashMap<>();
            for (var faction : load("RescueMissionWaypoints.json").entrySet()) {
                Map<String, List<Vec3>> tiers = new LinkedHashMap<>();
                for (var tier : faction.getValue().getAsJsonObject().entrySet()) {
                    List<Vec3> pts = new ArrayList<>();
                    for (JsonElement p : tier.getValue().getAsJsonArray()) {
                        String[] c = p.getAsString().split(":");
                        pts.add(new Vec3(Double.parseDouble(c[0]) + 0.5, Double.parseDouble(c[1]), Double.parseDouble(c[2]) + 0.5));
                    }
                    tiers.put(tier.getKey().toUpperCase(Locale.ROOT), pts);
                }
                map.put(faction.getKey(), tiers);
            }
            rescue = map;
        }
        return rescue;
    }

    private static void read() {
        long now = System.currentTimeMillis();
        if (now - readAt < 1000) {
            return;
        }
        readAt = now;
        List<String> lines = TabList.lines();
        List<Shown> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).startsWith("Faction Quests")) {
                continue;
            }
            for (int j = i + 1; j < lines.size() && j <= i + 6; j++) {
                String l = lines.get(j);
                if (l.isBlank() || (l.endsWith(":") && !l.contains(" "))) {
                    break;
                }
                Quest match = null;
                String lower = l.toLowerCase(Locale.ROOT);
                for (Quest q : quests()) {
                    if (lower.contains(q.name().toLowerCase(Locale.ROOT))) {
                        match = q;
                        break;
                    }
                }
                boolean done = l.contains("\u2714") || l.toLowerCase(Locale.ROOT).contains("completed");
                out.add(new Shown(l.replace("\u2714", "").replace("\u2716", "").trim(), match, done));
            }
            break;
        }
        shown = out;
    }

    /** A rescue quest is open today (from the quest HUD) or the starts are always shown. */
    private static boolean rescueOpen() {
        if (Config.get().crimsonRescueAlways) {
            return true;
        }
        for (Shown s : shown) {
            if (!s.done() && s.quest() != null && s.quest().type().equals("RESCUE")) {
                return true;
            }
        }
        return false;
    }

    /** Auto-pick a path when you stand at its start; track how far along you are. */
    private static void tickRescue() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !onIsle()) {
            return;
        }
        Vec3 me = mc.player.position();
        if (path == null && rescueOpen()) {
            for (var f : rescue().entrySet()) {
                for (var t : f.getValue().entrySet()) {
                    if (t.getValue().get(0).distanceTo(me) < 3.5) {
                        path = t.getValue();
                        pathName = (f.getKey().equals("barb") ? "Barb " : "Mage ") + t.getKey();
                        progress = 0;
                        Chat.info("\u00a7aRescue path picked: \u00a7f" + pathName + " \u00a77(follow the line; /cs rescue off hides it)");
                        return;
                    }
                }
            }
        }
        List<Vec3> pts = path;
        if (pts != null) {
            int best = progress;
            double bestD = Double.MAX_VALUE;
            for (int i = progress; i < Math.min(pts.size(), progress + 8); i++) {
                double d = pts.get(i).distanceToSqr(me);
                if (d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
            progress = best;
            if (progress == pts.size() - 1 && bestD < 4) {
                Chat.info("\u00a7aYou reached the hostage!");
                path = null;
            }
        }
    }

    public static void init() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != null && mc.level.getGameTime() % 5 == 0) {
                if (onIsle()) {
                    read();
                }
                tickRescue();
            }
        });
        MovableHud.register("crimson_quests", "Crimson Isle Quests", (gw, gh) -> new int[] {4, 120, 170, 64}, (ctx, delta) -> {
            if (!Config.get().crimsonQuestHud || !onIsle()) {
                return;
            }
            read();
            var font = Minecraft.getInstance().font;
            int y = 120;
            ctx.text(font, "\u00a7c\u00a7lFaction Quests", 4, y, 0xFFFFFFFF);
            y += 10;
            if (shown.isEmpty()) {
                ctx.text(font, "\u00a78(no \"Faction Quests\" in the tab list)", 4, y, 0xFFFFFFFF);
                return;
            }
            for (Shown s : shown) {
                String type = s.quest() == null ? "" : " \u00a78" + s.quest().type().charAt(0) + s.quest().type().substring(1).toLowerCase(Locale.ROOT);
                ctx.text(font, (s.done() ? "\u00a7a\u2714 " : "\u00a7c\u2716 \u00a7f") + s.line() + type, 4, y, 0xFFFFFFFF);
                y += 10;
            }
        });
        WorldRender.register(frame -> {
            if (!onIsle()) {
                return;
            }
            if (Config.get().crimsonQuestWaypoints) {
                for (Shown s : shown) {
                    if (!s.done() && s.quest() != null && s.quest().pos() != null) {
                        double[] p = s.quest().pos();
                        Esp.box(frame, new AABB(p[0] - 0.5, p[1], p[2] - 0.5, p[0] + 0.5, p[1] + 2, p[2] + 0.5),
                                1F, 0.4F, 0.2F, 0.25F, 1F, true, 0.03F, true);
                    }
                }
            }
            List<Vec3> pts = path;
            if (pts == null && rescueOpen()) {
                for (var f : rescue().entrySet()) {
                    for (var t : f.getValue().entrySet()) {
                        Vec3 a = t.getValue().get(0);
                        Esp.box(frame, new AABB(a.x - 0.5, a.y, a.z - 0.5, a.x + 0.5, a.y + 2, a.z + 0.5), 1F, 1F, 0.3F, 0.2F, 1F, true, 0.03F, true);
                    }
                }
            }
            if (pts != null) {
                for (int i = Math.max(0, progress - 1); i + 1 < pts.size(); i++) {
                    Esp.line(frame, pts.get(i).add(0, 0.2, 0), pts.get(i + 1).add(0, 0.2, 0), 1F, 0.85F, 0.2F, 1F, 0.08F, true);
                }
            }
        });
        WorldText.register(() -> {
            List<WorldText.Text> out = new ArrayList<>();
            if (!onIsle()) {
                return out;
            }
            if (Config.get().crimsonQuestWaypoints) {
                for (Shown s : shown) {
                    if (!s.done() && s.quest() != null && s.quest().pos() != null) {
                        double[] p = s.quest().pos();
                        out.add(WorldText.timer("\u00a76" + s.quest().name(), p[0], p[1] + 2.5, p[2], 1.2f, 0xFFFFAA00));
                    }
                }
            }
            List<Vec3> pts = path;
            if (pts == null && rescueOpen()) {
                for (var f : rescue().entrySet()) {
                    String fac = f.getKey().equals("barb") ? "Barb" : "Mage";
                    for (var t : f.getValue().entrySet()) {
                        Vec3 a = t.getValue().get(0);
                        out.add(WorldText.timer("\u00a7eRescue " + t.getKey() + " \u00a77(" + fac + ")", a.x, a.y + 2.4, a.z, 1.1f, 0xFFFFFF55));
                    }
                }
            }
            if (pts != null && !pts.isEmpty()) {
                Vec3 b = pts.get(pts.size() - 1);
                int next = Math.min(pts.size() - 1, progress + 1);
                Vec3 n = pts.get(next);
                out.add(WorldText.timer("\u00a7aHostage \u00a77(" + pathName + ")", b.x, b.y + 1.5, b.z, 1.4f, 0xFF55FF55));
                if (next < pts.size() - 1) {
                    out.add(WorldText.timer("\u00a7e\u2192 " + (next + 1) + "/" + pts.size(), n.x, n.y + 1.2, n.z, 1.0f, 0xFFFFFF55));
                }
            }
            return out;
        });
    }

    public static void rescue(String faction, String tier) {
        String f = faction.toLowerCase(Locale.ROOT).startsWith("b") ? "barb" : "mage";
        List<Vec3> pts = rescue().getOrDefault(f, Map.of()).get(tier.toUpperCase(Locale.ROOT));
        if (pts == null) {
            Chat.info("\u00a7cNo rescue path for " + f + " " + tier + ". \u00a77Tiers: " + rescue().getOrDefault(f, Map.of()).keySet());
            return;
        }
        path = pts;
        progress = 0;
        pathName = f + " " + tier.toUpperCase(Locale.ROOT);
        Chat.info("\u00a7aRescue path shown: \u00a7f" + pathName + " \u00a77(/cs rescue off to hide)");
    }

    public static void rescueOff() {
        path = null;
        Chat.info("\u00a77Rescue path hidden.");
    }
}
