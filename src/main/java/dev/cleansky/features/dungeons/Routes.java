package dev.cleansky.features.dungeons;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.features.Extras;
import dev.cleansky.features.Extras.Point;
import dev.cleansky.features.dungeons.secrets.SecretWaypoints;
import dev.cleansky.render.Esp;
import dev.cleansky.render.Markers;
import dev.cleansky.render.WorldRender;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Own dungeon routes (user request, <b>not in the original</b>): record points per room and see them the next time the room comes up, turned
 * the right way. The key (or {@code /cs route add <text>}) adds the block you look at, else the one you stand on; {@code /cs route undo},
 * {@code /cs route clear}. A point goes away when you get close, until you enter the room again. Shows only, moves nothing.
 */
public final class Routes {
    private static final double REACHED = 3.5;

    private static List<Markers.Mark> marks = List.of();
    private static String room = "";
    private static int next;
    private static int ticks;

    private Routes() {}

    public static void init() {
        Markers.register(() -> marks);
        WorldRender.register(f -> {
            for (int i = 1; i < marks.size(); i++) {
                Esp.line(f, Vec3.atCenterOf(marks.get(i - 1).pos()), Vec3.atCenterOf(marks.get(i).pos()), 0.34F, 0.79F, 0.29F, 0.8F, 0.04F, true);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (KeyBinds.ROUTE_POINT.consumeClick()) {
                if (mc.player != null && Config.get().routes) {
                    add("");
                }
            }
            if (++ticks % 4 == 0) {
                refresh(mc);
            }
        });
    }

    private static void refresh(Minecraft mc) {
        SecretWaypoints.RoomView r = mc.player == null || !Config.get().routes ? null : SecretWaypoints.room();
        if (r == null) {
            marks = List.of();
            room = "";
            return;
        }
        if (!r.name().equals(room)) {
            room = r.name();
            next = 0;
        }
        List<Point> all = Extras.get().routes.getOrDefault(room, List.of());
        next = Math.min(next, all.size());
        while (next < all.size() && at(r, all.get(next)).closerToCenterThan(mc.player.position(), REACHED)) {
            next++;
        }
        List<Markers.Mark> out = new ArrayList<>();
        for (int i = next; i < all.size(); i++) {
            String name = all.get(i).name;
            out.add(new Markers.Mark("\u00a7a" + (i + 1) + (name.isEmpty() ? "" : " \u00a7f" + name), at(r, all.get(i)), i == next ? 0x57C94B : 0xFFFFFF, 2));
        }
        marks = List.copyOf(out);
    }

    private static BlockPos at(SecretWaypoints.RoomView r, Point p) {
        return r.world(new BlockPos(p.x, p.y, p.z));
    }

    public static void add(String text) {
        Minecraft mc = Minecraft.getInstance();
        SecretWaypoints.RoomView r = SecretWaypoints.room();
        if (r == null || mc.player == null) {
            Chat.info(Config.get().routes ? "\u00a7cThis room isn't recognised (yet)." : "\u00a7cTurn on \"Own routes\" first.");
            return;
        }
        HitResult hit = mc.player.pick(60, 1, false);
        BlockPos pos = hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK ? b.getBlockPos() : mc.player.blockPosition().below();
        BlockPos p = r.relative(pos);
        List<Point> list = Extras.get().routes.computeIfAbsent(r.name(), k -> new ArrayList<>());
        list.add(new Point(text.trim(), p.getX(), p.getY(), p.getZ()));
        Extras.changed();
        Chat.info("\u00a7aPoint " + list.size() + " \u00a77in \u00a7f" + r.name() + (text.isBlank() ? "" : "\u00a77: \u00a7f" + text.trim()));
    }

    public static void edit(boolean all) {
        SecretWaypoints.RoomView r = SecretWaypoints.room();
        List<Point> list = r == null ? null : Extras.get().routes.get(r.name());
        if (list == null || list.isEmpty()) {
            Chat.info("\u00a77No route in this room.");
            return;
        }
        if (all || list.size() == 1) {
            Extras.get().routes.remove(r.name());
        } else {
            list.removeLast();
        }
        Extras.changed();
        Chat.info(all ? "\u00a77Route in \u00a7f" + r.name() + " \u00a77removed." : "\u00a77Last point removed.");
    }
}
