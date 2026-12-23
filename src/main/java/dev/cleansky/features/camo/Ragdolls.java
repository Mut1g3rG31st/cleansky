package dev.cleansky.features.camo;

import com.mojang.math.Axis;
import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Ragdolls (user request, <b>not in the original</b>): dying mobs fly off, tumble and bounce. Draws a frozen copy of the mob and
 * hides the real, already dead one; only visible to you. Simplified: the body stays stiff and only the whole mob tumbles, limbs aren't jointed.
 */
public final class Ragdolls {
    private static final int LIFE = 80;
    private static final int MOST = 30;

    private static final class Body {
        LivingEntityRenderState state;
        Vec3 at;
        Vec3 before;
        Vec3 speed;
        float heading;
        float angle;
        float angleBefore;
        float spin;
        float half;
        float height;
        int age;
    }

    private static final List<Body> bodies = new ArrayList<>();
    /** Mobs that flew off; their real bodies stay hidden until the server removes them. */
    private static final Set<Integer> hidden = new HashSet<>();

    private Ragdolls() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != null && !mc.isPaused()) {
                bodies.removeIf(b -> ++b.age > LIFE);
                bodies.forEach(b -> move(mc, b));
            }
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            if (bodies.isEmpty()) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            var camera = context.levelState().cameraRenderState;
            var pose = context.poseStack();
            float part = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            for (Body b : bodies) {
                Vec3 p = b.before.lerp(b.at, part).subtract(camera.pos);
                float size = Math.min(1, (LIFE - b.age - part + 1) / 10F);
                if (size <= 0) {
                    continue;
                }
                pose.pushPose();
                pose.translate(p.x, p.y, p.z);
                pose.mulPose(Axis.YP.rotationDegrees(b.heading));
                pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(part, b.angleBefore, b.angle)));
                pose.mulPose(Axis.YP.rotationDegrees(-b.heading));
                pose.scale(size, size, size);
                pose.translate(0, -b.height / 2, 0);
                mc.getEntityRenderDispatcher().submit(b.state, camera, 0, 0, 0, pose, context.submitNodeCollector());
                pose.popPose();
            }
        });
    }

    static void clear() {
        bodies.clear();
        hidden.clear();
    }

    /** The real mob isn't drawn while its copy flies. */
    public static boolean hides(Entity e) {
        return !hidden.isEmpty() && hidden.contains(e.getId()) && e instanceof LivingEntity mob && mob.isDeadOrDying();
    }

    static void start(LivingEntity mob) {
        Minecraft mc = Minecraft.getInstance();
        if (mob.isInvisible() || mob.getBbHeight() > 5 || bodies.size() >= MOST || mc.player == null
                || !(mc.getEntityRenderDispatcher().extractEntity(mob, 1) instanceof LivingEntityRenderState state)) {
            return;
        }
        state.deathTime = 0;
        state.hasRedOverlay = false;
        state.nameTag = null;
        state.scoreText = null;
        state.shadowPieces.clear();
        state.displayFireAnimation = false;
        Body b = new Body();
        hidden.add(mob.getId());
        b.state = state;
        b.height = mob.getBbHeight();
        b.half = Math.max(0.15F, Math.min(mob.getBbWidth(), b.height) / 2);
        b.at = mob.position().add(0, b.height / 2, 0);
        b.before = b.at;
        Vec3 away = mob.position().subtract(mc.player.position()).multiply(1, 0, 1);
        away = away.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : away.normalize();
        double force = Config.get().ragdollForce / 100.0;
        double side = (Math.random() - 0.5) * 0.3;
        b.speed = new Vec3(away.x * 0.5 - away.z * side, 0.5, away.z * 0.5 + away.x * side).scale(force);
        b.heading = (float) Math.toDegrees(Math.atan2(away.x, away.z));
        b.spin = (float) ((18 + Math.random() * 20) * Math.min(2, force));
        bodies.add(b);
    }

    private static void move(Minecraft mc, Body b) {
        b.before = b.at;
        b.angleBefore = b.angle;
        b.speed = b.speed.add(0, -0.06, 0).scale(0.98);
        boolean ground = false;
        double x = b.speed.x;
        double y = b.speed.y;
        double z = b.speed.z;
        if (free(mc, b, b.at.add(x, 0, 0))) {
            b.at = b.at.add(x, 0, 0);
        } else {
            x *= -0.4;
        }
        if (free(mc, b, b.at.add(0, 0, z))) {
            b.at = b.at.add(0, 0, z);
        } else {
            z *= -0.4;
        }
        if (free(mc, b, b.at.add(0, y, 0))) {
            b.at = b.at.add(0, y, 0);
        } else {
            ground = y < 0;
            // down to the floor, then bounce
            for (double step = y; Math.abs(step) > 0.01; step /= 2) {
                if (free(mc, b, b.at.add(0, step, 0))) {
                    b.at = b.at.add(0, step, 0);
                }
            }
            y = Math.abs(y) < 0.12 ? 0 : -y * 0.45;
        }
        if (ground) {
            x *= 0.7;
            z *= 0.7;
            b.spin *= 0.6F;
            // comes to rest lying down
            float lying = Math.round((b.angle - 90) / 180) * 180 + 90;
            b.angle += (lying - b.angle) * 0.35F;
        }
        b.angle += b.spin;
        b.speed = new Vec3(x, y, z);
    }

    private static boolean free(Minecraft mc, Body b, Vec3 at) {
        return mc.level.noCollision(new AABB(at.x - b.half, at.y - b.half, at.z - b.half, at.x + b.half, at.y + b.half, at.z + b.half));
    }
}
