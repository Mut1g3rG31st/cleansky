package dev.cleansky.features.camo;

import dev.cleansky.Config;
import dev.cleansky.features.ModelSpin;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Trails, aura, halo and wings (user request, <b>not in the original</b>): drawn on your screen only. Halo, wings and aura are left out in
 * first person. Particles go through the normal particle settings, so a hidden type stays hidden.
 */
public final class Trails {
    private static int ticks;

    private Trails() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.player != null && mc.level != null && !mc.isPaused() && !hidden(mc.player)) {
                ticks++;
                particles(mc, mc.player);
            }
        });
        WorldRender.register(frame -> {
            Minecraft mc = Minecraft.getInstance();
            Config c = Config.get();
            if (mc.player == null || !c.halo && !c.wings || mc.options.getCameraType().isFirstPerson() || hidden(mc.player)
                    || mc.player.isSleeping() || mc.player.isFallFlying() || mc.player.isVisuallySwimming()) {
                return;
            }
            float part = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            Vec3 at = mc.player.getPosition(part);
            List<float[]> quads = new ArrayList<>();
            if (c.halo) {
                halo(quads, at.add(0, mc.player.getBbHeight() + 0.35, 0));
            }
            if (c.wings) {
                float yaw = Mth.rotLerp(part, mc.player.yBodyRotO, mc.player.yBodyRot) + ModelSpin.turn() + Emotes.turn();
                wings(quads, at.add(0, mc.player.isCrouching() ? 1.05 : 1.3, 0), yaw, color(c.wingColor));
            }
            Esp.quads(frame, quads);
        });
    }

    private static boolean hidden(LocalPlayer p) {
        return p.isInvisible() || p.isSpectator();
    }

    private static int color(String hex) {
        try {
            return Integer.parseInt(hex.replace("#", ""), 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return 0x9B5CFF;
        }
    }

    private static void particles(Minecraft mc, LocalPlayer p) {
        Config c = Config.get();
        double dx = p.getX() - p.xo;
        double dz = p.getZ() - p.zo;
        if (dx * dx + dz * dz > 0.0025) {
            double x = p.getX() - dx * 2;
            double y = p.getY() + 0.15;
            double z = p.getZ() - dz * 2;
            if (c.trailRainbow) {
                for (int i = 0; i < 5; i++) {
                    int rgb = Mth.hsvToRgb((ticks % 40 / 40F + i * 0.15F) % 1, 0.9F, 1) & 0xFFFFFF;
                    mc.level.addParticle(new DustParticleOptions(rgb, 1), x, y + i * 0.16, z, 0, 0, 0);
                }
            }
            if (c.trailFlames) {
                mc.level.addParticle(ParticleTypes.FLAME, x, y, z, 0, 0.02, 0);
            }
            if (c.trailHearts && ticks % 4 == 0) {
                mc.level.addParticle(ParticleTypes.HEART, x, y + 0.4, z, 0, 0, 0);
            }
        }
        if (c.aura && !mc.options.getCameraType().isFirstPerson()) {
            for (int i = 0; i < 2; i++) {
                double a = ticks * 0.25 + i * Math.PI;
                double h = 1 + Math.sin(ticks * 0.08) * 0.9;
                mc.level.addParticle(new DustParticleOptions(color(c.wingColor), 0.9F), p.getX() + Math.cos(a) * 0.8, p.getY() + h,
                        p.getZ() + Math.sin(a) * 0.8, 0, 0, 0);
            }
        }
    }

    private static void halo(List<float[]> out, Vec3 m) {
        int n = 28;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            double b = Math.PI * 2 * (i + 1) / n;
            for (double y : new double[] {0, 0.05}) {
                add(out, ring(m, a, 0.24, y), ring(m, b, 0.24, y), ring(m, b, 0.32, y), ring(m, a, 0.32, y), 0xFFE066, 0.95F);
            }
            add(out, ring(m, a, 0.32, 0), ring(m, b, 0.32, 0), ring(m, b, 0.32, 0.05), ring(m, a, 0.32, 0.05), 0xFFC93C, 0.95F);
            add(out, ring(m, a, 0.24, 0), ring(m, b, 0.24, 0), ring(m, b, 0.24, 0.05), ring(m, a, 0.24, 0.05), 0xFFC93C, 0.95F);
        }
    }

    private static Vec3 ring(Vec3 m, double angle, double r, double y) {
        return m.add(Math.cos(angle) * r, y, Math.sin(angle) * r);
    }

    /** Two fans of seven feathers that flap slowly. */
    private static void wings(List<float[]> out, Vec3 at, float yaw, int rgb) {
        double flap = Math.toRadians(28 + 18 * Math.sin(System.nanoTime() / 3.5E8));
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 7; i++) {
                double angle = Math.toRadians(62 - i * 21);
                double length = 1.35 - i * 0.12;
                double u = Math.cos(angle);
                double v = Math.sin(angle);
                double wide = 0.12;
                Vec3 root = wing(at, yaw, side, flap, 0.08, 0);
                Vec3 up = wing(at, yaw, side, flap, 0.08 + u * length * 0.6 - v * wide, v * length * 0.6 + u * wide);
                Vec3 tip = wing(at, yaw, side, flap, 0.08 + u * length, v * length);
                Vec3 down = wing(at, yaw, side, flap, 0.08 + u * length * 0.6 + v * wide, v * length * 0.6 - u * wide);
                float light = 1 - i * 0.08F;
                int shade = (int) ((rgb >> 16 & 255) * light) << 16 | (int) ((rgb >> 8 & 255) * light) << 8 | (int) ((rgb & 255) * light);
                add(out, root, up, tip, down, shade, 0.8F);
            }
        }
    }

    /** From the wing's plane (outwards, up) into the world, behind the back. */
    private static Vec3 wing(Vec3 at, float yaw, int side, double flap, double out, double up) {
        double x = side * out * Math.cos(flap);
        double back = 0.17 + out * Math.sin(flap);
        double r = Math.toRadians(yaw);
        // facing is (-sin, cos), right is (-cos, -sin)
        return at.add(-Math.cos(r) * x + Math.sin(r) * back, up, -Math.sin(r) * x - Math.cos(r) * back);
    }

    private static void add(List<float[]> out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, float alpha) {
        out.add(new float[] {(rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F, alpha});
        for (Vec3 v : new Vec3[] {a, b, c, d}) {
            out.add(new float[] {(float) (v.x - origin().x), (float) (v.y - origin().y), (float) (v.z - origin().z)});
        }
    }

    /** Corners are relative to the camera, floats would shake far from 0/0. */
    private static Vec3 origin() {
        return Minecraft.getInstance().gameRenderer.mainCamera().position();
    }
}
