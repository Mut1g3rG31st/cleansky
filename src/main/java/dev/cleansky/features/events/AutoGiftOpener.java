package dev.cleansky.features.events;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Auto Gift Opener (<b>not in the original</b> – added at the user's request): turns toward the nearest
 * placed White, Green or Red Gift within 3.5 blocks and right-clicks it (same ranges, rescan every
 * 3 ticks and 250 ms click gap as the Auto Cake Eater). No walking. If the crosshair can't land on the
 * gift within 20 ticks, it's skipped for 2 s.
 *
 * <p>A gift is an armor stand whose head item is called "White Gift", "Green Gift" or "Red Gift", or
 * an armor stand with (or right below) a "CLICK TO OPEN" name tag. Clicks at most every 250 ms and the
 * same gift at most every 2 s, only in SkyBlock and with no screen open.
 */
public final class AutoGiftOpener {
    private static final double TARGET_RANGE = 3.5;
    private static final double MAX_CLICK_RANGE = 3.9;
    private static final int TARGET_RECHECK_TICKS = 3;
    private static final long CLICK_COOLDOWN_MS = 250L;
    private static final long SAME_GIFT_COOLDOWN_MS = 2000L;
    private static final String[] GIFT_NAMES = {"white gift", "green gift", "red gift"};

    private static final PlayerController.Feature feature =
            PlayerController.feature("AutoGiftOpener", () -> Config.get().autoGiftOpenerEnabled, 0);
    private static final Map<UUID, Long> clicked = new HashMap<>();
    private static long lastClickMs;
    private static UUID target;
    private static int tickCounter;
    private static int aimTicks;

    private AutoGiftOpener() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(AutoGiftOpener::tick);
    }

    private static void tick(Minecraft mc) {
        boolean enabled = Config.get().autoGiftOpenerEnabled;
        if (!enabled) {
            if (target != null) {
                target = null;
                feature.cancel();
            }
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null || !ScoreboardUtil.inSkyblock()) {
            if (target != null) {
                target = null;
                feature.cancel();
            }
            return;
        }
        long now = System.currentTimeMillis();
        clicked.entrySet().removeIf(e -> e.getValue() <= now);

        if (target == null) {
            if (++tickCounter % TARGET_RECHECK_TICKS != 0) {
                return;
            }
            ArmorStand best = null;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof ArmorStand stand && stand.isAlive() && player.distanceTo(stand) <= TARGET_RANGE
                        && !clicked.containsKey(stand.getUUID()) && !stand.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                        && isGift(mc, stand)
                        && (best == null || player.distanceToSqr(stand) < player.distanceToSqr(best))) {
                    best = stand;
                }
            }
            if (best != null) {
                target = best.getUUID();
                aimTicks = 0;
            }
            return;
        }

        ArmorStand stand = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ArmorStand s && s.getUUID().equals(target)) {
                stand = s;
                break;
            }
        }
        if (stand == null || !stand.isAlive() || player.distanceTo(stand) > MAX_CLICK_RANGE) {
            target = null;
            feature.cancel();
            return;
        }
        feature.capture();
        boolean settled = feature.lookAt(aimPoint(stand));
        if (!settled || now - lastClickMs < CLICK_COOLDOWN_MS) {
            return;
        }
        // click whatever part of the gift the crosshair is on (head stand or its name tag stand)
        Entity hitEntity = mc.hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;
        Entity clickOn = hitEntity instanceof ArmorStand hs && (hs == stand || isGift(mc, hs)) ? hs : stand;
        if (feature.interact(clickOn)) {
            lastClickMs = now;
            clicked.put(stand.getUUID(), now + SAME_GIFT_COOLDOWN_MS);
            clicked.put(clickOn.getUUID(), now + SAME_GIFT_COOLDOWN_MS);
            target = null;
            feature.clearAim();
            feature.cancel();
        } else if (++aimTicks > 20) {
            // crosshair never landed on it (hitbox elsewhere) – skip this gift for a moment
            clicked.put(stand.getUUID(), now + SAME_GIFT_COOLDOWN_MS);
            target = null;
            feature.cancel();
        }
    }

    /**
     * The gift is the head block worn by the armor stand, so aim at the middle of the head (the stand's
     * eye height: 1.78 for a normal stand, 0.89 for a small one), not at the middle of its hitbox, which
     * sits lower and missed the block.
     */
    private static Vec3 aimPoint(ArmorStand stand) {
        return new Vec3(stand.getX(), stand.getY() + stand.getEyeHeight(), stand.getZ());
    }

    private static String clean(String s) {
        return s.replaceAll("§.", "").toLowerCase(Locale.ROOT);
    }

    private static boolean isGiftName(String s) {
        String c = clean(s);
        for (String n : GIFT_NAMES) {
            if (c.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static String standName(ArmorStand stand) {
        Component name = stand.getCustomName();
        return name == null ? "" : clean(name.getString());
    }

    private static boolean isGift(Minecraft mc, ArmorStand stand) {
        ItemStack head = stand.getItemBySlot(EquipmentSlot.HEAD);
        if (!head.isEmpty() && isGiftName(head.getHoverName().getString())) {
            return true;
        }
        String own = standName(stand);
        if (own.contains("click to open") || isGiftName(own)) {
            return true;
        }
        if (head.isEmpty()) {
            return false;
        }
        // name tags of a placed gift sit on separate stands just above the head stand
        for (Entity e : mc.level.getEntities(stand, stand.getBoundingBox().inflate(0.6, 2.5, 0.6))) {
            if (e instanceof ArmorStand tag && Math.abs(tag.getX() - stand.getX()) < 0.6
                    && Math.abs(tag.getZ() - stand.getZ()) < 0.6 && tag.getY() >= stand.getY()) {
                String n = standName(tag);
                if (n.contains("click to open") || isGiftName(n)) {
                    return true;
                }
            }
        }
        return false;
    }
}
