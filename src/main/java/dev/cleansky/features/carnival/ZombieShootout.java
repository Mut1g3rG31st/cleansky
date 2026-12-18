package dev.cleansky.features.carnival;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/**
 * Automatic Zombie Shootout (port of the reference mod's AutoCarnival): with the Carnival Dart Tube,
 * shoots lit redstone lamps first (12 fixed lamp positions), otherwise the zombie with the best helmet
 * (diamond > gold > iron > leather, then the closest), aiming ahead of its head by its movement over
 * the last 6 ticks scaled by your ping (ping/100 × (1 + smoothing/10)). Shot cooldown 2–6 ticks from
 * the ping, aim tolerance 1.3°. Pause with the Carnival HUD (tap sneak).
 *
 * <p>Simplified: camera speed is a fixed degrees-per-second value derived from the smoothing setting
 * (the original uses its response-time rotation engine); the shot is not confirmed by the server.
 */
public final class ZombieShootout {
    private static final String OWNER = "carnival_zombie_shootout";
    private static final List<BlockPos> LAMPS = List.of(new BlockPos(-96, 76, 61), new BlockPos(-99, 77, 62),
            new BlockPos(-102, 75, 62), new BlockPos(-106, 77, 61), new BlockPos(-109, 75, 60), new BlockPos(-112, 76, 58),
            new BlockPos(-115, 77, 55), new BlockPos(-117, 76, 52), new BlockPos(-118, 76, 49), new BlockPos(-119, 75, 45),
            new BlockPos(-119, 77, 42), new BlockPos(-118, 76, 39));

    private static final class Motion {
        Vec3 previous;
        Vec3 current;
        long sampleTick = Long.MIN_VALUE;
    }

    private record Target(Vec3 position, UUID zombie) {}

    private static final HashMap<UUID, Motion> motion = new HashMap<>();
    private static long lastShotTick = Long.MIN_VALUE;
    private static final PlayerController.Feature control = PlayerController.feature(OWNER,
            () -> Config.get().autoCarnivalEnabled && Minecraft.getInstance().gui.screen() == null
                    && CarnivalRules.play() == CarnivalRules.Play.ZOMBIE_SHOOTOUT, 10);

    private ZombieShootout() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(ZombieShootout::tick);
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
    }

    private static void tick(Minecraft mc) {
        if (!Config.get().autoCarnivalEnabled || mc.level == null || mc.player == null) {
            reset();
            return;
        }
        if (mc.gui.screen() != null || !ScoreboardUtil.inSkyblock() || CarnivalRules.play() != CarnivalRules.Play.ZOMBIE_SHOOTOUT) {
            reset();
            return;
        }
        if (CarnivalAutomationHud.activate(OWNER, "Zombie Shootout")) {
            clearTracking();
            return;
        }
        control.capture();
        LocalPlayer p = mc.player;
        int dart = CarnivalRules.hotbarSlotContaining(p, "carnival dart tube");
        if (dart < 0) {
            clearTracking();
            return;
        }
        if (p.getInventory().getSelectedSlot() != dart) {
            control.selectHotbar(dart);
            control.clearAim();
            return;
        }
        long tick = mc.level.getGameTime();
        Target target = litLamp(mc.level);
        if (target == null) {
            target = zombie(mc.level, p, tick);
        }
        if (target == null) {
            control.clearAim();
            return;
        }
        float[] yp = CarnivalRules.yawPitch(target.position(), p.getEyePosition());
        control.rotateTo(yp[0], yp[1], 100, CarnivalRules.speed(Config.get().autoCarnivalZombieRotateSmoothing), 0.35F, 0.0F);
        if (CarnivalRules.settled(p, yp[0], yp[1], 1.3F)) {
            long cooldown = CarnivalRules.zombieShotCooldownTicks(Config.get().autoCarnivalPing);
            if ((lastShotTick == Long.MIN_VALUE || tick - lastShotTick >= cooldown) && control.useItem()) {
                lastShotTick = tick;
                if (target.zombie() != null) {
                    motion.remove(target.zombie());
                }
                control.clearAim();
            }
        }
    }

    private static Target litLamp(ClientLevel level) {
        for (BlockPos pos : LAMPS) {
            BlockState s = level.getBlockState(pos);
            if (s.is(Blocks.REDSTONE_LAMP) && s.getValue(RedstoneLampBlock.LIT)) {
                return new Target(new Vec3(pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5), null);
            }
        }
        return null;
    }

    private static int helmet(Zombie z) {
        ItemStack h = z.getItemBySlot(EquipmentSlot.HEAD);
        return h.is(Items.DIAMOND_HELMET) ? 4 : h.is(Items.GOLDEN_HELMET) ? 3 : h.is(Items.IRON_HELMET) ? 2 : h.is(Items.LEATHER_HELMET) ? 1 : 0;
    }

    private static Target zombie(ClientLevel level, LocalPlayer p, long tick) {
        Zombie best = null;
        for (Zombie z : level.getEntitiesOfClass(Zombie.class, p.getBoundingBox().inflate(32.0), z -> z.isAlive() && !z.isRemoved())) {
            Motion m = motion.computeIfAbsent(z.getUUID(), u -> new Motion());
            Vec3 head = z.getEyePosition().add(0, 0.6, 0);
            if (m.current == null) {
                m.current = head;
                m.sampleTick = tick;
            } else if (tick - m.sampleTick >= 6) {
                m.previous = m.current;
                m.current = head;
                m.sampleTick = tick;
            }
            if (best == null || helmet(z) > helmet(best) || (helmet(z) == helmet(best) && z.distanceToSqr(p) < best.distanceToSqr(p))) {
                best = z;
            }
        }
        if (best == null || helmet(best) <= 0) {
            return null;
        }
        Motion m = motion.get(best.getUUID());
        if (m == null || m.previous == null || m.current == null) {
            return null;
        }
        double lead = CarnivalRules.predictionScale(Config.get().autoCarnivalPing, Config.get().autoCarnivalZombieRotateSmoothing);
        return new Target(m.current.add(m.current.subtract(m.previous).scale(lead)), best.getUUID());
    }

    private static void clearTracking() {
        control.cancel();
        motion.clear();
    }

    private static void reset() {
        clearTracking();
        lastShotTick = Long.MIN_VALUE;
        CarnivalAutomationHud.deactivate(OWNER);
    }
}
