package dev.cleansky.features.dojo;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.Extras;
import dev.cleansky.features.tracker.Achievements;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Your best run as a ghost in the Swiftness test arena (user request, <b>not in the original</b>). Compared are the blocks reached in the first
 * 60 seconds; only runs with the same arena settings count. The targets are random, so the ghost runs its own way: it is there for the pace.
 */
public final class SwiftnessGhost {
    private static final int LENGTH = 1200;

    private static BlockPos center;
    private static String setup = "";
    private static int tick;
    private static final List<Float> path = new ArrayList<>();
    private static final List<Integer> points = new ArrayList<>();

    private SwiftnessGhost() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (center == null) {
                return;
            }
            if (mc.player == null) {
                center = null;
                return;
            }
            if (tick < LENGTH) {
                path.add((float) (mc.player.getX() - center.getX()));
                path.add((float) (mc.player.getY() - center.getY()));
                path.add((float) (mc.player.getZ() - center.getZ()));
                if (++tick == LENGTH) {
                    finish();
                }
            }
        });
        WorldRender.register(f -> {
            Vec3 at = position();
            if (at != null) {
                Esp.box(f, new AABB(at.x - 0.3, at.y, at.z - 0.3, at.x + 0.3, at.y + 1.8, at.z + 0.3), 0.6F, 0.85F, 1F, 0.25F, 0.8F, true, 0.02F, false);
            }
        });
        WorldText.register(() -> {
            Vec3 at = position();
            return at == null ? List.of() : List.of(WorldText.timer("\u00a7bGhost \u00a7f" + ghostPoints() + " \u00a77(you " + points.size() + ")", at.x, at.y + 2.3, at.z, 1.4F, 0xFFFFFFFF));
        });
    }

    private static boolean racing() {
        return center != null && tick < LENGTH && Config.get().swiftnessGhost && Extras.get().ghost.setup.equals(setup) && Extras.get().ghost.path.length == LENGTH * 3;
    }

    private static Vec3 position() {
        if (!racing()) {
            return null;
        }
        float[] p = Extras.get().ghost.path;
        return new Vec3(center.getX() + p[tick * 3], center.getY() + p[tick * 3 + 1], center.getZ() + p[tick * 3 + 2]);
    }

    private static int ghostPoints() {
        int n = 0;
        for (int at : Extras.get().ghost.points) {
            n += at <= tick ? 1 : 0;
        }
        return n;
    }

    /** Client thread, like the other two. */
    static void start(BlockPos arena, String arenaSetup) {
        center = arena;
        setup = arenaSetup;
        tick = 0;
        path.clear();
        points.clear();
    }

    static void point() {
        if (center != null && tick < LENGTH) {
            points.add(tick);
        }
    }

    static void stop() {
        center = null;
    }

    private static void finish() {
        Extras.Ghost g = Extras.get().ghost;
        boolean same = g.setup.equals(setup) && g.path.length == LENGTH * 3;
        int best = same ? g.points.length : -1;
        if (points.size() <= best) {
            Chat.info("\u00a77First 60 s: \u00a7f" + points.size() + " \u00a77blocks, your ghost has \u00a7b" + best);
            return;
        }
        g.path = new float[path.size()];
        for (int i = 0; i < g.path.length; i++) {
            g.path[i] = path.get(i);
        }
        g.points = points.stream().mapToInt(i -> i).toArray();
        g.setup = setup;
        Extras.changed();
        Chat.info("\u00a7aFirst 60 s: \u00a7f" + points.size() + " \u00a7ablocks, " + (same ? "you beat your ghost (" + best + ")!" : "saved as your ghost."));
        if (same) {
            Achievements.add("ghost", 1);
        }
    }
}
