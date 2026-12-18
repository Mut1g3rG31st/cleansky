package dev.cleansky.features.dojo;

import dev.cleansky.Config;
import dev.cleansky.dojo.DojoPauseInput;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.dojo.SimpleNavigator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Fully automatic Discipline: finds the nearest Discipline zombie, walks to it, equips the sword
 * matching its helmet, and attacks until it's gone, then repeats. Modeled on the reference mod's
 * AutomaticDiscipline, with the same search radius (36 blocks) and attack cooldown (2 ticks), but
 * movement goes through SimpleNavigator (see that class) instead of the reference mod's tuned
 * pathfinding engine, and the attack call uses PlayerController.Feature#attack (see its own doc
 * comment for the one part of this chain that isn't confirmed against the reference sources).
 */
public final class AutomaticDiscipline {
    private static final double SEARCH_RADIUS = 36.0;
    private static final int ATTACK_COOLDOWN_TICKS = 2;

    private static final PlayerController.Feature feature =
            PlayerController.feature("AutomaticDiscipline", AutomaticDiscipline::isActive, 10);
    private static final SimpleNavigator navigator = new SimpleNavigator();

    private static boolean running;
    private static boolean isPaused;
    private static int lastAttackTick = -1000;

    private AutomaticDiscipline() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(AutomaticDiscipline::tick);
    }

    private static boolean isActive() {
        return Config.get().fullyAutomaticDiscipline && AutoDojo.isChallengeActive(AutoDojo.Challenge.DISCIPLINE);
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

    private static Item requiredSwordForHelmet(Item helmet) {
        if (helmet == Items.LEATHER_HELMET) return Items.WOODEN_SWORD;
        if (helmet == Items.IRON_HELMET) return Items.IRON_SWORD;
        if (helmet == Items.GOLDEN_HELMET) return Items.GOLDEN_SWORD;
        if (helmet == Items.DIAMOND_HELMET) return Items.DIAMOND_SWORD;
        return null;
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
            if (isPaused) {
                navigator.stop(feature);
            }
        }
        if (isPaused) {
            navigator.stop(feature);
            return;
        }

        Zombie target = findNearestDisciplineZombie(mc, player);
        if (target == null) {
            navigator.stop(feature);
            return;
        }

        Item helmet = target.getItemBySlot(EquipmentSlot.HEAD).getItem();
        Item required = requiredSwordForHelmet(helmet);
        if (required == null) {
            return;
        }
        int swordSlot = findSlotWithItem(player, required);
        if (swordSlot < 0) {
            navigator.stop(feature);
            return; // don't have the right sword; nothing more we can do automatically
        }
        if (feature.selectHotbar(swordSlot) == PlayerController.HotbarResult.SWAPPED) {
            return; // let the slot change take effect first
        }

        Vec3 targetPos = target.position();
        boolean arrived = navigator.walkToward(feature, targetPos);
        if (!arrived) {
            return;
        }
        navigator.stop(feature);
        feature.rotateTo(aimYaw(player, targetPos), aimPitch(player, targetPos), 100, 360.0F, 2.0F, 0.0F);
        if (player.tickCount - lastAttackTick >= ATTACK_COOLDOWN_TICKS) {
            feature.attack(target);
            lastAttackTick = player.tickCount;
        }
    }

    private static Zombie findNearestDisciplineZombie(Minecraft mc, LocalPlayer player) {
        Zombie nearest = null;
        double nearestDistSq = SEARCH_RADIUS * SEARCH_RADIUS;
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Zombie zombie) {
                ItemStack helmet = zombie.getItemBySlot(EquipmentSlot.HEAD);
                if (helmet.isEmpty() || requiredSwordForHelmet(helmet.getItem()) == null) {
                    continue;
                }
                double distSq = player.distanceToSqr(zombie);
                if (distSq < nearestDistSq) {
                    nearestDistSq = distSq;
                    nearest = zombie;
                }
            }
        }
        return nearest;
    }

    private static int findSlotWithItem(LocalPlayer player, Item item) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).getItem() == item) {
                return i;
            }
        }
        return -1;
    }

    private static float aimYaw(LocalPlayer player, Vec3 target) {
        Vec3 eye = player.getEyePosition();
        double dx = target.x - eye.x;
        double dz = target.z - eye.z;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private static float aimPitch(LocalPlayer player, Vec3 target) {
        Vec3 eye = player.getEyePosition();
        double dx = target.x - eye.x;
        double dy = target.y + 1.0 - eye.y;
        double dz = target.z - eye.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        return (float) Math.toDegrees(-Math.atan2(dy, dist));
    }
}
