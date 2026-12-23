package dev.cleansky.features;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.Island;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * NPCs (user request, <b>not in the original</b>; like NEU's NPC locations): 538 NPCs with island and position
 * (bundled from the NEU repo, MIT). {@code /cs npc <name>} or a click on an NPC in the item list sets a waypoint
 * (box, tracer, name and distance; removed when you're within 4 blocks); "NPC labels" writes the names of the
 * island's NPCs over them within 48 blocks. Positions are from the repo, so moved NPCs can be off.
 */
public final class NpcWaypoints {
    public record Npc(String id, String name, String island, double x, double y, double z, String skin) {}

    private static List<Npc> all;
    private static Npc target;

    private NpcWaypoints() {}

    public static List<Npc> all() {
        if (all != null) {
            return all;
        }
        List<Npc> list = new ArrayList<>();
        try (InputStream in = NpcWaypoints.class.getResourceAsStream("/assets/cleansky/npcs.json")) {
            if (in != null) {
                for (JsonElement el : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray()) {
                    JsonObject o = el.getAsJsonObject();
                    list.add(new Npc(o.get("id").getAsString(), o.get("n").getAsString(), o.get("island").getAsString(),
                            o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble(),
                            o.has("s") ? o.get("s").getAsString() : null));
                }
            }
        } catch (Exception e) {
            // broken resource: no NPCs
        }
        all = list;
        return all;
    }

    public static void set(Npc npc) {
        target = npc;
        boolean here = Island.is(npc.island());
        Chat.info("\u00a7aWaypoint: \u00a7f" + npc.name() + " \u00a77(" + npc.island() + " "
                + (int) npc.x() + " " + (int) npc.y() + " " + (int) npc.z() + ")"
                + (here ? "" : " \u00a7e\u2013 go to " + npc.island() + " first."));
    }

    /** The NPC with this name, else the first whose name contains it, else null. */
    public static Npc match(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        Npc best = null;
        for (Npc n : all()) {
            String name = n.name().toLowerCase(Locale.ROOT);
            if (name.equals(q)) {
                best = n;
                break;
            }
            if (best == null && name.contains(q)) {
                best = n;
            }
        }
        return best;
    }

    public static void find(String query) {
        Npc best = match(query);
        if (best == null) {
            Chat.info("\u00a7cNo NPC matches \"" + query + "\".");
        } else {
            set(best);
        }
    }

    public static void clear() {
        target = null;
        Chat.info("\u00a77NPC waypoint removed.");
    }

    public static List<String> names() {
        return all().stream().map(Npc::name).distinct().toList();
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (target != null && mc.player != null && Island.is(target.island())
                    && mc.player.position().distanceTo(new Vec3(target.x(), target.y(), target.z())) < 4) {
                Chat.info("\u00a7aArrived at " + target.name() + ".");
                target = null;
            }
        });
        WorldRender.register(frame -> {
            Npc t = target;
            Minecraft mc = Minecraft.getInstance();
            if (t == null || mc.player == null || !Island.is(t.island())) {
                return;
            }
            AABB box = new AABB(t.x() - 0.5, t.y(), t.z() - 0.5, t.x() + 0.5, t.y() + 2, t.z() + 0.5);
            Esp.box(frame, box, 0.3F, 1F, 1F, 0.25F, 1F, true, 0.03F, true);
            Camera camera = frame.camera();
            Vec3 origin = frame.cameraPos().add(camera.getNearPlane(1.0F).getPointOnPlane(0.0F, 0.0F).normalize().scale(0.25));
            Esp.tracer(frame, origin, box.getCenter(), camera.getFov(), mc.getWindow().getHeight(), 0.3F, 1F, 1F);
        });
        WorldText.register(() -> {
            List<WorldText.Text> out = new ArrayList<>();
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) {
                return out;
            }
            Npc t = target;
            if (t != null && Island.is(t.island())) {
                int d = (int) mc.player.position().distanceTo(new Vec3(t.x(), t.y(), t.z()));
                out.add(WorldText.timer("\u00a7b" + t.name() + " \u00a77" + d + "m", t.x(), t.y() + 2.6, t.z(), 1.4f, 0xFF55FFFF));
            }
            if (Config.get().npcLabels) {
                String island = Island.current();
                for (Npc n : all()) {
                    if (n != t && !(Config.get().hideTia && n.name().equals(TiaHider.NAME)) && n.island().equalsIgnoreCase(island)
                            && mc.player.position().distanceToSqr(n.x(), n.y(), n.z()) < 48 * 48) {
                        out.add(WorldText.timer("\u00a7e" + n.name(), n.x(), n.y() + 2.4, n.z(), 0.8f, 0xFFFFFF55));
                    }
                }
            }
            return out;
        });
    }
}
