package dev.cleansky.features.dungeons;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.AlertBanner;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Mimic helper (user request, <b>not in the original</b>): in dungeons, trapped chests (the Mimic chest)
 * within 20 blocks get a red box and a "Mimic" label. The Mimic itself is a baby zombie without armor; when
 * one of those dies, "Mimic killed!" is shown (banner + your own chat, nothing is sent) and the labels turn
 * green. Reset on world change. Purely visual.
 */
public final class MimicHelper {
    private static final int RADIUS = 20;
    private static final Set<BlockPos> chests = new HashSet<>();
    private static final Map<Integer, Zombie> candidates = new HashMap<>();
    private static boolean killed;
    private static ClientLevel world;
    private static int tick;

    private MimicHelper() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(MimicHelper::onTick);
        WorldRender.register(MimicHelper::render);
        WorldText.register(MimicHelper::labels);
    }

    private static void onTick(Minecraft mc) {
        if (mc.level != world) {
            world = mc.level;
            chests.clear();
            candidates.clear();
            killed = false;
        }
        if (!Config.get().mimicHelper || mc.level == null || mc.player == null || !ScoreboardUtil.inDungeon()
                || DungeonState.inBoss()) {
            return;
        }
        if (tick++ % 20 == 0) {
            chests.clear();
            BlockPos center = mc.player.blockPosition();
            for (BlockPos p : BlockPos.betweenClosed(center.offset(-RADIUS, -8, -RADIUS), center.offset(RADIUS, 8, RADIUS))) {
                if (mc.level.getBlockState(p).is(Blocks.TRAPPED_CHEST)) {
                    chests.add(p.immutable());
                }
            }
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Zombie z && z.isBaby() && noArmor(z) && z.isAlive()) {
                candidates.putIfAbsent(z.getId(), z);
            }
        }
        var it = candidates.values().iterator();
        while (it.hasNext()) {
            Zombie z = it.next();
            if (z.isDeadOrDying() || (z.isRemoved() && z.getRemovalReason() == Entity.RemovalReason.KILLED)) {
                it.remove();
                if (!killed) {
                    killed = true;
                    Chat.info("\u00a7c\u00a7lMimic killed!");
                    AlertBanner.show("\u00a7cMimic killed!", "", 1.2F);
                }
            } else if (z.isRemoved()) {
                it.remove();
            }
        }
    }

    /** True once the Mimic of this run died (for the score estimate). */
    public static boolean killed() {
        return killed;
    }

    private static boolean noArmor(Zombie z) {
        return z.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && z.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                && z.getItemBySlot(EquipmentSlot.LEGS).isEmpty() && z.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    }

    private static boolean visible() {
        return Config.get().mimicHelper && !chests.isEmpty() && ScoreboardUtil.inDungeon();
    }

    private static void render(WorldRender.Frame frame) {
        if (!visible()) {
            return;
        }
        for (BlockPos p : chests) {
            AABB box = new AABB(p.getX() + 0.06, p.getY(), p.getZ() + 0.06, p.getX() + 0.94, p.getY() + 0.88, p.getZ() + 0.94);
            if (killed) {
                Esp.box(frame, box, 0.3F, 1F, 0.3F, 0.2F, 1F, true, 0.04F, true);
            } else {
                Esp.box(frame, box, 1F, 0.2F, 0.2F, 0.35F, 1F, true, 0.06F, true);
            }
        }
    }

    private static List<WorldText.Text> labels() {
        if (!visible()) {
            return List.of();
        }
        List<WorldText.Text> out = new ArrayList<>();
        for (BlockPos p : chests) {
            out.add(WorldText.timer(killed ? "Mimic killed" : "Mimic", p.getX() + 0.5, p.getY() + 1.6, p.getZ() + 0.5,
                    1.0F, killed ? 0xFF55FF55 : 0xFFFF5555));
        }
        return out;
    }
}
