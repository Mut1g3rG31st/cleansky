package dev.cleansky.features.dojo;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.util.ClickCadence;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Dojo Clicker: while you physically hold left click in the Force challenge (or in Discipline with
 * "Fully automatic Discipline" off), clicks for you at the configured CPS (6-16, default 10).
 * Same conditions as the reference mod's Clicker: mouse grabbed, no container screen open, only in
 * those two challenges. In Discipline it first switches to the sword matching the zombie's helmet
 * and skips that click, exactly like the original.
 *
 * <p>Simplification: the original waits for a network "receipt" that each click was really sent
 * before counting it. Here a click counts as delivered as soon as it is made.
 */
public final class Clicker {
    private static final PlayerController.Feature feature =
            PlayerController.feature("DojoClicker", Clicker::enabled, 0);
    private static final ClickCadence cadence = new ClickCadence();

    private Clicker() {}

    public static void init() {
        ClientTickEvents.START_CLIENT_TICK.register(Clicker::tick);
    }

    private static boolean disciplineAssist() {
        return AutoDojo.isChallengeActive(AutoDojo.Challenge.DISCIPLINE) && !Config.get().fullyAutomaticDiscipline;
    }

    private static boolean enabled() {
        return Config.get().dojoClickerEnabled
                && (AutoDojo.isChallengeActive(AutoDojo.Challenge.FORCE) || disciplineAssist());
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || !enabled() || AutoDojo.isAutomationBlockedByScreen()
                || !mc.mouseHandler.isMouseGrabbed() || !mc.options.keyAttack.isDown()) {
            feature.cancel();
            cadence.reset();
            return;
        }

        cadence.tick(Math.max(6, Math.min(16, Config.get().dojoClickerCps)));
        if (!cadence.ready()) {
            return;
        }

        Entity target = mc.hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;
        if (disciplineAssist() && Config.get().disciplineSwordAssist && target instanceof Zombie zombie) {
            Item helmet = zombie.getItemBySlot(EquipmentSlot.HEAD).getItem();
            Item required = Discipline.requiredSwordForHelmet(helmet);
            if (required != null && player.getMainHandItem().getItem() != required) {
                Discipline.swapToCorrectSword(helmet);
                return; // like the original: no click until the right sword is in hand
            }
        }

        feature.capture();
        if (!feature.getOwnsInput()) {
            return; // a fully automatic discipline is in control
        }
        if (target != null && target.isAlive() && !target.isRemoved()) {
            feature.attack(target);
        } else {
            player.resetAttackStrengthTicker();
            player.swing(InteractionHand.MAIN_HAND); // attack() swings itself
        }
        cadence.delivered();
    }
}
