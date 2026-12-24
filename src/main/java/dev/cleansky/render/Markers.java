package dev.cleansky.render;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Supplier;

/** Boxes with a name and the distance, visible through walls. One line to register, used by all own waypoints. */
public final class Markers {
    /** @param rgb colour of the box @param near no label when closer than this */
    public record Mark(String label, BlockPos pos, int rgb, double near) {}

    private Markers() {}

    /** The supplier runs several times per frame, so it should only hand out a prepared list. */
    public static void register(Supplier<List<Mark>> marks) {
        WorldRender.register(f -> {
            for (Mark m : marks.get()) {
                Esp.box(f, new AABB(m.pos), (m.rgb >> 16 & 255) / 255F, (m.rgb >> 8 & 255) / 255F, (m.rgb & 255) / 255F, 0.25F, 1F, true, 0.03F, true);
            }
        });
        WorldText.register(() -> {
            var p = Minecraft.getInstance().player;
            return p == null ? List.of() : marks.get().stream().filter(m -> !m.label.isEmpty() && dist(m, p.position()) >= m.near).map(m -> {
                double d = dist(m, p.position());
                return WorldText.timer(m.label + " \u00a77" + Math.round(d) + "m", m.pos.getX() + 0.5, m.pos.getY() + 2, m.pos.getZ() + 0.5,
                        (float) Math.max(2.5, d / 5), 0xFF000000 | m.rgb);
            }).toList();
        });
    }

    private static double dist(Mark m, Vec3 from) {
        return Vec3.atCenterOf(m.pos).distanceTo(from);
    }
}
