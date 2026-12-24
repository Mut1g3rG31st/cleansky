package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.Extras.Point;
import dev.cleansky.render.Markers;
import dev.cleansky.render.Markers.Mark;
import dev.cleansky.util.Island;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Own waypoints (user request, <b>not in the original</b>), saved per island: {@code /cs wp add <name>}, {@code remove <name>},
 * {@code list}, {@code clear}. Coordinates others write in chat ("x: 1, y: 2, z: 3") are shown for three minutes. Shares nothing.
 */
public final class Waypoints {
    private static final Pattern CHAT = Pattern.compile("^(.{0,60}?): .*?x: ?(-?\\d{1,5})(?:\\.\\d+)?,? y: ?(-?\\d{1,3})(?:\\.\\d+)?,? z: ?(-?\\d{1,5})(?:\\.\\d+)?(.*)$");
    private static final Pattern NAME = Pattern.compile("(\\w{1,16})\\W*$");
    private static final long SHOW_MS = 180_000;

    private record Shared(Mark mark, long until) {}

    private static final List<Shared> shared = new ArrayList<>();
    private static List<Mark> marks = List.of();
    private static Object world;
    private static int ticks;

    private Waypoints() {}

    public static void init() {
        Markers.register(() -> marks);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != world) {
                world = mc.level;
                shared.clear();
                marks = List.of();
            }
            if (++ticks % 10 == 0 && mc.player != null) {
                refresh();
            }
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && Config.get().waypointsChat) {
                onChat(message.getString().replaceAll("\u00a7.", "").trim());
            }
        });
    }

    private static void refresh() {
        long now = System.currentTimeMillis();
        shared.removeIf(s -> s.until < now);
        List<Mark> out = new ArrayList<>();
        if (Config.get().waypoints) {
            for (Point p : here()) {
                out.add(new Mark(p.name, new BlockPos(p.x, p.y, p.z), 0x57C94B, 3));
            }
        }
        shared.forEach(s -> out.add(s.mark));
        marks = List.copyOf(out);
    }

    private static List<Point> here() {
        return Extras.get().waypoints.getOrDefault(Island.current(), List.of());
    }

    static void onChat(String text) {
        Matcher m = CHAT.matcher(text);
        var p = Minecraft.getInstance().player;
        if (!m.matches() || p == null || Config.get().dianaHelper && Config.get().dianaRare && Island.is("Hub")) {
            return; // the Diana helper marks them itself
        }
        Matcher who = NAME.matcher(m.group(1));
        String name = who.find() ? who.group(1) : "Chat";
        if (name.equals(p.getGameProfile().name())) {
            return;
        }
        String extra = m.group(5).replaceAll("[|()]", "").trim();
        String label = "\u00a7b" + name + (extra.isEmpty() ? "" : " \u00a77" + extra.substring(0, Math.min(24, extra.length())));
        BlockPos pos = new BlockPos(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)));
        shared.removeIf(s -> s.mark.pos().equals(pos));
        shared.add(new Shared(new Mark(label, pos, 0x55FFFF, 5), System.currentTimeMillis() + SHOW_MS));
        refresh();
    }

    public static void command(String action, String name) {
        var p = Minecraft.getInstance().player;
        String island = Island.current();
        if (p == null) {
            return;
        }
        List<Point> list = Extras.get().waypoints.computeIfAbsent(island, k -> new ArrayList<>());
        String where = island.isEmpty() ? "this world" : island;
        switch (action) {
            case "add" -> {
                list.removeIf(o -> o.name.equalsIgnoreCase(name));
                list.add(new Point(name, p.getBlockX(), p.getBlockY(), p.getBlockZ()));
                Chat.info("\u00a7aWaypoint \u00a7f" + name + " \u00a7asaved for \u00a7f" + where + "\u00a7a." + (Config.get().waypoints ? "" : " \u00a77Turn on \"Own waypoints\" to see it."));
            }
            case "remove" -> Chat.info(list.removeIf(o -> o.name.equalsIgnoreCase(name)) ? "\u00a77Removed \u00a7f" + name : "\u00a7cNo waypoint \"" + name + "\" here.");
            case "clear" -> {
                Chat.info("\u00a77Removed " + list.size() + " waypoints on \u00a7f" + where);
                list.clear();
            }
            default -> {
                Chat.info("\u00a77Waypoints on \u00a7f" + where + "\u00a77: " + list.size());
                list.forEach(o -> Chat.info("\u00a7a" + o.name + " \u00a77" + o.x + " " + o.y + " " + o.z));
            }
        }
        Extras.get().waypoints.values().removeIf(List::isEmpty);
        Extras.changed();
        refresh();
    }
}
