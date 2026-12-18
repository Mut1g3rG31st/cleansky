package dev.cleansky.features.dungeons.puzzles;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Blaze Solver: shows the order to shoot the blazes. Port of the reference mod's BlazeSolver +
 * BlazeLogic: blaze name tags "[Lv..] Blaze cur/max❤" in the room are sorted by max HP (highest
 * first when the room is solved from the top, i.e. no cobblestone platform at room 15/118/14,
 * otherwise lowest first). Next three: green, orange, red (fill 0.32, others white 0.12), with lines
 * to the next blaze; plus the efficient standing spot (green, room 20/11 at y 103 or 53) and the
 * etherwarp target (cyan, y 85) when there is a platform.
 *
 * <p>Simplifications: name tags are rescanned every tick instead of via entity-data/remove/death
 * packet mixins; a tag is dropped when its blaze (entity id - 1) is dead or gone.
 */
public final class BlazeSolver {
    private static final Pattern HP = Pattern.compile("^\\[Lv\\d+]\\s+[^A-Za-z0-9]*Blaze\\s+([\\d,]+)/([\\d,]+)\\s*❤?$");
    private static final float[][] COLORS = {{0F, 1F, 0F}, {1F, 200 / 255F, 0F}, {1F, 0F, 0F}};

    private record BlazeTag(ArmorStand entity, int maxHp) {}

    private static ClientLevel world;
    private static boolean inBlaze;
    private static boolean hasPlatform;
    private static boolean roomSetup;
    private static String roomKey;
    private static final Map<UUID, BlazeTag> tags = new LinkedHashMap<>();
    private static List<BlazeTag> blazes = List.of();
    private static Vec3 efficientPos;
    private static Vec3 etherToPos;

    private BlazeSolver() {}

    private static boolean enabled() {
        return Config.get().blazeSolver && ScoreboardUtil.inDungeon() && !DungeonState.inBoss();
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (world != mc.level) {
                reset();
                world = mc.level;
            }
            if (!enabled()) {
                reset();
            } else {
                tick(mc);
            }
        });
        WorldRender.register(BlazeSolver::render);
    }

    private static void reset() {
        inBlaze = false;
        hasPlatform = false;
        roomSetup = false;
        roomKey = null;
        tags.clear();
        blazes = List.of();
        efficientPos = null;
        etherToPos = null;
    }

    static Integer maxHealth(String raw) {
        Matcher m = HP.matcher(raw.replaceAll("(?i)§[0-9A-FK-ORX]", "").trim());
        if (!m.matches()) {
            return null;
        }
        try {
            int cur = Integer.parseInt(m.group(1).replace(",", ""));
            int max = Integer.parseInt(m.group(2).replace(",", ""));
            return max > 0 && cur >= 1 && cur <= max ? max : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean isBlazeRoom(DungeonRooms.Room room) {
        return room != null && "puzzle".equals(room.type())
                && ("Blaze".equals(room.name()) || "Lower Blaze".equals(room.name()) || "Higher Blaze".equals(room.name()));
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null) {
            return;
        }
        tags.values().removeIf(t -> {
            if (t.entity().isRemoved() || !t.entity().isAlive()) {
                return true;
            }
            Entity blaze = mc.level.getEntity(t.entity().getId() - 1);
            return blaze instanceof LivingEntity l && l.isDeadOrDying();
        });
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ArmorStand stand) {
                Component name = stand.getCustomName();
                Integer hp = name != null ? maxHealth(name.getString()) : null;
                if (stand.isAlive() && hp != null) {
                    tags.put(stand.getUUID(), new BlazeTag(stand, hp));
                } else {
                    tags.remove(stand.getUUID());
                }
            }
        }
        DungeonRooms.Room room = DungeonRooms.current();
        if (isBlazeRoom(room) && room.hasRotation()) {
            String key = room.centerX() + "," + room.centerZ();
            if (!key.equals(roomKey)) {
                roomKey = key;
                roomSetup = false;
                efficientPos = null;
                etherToPos = null;
            }
            if (!roomSetup) {
                int[] platform = room.fromComp(15, 14);
                int[] route = room.fromComp(20, 11);
                hasPlatform = switch (room.name()) {
                    case "Higher Blaze" -> true;
                    case "Lower Blaze" -> false;
                    default -> mc.level.getBlockState(new BlockPos(platform[0], 118, platform[1])).getBlock() == Blocks.COBBLESTONE;
                };
                efficientPos = new Vec3(route[0] + 0.5, hasPlatform ? 103.0 : 53.0, route[1] + 0.5);
                etherToPos = hasPlatform ? new Vec3(route[0] + 0.5, 85.0, route[1] + 0.5) : null;
                roomSetup = true;
            }
        }
        refresh(room);
    }

    private static void refresh(DungeonRooms.Room room) {
        inBlaze = enabled() && isBlazeRoom(room);
        if (!inBlaze) {
            blazes = List.of();
            return;
        }
        List<BlazeTag> candidates = new ArrayList<>();
        for (BlazeTag t : tags.values()) {
            if (t.entity().isAlive() && Math.abs(t.entity().getX() - room.centerX()) <= 16.0
                    && Math.abs(t.entity().getZ() - room.centerZ()) <= 16.0) {
                candidates.add(t);
            }
        }
        boolean descending = "Lower Blaze".equals(room.name()) || (!"Higher Blaze".equals(room.name()) && !hasPlatform);
        Comparator<BlazeTag> byHp = Comparator.comparingInt(BlazeTag::maxHp);
        candidates.sort(descending ? byHp.reversed() : byHp);
        blazes = List.copyOf(candidates);
    }

    private static void box(WorldRender.Frame frame, AABB box, float[] c, float alpha) {
        Esp.box(frame, box, c[0], c[1], c[2], alpha, 1.0F, Config.get().dungeonESPThroughWalls, 0.02F, true);
    }

    private static void render(WorldRender.Frame frame) {
        if (!enabled() || !inBlaze || world != Minecraft.getInstance().level) {
            return;
        }
        if (efficientPos != null) {
            box(frame, AABB.unitCubeFromLowerCorner(efficientPos.subtract(0.5, 0.0, 0.5)), new float[] {0F, 1F, 0F}, 0.4F);
        }
        if (etherToPos != null) {
            box(frame, AABB.unitCubeFromLowerCorner(etherToPos.subtract(0.5, 0.0, 0.5)), new float[] {0F, 1F, 1F}, 0.4F);
        }
        for (int i = 0; i < blazes.size(); i++) {
            BlazeTag b = blazes.get(i);
            float[] c = i < COLORS.length ? COLORS[i] : new float[] {1F, 1F, 1F};
            AABB area = b.entity().getBoundingBox().inflate(0.5, 1.0, 0.5).move(0.0, -1.0, 0.0);
            box(frame, area, c, i < 3 ? 0.32F : 0.12F);
            if (i < Math.min(2, blazes.size() - 1)) {
                Esp.line(frame, area.getCenter(), blazes.get(i + 1).entity().getBoundingBox().inflate(0.5, 1.0, 0.5)
                        .move(0.0, -1.0, 0.0).getCenter(), c[0], c[1], c[2], 1.0F, 0.05F, true);
            }
        }
    }
}
