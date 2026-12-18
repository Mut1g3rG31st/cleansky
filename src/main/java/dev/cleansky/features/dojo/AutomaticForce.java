package dev.cleansky.features.dojo;

import dev.cleansky.Config;
import dev.cleansky.dojo.DojoPauseInput;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.dojo.SimpleNavigator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fully automatic Force: hit positive-value zombies (push them off the platform), never the negative
 * ones. Rules copied as-is from the reference mod's AutomaticForce / ForceTargetPriority:
 *  - point value from the zombie's name (first signed number, commas removed), otherwise from the
 *    helmet: diamond 30, gold/iron 10, anything else -30;
 *  - a zombie is negative if its value is below 0 or its name contains "-";
 *  - targets within 22 blocks, not more than 1.2 below you, at most 2.4 blocks height difference;
 *  - aim at 60% of the zombie's height, 2-tick attack cooldown, never swing while a negative zombie
 *    is under the crosshair.
 * Not copied: the reference mod's push-lane/edge-geometry planner (which zombie is closest to falling
 * off, from which side to hit it). This version picks the highest-value positive zombie, nearest first,
 * walks to it with SimpleNavigator's edge guard on (so it won't walk you off the platform), and hits.
 */
public final class AutomaticForce {
    private static final double SEARCH_RADIUS_SQ = 22.0 * 22.0;
    private static final double BELOW_TOLERANCE = 1.2;
    private static final double SAME_PLATFORM_Y_TOLERANCE = 2.4;
    private static final double ATTACK_MOVE_DIST = 3.0;
    private static final int ATTACK_COOLDOWN_TICKS = 2;
    private static final double TARGET_AIM_Y_FACTOR = 0.6;
    private static final Pattern POINTS = Pattern.compile("[-+]?\\d+");

    private static final PlayerController.Feature feature =
            PlayerController.feature("AutomaticForce", AutomaticForce::isActive, 10);
    private static final SimpleNavigator navigator = new SimpleNavigator();

    private static boolean running;
    private static boolean isPaused;
    private static int lastAttackTick = -1000;

    private AutomaticForce() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(AutomaticForce::tick);
    }

    private static boolean isActive() {
        return Config.get().fullyAutomaticForce && AutoDojo.isChallengeActive(AutoDojo.Challenge.FORCE);
    }

    private static void reset() {
        feature.cancel();
        navigator.reset();
        isPaused = false;
        if (running) {
            AutoDojo.setSubtitle("");
        }
        running = false;
        DojoPauseInput.reset();
    }

    static int pointValue(Zombie zombie) {
        String name = zombieName(zombie);
        Matcher m = POINTS.matcher(name.replace(",", ""));
        if (m.find()) {
            try {
                return Integer.parseInt(m.group());
            } catch (NumberFormatException ignored) {
                // fall through to helmet
            }
        }
        Item helmet = zombie.getItemBySlot(EquipmentSlot.HEAD).getItem();
        if (helmet == Items.DIAMOND_HELMET) return 30;
        if (helmet == Items.GOLDEN_HELMET || helmet == Items.IRON_HELMET) return 10;
        return -30;
    }

    static boolean isNegative(Zombie zombie) {
        return pointValue(zombie) < 0 || zombieName(zombie).contains("-");
    }

    private static String zombieName(Zombie zombie) {
        Component name = zombie.getCustomName();
        return name == null ? "" : name.getString();
    }

    private static boolean isPotentialTarget(LocalPlayer player, Zombie zombie) {
        return zombie.isAlive() && !zombie.isRemoved()
                && player.distanceToSqr(zombie) <= SEARCH_RADIUS_SQ
                && zombie.getY() >= player.getY() - BELOW_TOLERANCE
                && Math.abs(zombie.getY() - player.getY()) <= SAME_PLATFORM_Y_TOLERANCE;
    }

    private static void tick(Minecraft mc) {
        if (!isActive()) {
            if (running) {
                reset();
            }
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            reset();
            return;
        }
        running = true;
        feature.capture();

        if (AutoDojo.isAutomationBlockedByScreen()) {
            navigator.stop(feature);
            return;
        }
        if (AutoDojo.getSubtitle().isEmpty() && !isPaused) {
            AutoDojo.setSubtitle("\u00a77[\u00a7cSneak to pause\u00a77]");
        }
        if (DojoPauseInput.consumeSneakTap()) {
            isPaused = !isPaused;
            AutoDojo.setSubtitle(isPaused ? "\u00a77[\u00a7cPAUSED\u00a77]" : "\u00a77[\u00a7cSneak to pause\u00a77]");
        }
        if (isPaused) {
            navigator.stop(feature);
            return;
        }

        Zombie target = pickTarget(mc, player);
        if (target == null) {
            navigator.stop(feature);
            return;
        }

        Vec3 aimPoint = new Vec3(target.getX(), target.getY() + target.getBbHeight() * TARGET_AIM_Y_FACTOR, target.getZ());
        boolean inReach = navigator.walkToward(feature, target.position(), ATTACK_MOVE_DIST, true);
        if (!inReach) {
            return;
        }
        feature.rotateTo(yawTo(player, aimPoint), pitchTo(player, aimPoint), 100, 360.0F, 2.0F, 0.0F);

        if (player.tickCount - lastAttackTick < ATTACK_COOLDOWN_TICKS) {
            return;
        }
        // Never swing if the crosshair is on a negative zombie (reference mod's swingBlockReason).
        if (mc.hitResult instanceof EntityHitResult hit) {
            Entity under = hit.getEntity();
            if (under instanceof Zombie z && z != target && isNegative(z)) {
                return;
            }
        }
        feature.attack(target);
        lastAttackTick = player.tickCount;
    }

    private static Zombie pickTarget(Minecraft mc, LocalPlayer player) {
        Zombie best = null;
        int bestValue = Integer.MIN_VALUE;
        double bestDistSq = Double.MAX_VALUE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof Zombie zombie) || !isPotentialTarget(player, zombie) || isNegative(zombie)) {
                continue;
            }
            int value = pointValue(zombie);
            double distSq = player.distanceToSqr(zombie);
            if (value > bestValue || (value == bestValue && distSq < bestDistSq)) {
                best = zombie;
                bestValue = value;
                bestDistSq = distSq;
            }
        }
        return best;
    }

    private static float yawTo(LocalPlayer player, Vec3 target) {
        Vec3 eye = player.getEyePosition();
        return (float) Math.toDegrees(Math.atan2(-(target.x - eye.x), target.z - eye.z));
    }

    private static float pitchTo(LocalPlayer player, Vec3 target) {
        Vec3 eye = player.getEyePosition();
        double dx = target.x - eye.x;
        double dz = target.z - eye.z;
        return (float) Math.toDegrees(-Math.atan2(target.y - eye.y, Math.sqrt(dx * dx + dz * dz)));
    }
}
