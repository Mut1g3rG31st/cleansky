package dev.cleansky.features.carnival;

import com.mojang.authlib.properties.Property;
import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Locale;
import java.util.UUID;

/**
 * Automatic Carnival Fishing (port of the reference mod's AutomaticCarnivalFishing +
 * CarnivalFishMotionTracker): with the Carnival Rod, optionally first does the safe water approach
 * (look -45/20, sneak forward 0.5 s), then picks the best fish within 16 blocks (yellow > blue > red,
 * then the closest; must be visible, not more than 2.25 blocks below you, pitch ≤ 55° and next to
 * water), leads its movement (6-tick samples × prediction 50–300 %), casts when the aim is within
 * 1.3°, reels while the "||||" hook bar is shown and ends the cast when it shows "points", after
 * 36 ticks without a bar, or when the hook is gone for 10 ticks. Pause with the Carnival HUD.
 *
 * <p>Simplified: camera speed derived from the smoothing setting instead of the original's
 * response-time engine; clicks are not server-confirmed.
 */
public final class CarnivalFishing {
    private static final String OWNER = "carnival_automatic_fishing";

    private static final class Motion {
        Vec3 previous;
        Vec3 current;
        long sampleTick;
        long observedTick;
    }

    private enum Approach { AIMING, MOVING, WAITING_ONE_TICK, COMPLETE }

    private static final HashMap<UUID, Motion> motion = new HashMap<>();
    private static final PlayerController.Feature control = PlayerController.feature(OWNER,
            () -> Config.get().autoCarnivalFishingEnabled && Minecraft.getInstance().gui.screen() == null
                    && CarnivalRules.play() == CarnivalRules.Play.FISHING, 10);
    private static ClientLevel observedLevel;
    private static long castAtTick;
    private static UUID castFishId;
    private static UUID reelStandId;
    private static Approach approach = Approach.AIMING;
    private static long approachStartedAt;
    private static long forwardReleasedTick = Long.MIN_VALUE;
    private static boolean movementOwned;

    private CarnivalFishing() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(CarnivalFishing::tick);
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
    }

    private static void tick(Minecraft mc) {
        if (mc.level != observedLevel) {
            reset();
            observedLevel = mc.level;
        }
        if (!Config.get().autoCarnivalFishingEnabled) {
            reset();
            return;
        }
        LocalPlayer p = mc.player;
        if (mc.level == null || p == null || mc.gui.screen() != null || !ScoreboardUtil.inSkyblock()
                || CarnivalRules.play() != CarnivalRules.Play.FISHING) {
            resetRuntime();
            return;
        }
        if (CarnivalAutomationHud.activate(OWNER, "Fishing")) {
            control.cancel();
            stopApproach();
            approach = Approach.AIMING;
            control.clearAim();
            return;
        }
        control.capture();
        int rod = CarnivalRules.hotbarSlotContaining(p, "carnival rod");
        if (rod < 0) {
            resetRuntime();
            return;
        }
        if (p.getInventory().getSelectedSlot() != rod) {
            control.selectHotbar(rod);
            return;
        }
        if (castFishId != null) {
            processCast(mc.level, p);
        } else {
            processWaiting(mc.level, p);
        }
    }

    private static boolean aim(LocalPlayer p, float yaw, float pitch) {
        control.rotateTo(yaw, pitch, 100, CarnivalRules.speed(Config.get().autoCarnivalFishingRotateSmoothing), 0.35F, 0.0F);
        return true;
    }

    private static boolean aimAt(LocalPlayer p, Vec3 target) {
        float[] yp = CarnivalRules.yawPitch(target, p.getEyePosition());
        return aim(p, yp[0], yp[1]);
    }

    private static boolean settledAt(LocalPlayer p, Vec3 target) {
        float[] yp = CarnivalRules.yawPitch(target, p.getEyePosition());
        return CarnivalRules.settled(p, yp[0], yp[1], 1.3F);
    }

    private static Vec3 aimPoint(ArmorStand s) {
        return s.getEyePosition().add(0, 0.2, 0);
    }

    private static void processWaiting(ClientLevel level, LocalPlayer p) {
        if (Config.get().autoCarnivalFishingSafeApproach) {
            if (runApproach(p, level.getGameTime())) {
                return;
            }
        } else if (approach != Approach.COMPLETE) {
            stopApproach();
            approach = Approach.COMPLETE;
            control.clearAim();
        }
        stopApproach();
        long tick = level.getGameTime();
        ArmorStand target = findFish(level, p, tick);
        if (target == null) {
            control.clearAim();
            return;
        }
        Vec3 live = aimPoint(target);
        Motion m = motion.get(target.getUUID());
        boolean ready = m != null && m.current != null;
        Vec3 pos = ready ? m.current.add(m.current.subtract(m.previous).scale(Math.clamp(Config.get().autoCarnivalFishingPrediction, 50, 300) / 100.0)) : live;
        aimAt(p, pos);
        if (ready && settledAt(p, pos) && control.useItem()) {
            castAtTick = tick;
            castFishId = target.getUUID();
            reelStandId = null;
        }
    }

    private static void processCast(ClientLevel level, LocalPlayer p) {
        stopApproach();
        long tick = level.getGameTime();
        FishingHook hook = p.fishing;
        if (hook == null && tick - castAtTick > 10) {
            clearCast();
            return;
        }
        ArmorStand bar = findHookBar(level, hook != null ? hook.getBoundingBox() : null);
        if (bar != null) {
            reelStandId = bar.getUUID();
        }
        ArmorStand current = reelStandId != null && level.getEntity(reelStandId) instanceof ArmorStand a ? a : null;
        if (reelStandId != null && current == null) {
            clearCast();
            return;
        }
        ArmorStand castTarget = null;
        if (castFishId != null && level.getEntity(castFishId) instanceof ArmorStand a && a.isAlive() && visible(level, p, aimPoint(a))) {
            castTarget = a;
        }
        if (current == null && castTarget == null && tick - castAtTick > 10) {
            clearCast();
            return;
        }
        ArmorStand target = current != null ? current : castTarget;
        if (target != null && target.isAlive()) {
            aimAt(p, aimPoint(target));
            if (reelStandId != null) {
                if (target.getCustomName() != null && target.getCustomName().getString().toLowerCase(Locale.ROOT).contains("points")) {
                    clearCast();
                    return;
                }
                control.useItem();
                return;
            }
        }
        if (tick - castAtTick > 36) {
            ArmorStand hookBar = findHookBar(level, hook != null ? hook.getBoundingBox() : null);
            if (hookBar != null) {
                reelStandId = hookBar.getUUID();
                aimAt(p, aimPoint(hookBar));
                control.useItem();
            } else if (control.useItem()) {
                clearCast();
            }
        }
    }

    private static String profileData(ItemStack stack) {
        ResolvableProfile profile = stack.get(DataComponents.PROFILE);
        if (profile == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Property prop : profile.partialProfile().properties().values()) {
            sb.append(prop.value()).append('\n');
        }
        return sb.toString();
    }

    private static int priority(ArmorStand s) {
        ItemStack head = s.getItemBySlot(EquipmentSlot.HEAD);
        if (head.isEmpty() || !head.is(Items.PLAYER_HEAD)) {
            return 0;
        }
        return CarnivalRules.fishPriority(profileData(head), head.getHoverName().getString());
    }

    private static ArmorStand findFish(ClientLevel level, LocalPlayer p, long tick) {
        ArmorStand best = null;
        int bestPrio = 0;
        for (ArmorStand s : level.getEntitiesOfClass(ArmorStand.class, p.getBoundingBox().inflate(16.0), a -> a.isAlive() && !a.isRemoved())) {
            if (s.getCustomName() != null && s.getCustomName().getString().toLowerCase(Locale.ROOT).contains("points")) {
                continue;
            }
            int prio = priority(s);
            if (prio <= 0 || !fishable(level, p, s)) {
                continue;
            }
            observe(s.getUUID(), aimPoint(s), tick);
            if (best == null || prio > bestPrio || (prio == bestPrio && s.distanceToSqr(p) < best.distanceToSqr(p))) {
                best = s;
                bestPrio = prio;
            }
        }
        return best;
    }

    private static void observe(UUID id, Vec3 pos, long tick) {
        Motion m = motion.get(id);
        if (m != null && tick - m.observedTick <= 20) {
            if (m.observedTick != tick) {
                m.observedTick = tick;
                if (tick - m.sampleTick >= 6) {
                    if (m.current != null) {
                        m.previous = m.current;
                    }
                    m.current = pos;
                    m.sampleTick = tick;
                }
            }
        } else {
            Motion fresh = new Motion();
            fresh.previous = pos;
            fresh.sampleTick = tick;
            fresh.observedTick = tick;
            motion.put(id, fresh);
        }
    }

    private static boolean fishable(ClientLevel level, LocalPlayer p, ArmorStand s) {
        Vec3 target = aimPoint(s);
        if (target.y < p.getY() - 2.25) {
            return false;
        }
        if (CarnivalRules.yawPitch(target, p.getEyePosition())[1] > 55.0F || !visible(level, p, target)) {
            return false;
        }
        BlockPos origin = BlockPos.containing(target);
        for (int dy = -2; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (level.getFluidState(origin.offset(dx, dy, dz)).is(FluidTags.WATER)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean visible(ClientLevel level, LocalPlayer p, Vec3 target) {
        return level.clip(new ClipContext(p.getEyePosition(), target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, (Entity) p))
                .getType() != HitResult.Type.BLOCK;
    }

    private static ArmorStand findHookBar(ClientLevel level, AABB box) {
        if (box == null) {
            return null;
        }
        ArmorStand best = null;
        for (ArmorStand s : level.getEntitiesOfClass(ArmorStand.class, box.inflate(3.0),
                a -> a.getCustomName() != null && CarnivalRules.isHookBar(a.getCustomName().getString()))) {
            if (best == null || s.distanceToSqr(box.getCenter()) < best.distanceToSqr(box.getCenter())) {
                best = s;
            }
        }
        return best;
    }

    /** Safe water approach: look -45/20, sneak forward for 0.5 s, wait one tick. Returns true while busy. */
    private static boolean runApproach(LocalPlayer p, long tick) {
        Minecraft mc = Minecraft.getInstance();
        switch (approach) {
            case AIMING -> {
                aim(p, -45.0F, 20.0F);
                if (!CarnivalRules.settled(p, -45.0F, 20.0F, 1.3F)) {
                    return true;
                }
                control.setKeyDown(mc.options.keyShift, true);
                control.setKeyDown(mc.options.keyUp, true);
                movementOwned = true;
                approachStartedAt = System.nanoTime();
                approach = Approach.MOVING;
                return true;
            }
            case MOVING -> {
                control.setKeyDown(mc.options.keyShift, true);
                control.setKeyDown(mc.options.keyUp, true);
                if (System.nanoTime() - approachStartedAt < 500_000_000L) {
                    return true;
                }
                control.setKeyDown(mc.options.keyUp, false);
                forwardReleasedTick = tick;
                approach = Approach.WAITING_ONE_TICK;
                return true;
            }
            case WAITING_ONE_TICK -> {
                control.setKeyDown(mc.options.keyUp, false);
                if (tick <= forwardReleasedTick) {
                    return true;
                }
                control.setKeyDown(mc.options.keyShift, false);
                movementOwned = false;
                approach = Approach.COMPLETE;
                control.clearAim();
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    private static void stopApproach() {
        if (movementOwned) {
            Minecraft mc = Minecraft.getInstance();
            control.setKeyDown(mc.options.keyUp, false);
            control.setKeyDown(mc.options.keyShift, false);
            movementOwned = false;
        }
    }

    private static void clearCast() {
        if (castFishId != null) {
            motion.remove(castFishId);
        }
        castAtTick = 0;
        castFishId = null;
        reelStandId = null;
        control.clearAim();
    }

    private static void resetRuntime() {
        stopApproach();
        control.cancel();
        approach = Approach.AIMING;
        clearCast();
        motion.clear();
    }

    private static void reset() {
        resetRuntime();
        CarnivalAutomationHud.deactivate(OWNER);
        observedLevel = null;
    }
}
