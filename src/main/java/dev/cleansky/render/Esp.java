package dev.cleansky.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Box/line drawing for world overlays. Geometry ported from the reference mod's RenderUtils
 * (renderEspBox = translucent filled box + thin outline, same default sizes and paddings).
 */
public final class Esp {
    private static final int LIGHT = 15728880;

    private Esp() {}

    /** Entity bounding box at the given partial tick (the original always uses 1.0). */
    public static AABB interpolatedBox(Entity e, float partialTick) {
        double x = Mth.lerp(partialTick, e.xo, e.getX());
        double y = Mth.lerp(partialTick, e.yo, e.getY());
        double z = Mth.lerp(partialTick, e.zo, e.getZ());
        return e.getBoundingBox().move(x - e.getX(), y - e.getY(), z - e.getZ());
    }

    /** Filled translucent box plus outline, like the original's renderEspBox (outline 0.008). */
    public static void box(WorldRender.Frame f, AABB box, float r, float g, float b, float fillAlpha, float outlineAlpha,
                           boolean throughWalls) {
        box(f, box, r, g, b, fillAlpha, outlineAlpha, throughWalls, 0.008F, false);
    }

    public static void box(WorldRender.Frame f, AABB box, float r, float g, float b, float fillAlpha, float outlineAlpha,
                           boolean throughWalls, float outlineThickness, boolean exactBounds) {
        Vec3 cam = f.cameraPos();
        float k = opacity();
        float fa = Math.min(0.85F, fillAlpha * k);
        float oa = outlineAlpha > 0 ? Math.min(1F, Math.max(outlineAlpha * k, 0.9F)) : 0F;
        float thick = outlineThickness * Math.max(1F, (k + 1F) / 2F);
        f.collector().submitCustomGeometry(f.poseStack(), CleanSkyRenderTypes.esp(throughWalls), (pose, c) -> {
            if (fa > 0) {
                filled(c, pose, cam, box, r, g, b, fa, exactBounds);
            }
            if (oa > 0) {
                outline(c, pose, cam, box, r, g, b, oa, thick, exactBounds);
            }
        });
    }

    /** "Render opacity" (General): factor for all ESP fills/outlines (user request, not in the original). */
    static float opacity() {
        return Math.max(50, Math.min(400, dev.cleansky.Config.get().renderOpacity)) / 100F;
    }

    /** A straight line as a thin camera-facing ribbon (original's renderLine, default width 0.05). */
    public static void line(WorldRender.Frame f, Vec3 start, Vec3 end, float r, float g, float b, float a,
                            float thickness, boolean throughWalls) {
        Vec3 cam = f.cameraPos();
        f.collector().submitCustomGeometry(f.poseStack(), CleanSkyRenderTypes.esp(throughWalls),
                (pose, c) -> ribbon(c, pose, start.subtract(cam), end.subtract(cam), r, g, b, Math.min(1F, a * opacity()), thickness));
    }

    /**
     * Tracer line from {@code start} to {@code end}, always drawn through walls and about 2 px wide
     * on screen at any distance (the original's TracerGeometry.ribbon + renderTracer).
     */
    public static void tracer(WorldRender.Frame f, Vec3 start, Vec3 end, double fov, int viewportHeight,
                              float r, float g, float b) {
        Vec3 cam = f.cameraPos();
        Vec3 sa = start.subtract(cam);
        Vec3 sb = end.subtract(cam);
        Vec3 delta = sb.subtract(sa);
        if (delta.lengthSqr() < 1.0E-12 || viewportHeight <= 0) {
            return;
        }
        Vec3 dir = delta.normalize();
        Vec3 side = dir.cross(sa.add(sb).scale(-0.5));
        if (side.lengthSqr() < 1.0E-12) {
            side = dir.cross(new Vec3(0, 1, 0));
        }
        if (side.lengthSqr() < 1.0E-12) {
            side = dir.cross(new Vec3(1, 0, 0));
        }
        side = side.normalize();
        double scale = Math.tan(Math.toRadians(Math.max(10, Math.min(170, fov))) / 2) * 2.0 / viewportHeight;
        Vec3 left = side.scale(Math.max(sa.length(), 0.05) * scale);
        Vec3 right = side.scale(Math.max(sb.length(), 0.05) * scale);
        Vec3 p1 = sa.add(left), p2 = sa.subtract(left), p3 = sb.subtract(right), p4 = sb.add(right);
        f.collector().submitCustomGeometry(f.poseStack(), CleanSkyRenderTypes.esp(true), (pose, c) -> quad(c, pose,
                (float) p1.x, (float) p1.y, (float) p1.z, (float) p2.x, (float) p2.y, (float) p2.z,
                (float) p3.x, (float) p3.y, (float) p3.z, (float) p4.x, (float) p4.y, (float) p4.z,
                0, 1, 0, r, g, b, 1.0F));
    }

    /** Coloured quads without shading, hidden behind blocks: always {r, g, b, a} followed by four {x, y, z} relative to the camera. */
    public static void quads(WorldRender.Frame f, java.util.List<float[]> q) {
        f.collector().submitCustomGeometry(f.poseStack(), net.minecraft.client.renderer.rendertype.RenderTypes.debugQuads(), (pose, c) -> {
            for (int i = 0; i + 4 < q.size(); i += 5) {
                float[] k = q.get(i);
                for (int j = 1; j <= 4; j++) {
                    float[] p = q.get(i + j);
                    c.addVertex(pose.pose(), p[0], p[1], p[2]).setColor(k[0], k[1], k[2], k[3]);
                }
            }
        });
    }

    // ------------------------------------------------------------------ geometry

    private static void filled(VertexConsumer c, PoseStack.Pose pose, Vec3 cam, AABB in, float r, float g, float b, float a,
                               boolean exact) {
        AABB bb = (exact ? in : in.move(0, 0.01, 0).inflate(0.003)).move(-cam.x, -cam.y, -cam.z);
        float x1 = (float) bb.minX, y1 = (float) bb.minY, z1 = (float) bb.minZ;
        float x2 = (float) bb.maxX, y2 = (float) bb.maxY, z2 = (float) bb.maxZ;
        quad(c, pose, x1, y1, z1, x2, y1, z1, x2, y2, z1, x1, y2, z1, 0, 0, -1, r, g, b, a);
        quad(c, pose, x2, y1, z2, x1, y1, z2, x1, y2, z2, x2, y2, z2, 0, 0, 1, r, g, b, a);
        quad(c, pose, x1, y1, z2, x1, y1, z1, x1, y2, z1, x1, y2, z2, -1, 0, 0, r, g, b, a);
        quad(c, pose, x2, y1, z1, x2, y1, z2, x2, y2, z2, x2, y2, z1, 1, 0, 0, r, g, b, a);
        quad(c, pose, x1, y1, z1, x1, y1, z2, x2, y1, z2, x2, y1, z1, 0, -1, 0, r, g, b, a);
        quad(c, pose, x1, y2, z2, x1, y2, z1, x2, y2, z1, x2, y2, z2, 0, 1, 0, r, g, b, a);
    }

    private static void outline(VertexConsumer c, PoseStack.Pose pose, Vec3 cam, AABB in, float r, float g, float b, float a,
                                float thickness, boolean exact) {
        AABB bb = in.move(-cam.x, -cam.y, -cam.z);
        if (!exact) {
            bb = bb.inflate(0.005);
        }
        double x1 = bb.minX, y1 = bb.minY, z1 = bb.minZ, x2 = bb.maxX, y2 = bb.maxY, z2 = bb.maxZ;
        double[][] edges = {
                {x1, y1, z1, x2, y1, z1}, {x2, y1, z1, x2, y1, z2}, {x2, y1, z2, x1, y1, z2}, {x1, y1, z2, x1, y1, z1},
                {x1, y2, z1, x2, y2, z1}, {x2, y2, z1, x2, y2, z2}, {x2, y2, z2, x1, y2, z2}, {x1, y2, z2, x1, y2, z1},
                {x1, y1, z1, x1, y2, z1}, {x2, y1, z1, x2, y2, z1}, {x2, y1, z2, x2, y2, z2}, {x1, y1, z2, x1, y2, z2}};
        for (double[] e : edges) {
            ribbon(c, pose, new Vec3(e[0], e[1], e[2]), new Vec3(e[3], e[4], e[5]), r, g, b, a, thickness);
        }
    }

    /** start/end are camera-relative. */
    private static void ribbon(VertexConsumer c, PoseStack.Pose pose, Vec3 s, Vec3 e, float r, float g, float b, float a,
                               float thickness) {
        Vec3 delta = e.subtract(s);
        Vec3 dir = delta.lengthSqr() < 1.0E-6 ? new Vec3(0, 1, 0) : delta.normalize();
        Vec3 mid = s.add(e).scale(0.5).reverse();
        Vec3 toCam = mid.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : mid.normalize();
        Vec3 perp = dir.cross(toCam).normalize().scale(thickness / 2.0);
        quad(c, pose,
                (float) (s.x + perp.x), (float) (s.y + perp.y), (float) (s.z + perp.z),
                (float) (s.x - perp.x), (float) (s.y - perp.y), (float) (s.z - perp.z),
                (float) (e.x - perp.x), (float) (e.y - perp.y), (float) (e.z - perp.z),
                (float) (e.x + perp.x), (float) (e.y + perp.y), (float) (e.z + perp.z),
                0, 1, 0, r, g, b, a);
    }

    private static void quad(VertexConsumer c, PoseStack.Pose pose,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4,
                             float nx, float ny, float nz, float r, float g, float b, float a) {
        Matrix4f m = pose.pose();
        vertex(c, pose, m, x1, y1, z1, 0, 0, nx, ny, nz, r, g, b, a);
        vertex(c, pose, m, x2, y2, z2, 1, 0, nx, ny, nz, r, g, b, a);
        vertex(c, pose, m, x3, y3, z3, 1, 1, nx, ny, nz, r, g, b, a);
        vertex(c, pose, m, x4, y4, z4, 0, 1, nx, ny, nz, r, g, b, a);
    }

    private static void vertex(VertexConsumer c, PoseStack.Pose pose, Matrix4f m, float x, float y, float z, float u, float v,
                               float nx, float ny, float nz, float r, float g, float b, float a) {
        c.addVertex(m, x, y, z).setColor(r, g, b, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LIGHT).setNormal(pose, nx, ny, nz);
    }
}
