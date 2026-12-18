package dev.cleansky.features.dojo;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Semi-automatic Discipline helper (not the full auto-combat version - that's AutomaticDiscipline,
 * separately). Modeled on the reference mod's Discipline.java: the Dojo Discipline challenge spawns
 * zombies wearing one of four helmet materials, each needing the matching sword material to count as
 * a hit. This intercepts your own attack via a genuine Fabric API event (AttackEntityCallback, no
 * mixin needed): if you're attacking a Discipline zombie with the wrong sword, it cancels that swing
 * and switches your hotbar to the right sword instead of wasting the hit, letting you then attack
 * again yourself with the correct sword equipped.
 *
 * Only active when "Fully automatic Discipline" (the separate, bigger feature) is off, same as the
 * reference mod - the two aren't meant to run together.
 */
public final class Discipline {
    private static final PlayerController.Feature feature =
            PlayerController.feature("DojoDiscipline", Discipline::isAssistActive, 10);

    private Discipline() {}

    public static void init() {
        AttackEntityCallback.EVENT.register(Discipline::onAttack);
    }

    private static boolean isAssistActive() {
        return Config.get().disciplineSwordAssist && !Config.get().fullyAutomaticDiscipline
                && AutoDojo.isChallengeActive(AutoDojo.Challenge.DISCIPLINE);
    }

    private static InteractionResult onAttack(net.minecraft.world.entity.player.Player player,
                                               net.minecraft.world.level.Level level,
                                               net.minecraft.world.InteractionHand hand,
                                               net.minecraft.world.entity.Entity entity,
                                               net.minecraft.world.phys.EntityHitResult hitResult) {
        if (!isAssistActive() || !(entity instanceof Zombie zombie)) {
            return InteractionResult.PASS;
        }
        Item helmet = zombie.getItemBySlot(EquipmentSlot.HEAD).getItem();
        Item requiredSword = requiredSwordForHelmet(helmet);
        if (requiredSword == null) {
            return InteractionResult.PASS;
        }
        if (player.getMainHandItem().getItem() == requiredSword) {
            return InteractionResult.PASS;
        }
        swapToCorrectSword(helmet);
        return InteractionResult.FAIL;
    }

    private static Item requiredSwordForHelmet(Item helmet) {
        if (helmet == Items.LEATHER_HELMET) {
            return Items.WOODEN_SWORD;
        } else if (helmet == Items.IRON_HELMET) {
            return Items.IRON_SWORD;
        } else if (helmet == Items.GOLDEN_HELMET) {
            return Items.GOLDEN_SWORD;
        } else if (helmet == Items.DIAMOND_HELMET) {
            return Items.DIAMOND_SWORD;
        }
        return null;
    }

    private static void swapToCorrectSword(Item helmet) {
        Item required = requiredSwordForHelmet(helmet);
        if (required == null || AutoDojo.isAutomationBlockedByScreen()) {
            return;
        }
        var mc = net.minecraft.client.Minecraft.getInstance();
        var player = mc.player;
        if (player == null) {
            return;
        }
        for (int i = 0; i < 9; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() == required) {
                feature.capture();
                feature.selectHotbar(i);
                return;
            }
        }
    }
}
