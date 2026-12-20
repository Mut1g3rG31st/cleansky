package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * F7 phase 3 helpers (user request, <b>not in the original</b>):
 * <ul>
 *   <li><b>Terminal locations:</b> boxes and labels on every "Inactive Terminal", inactive device and
 *       "Not Activated" lever, found by their armor-stand names (no fixed coordinates), through walls.</li>
 *   <li><b>Arrow Align solver:</b> the 5x5 item-frame device (frames at x = -2, y 120–124, z 75–79, index i =
 *       y 120 + i % 5, z 75 + i / 5). Which of the nine known layouts is active is recognised from which frames
 *       hold an arrow; its target rotations come from Odin's solution table (BSD-3-Clause, see
 *       THIRD_PARTY_DATA.md). Each frame shows how many right-clicks it still needs. "Block wrong clicks"
 *       ignores clicks on frames that are already right (sneak overrides). Your own clicks are counted ahead so
 *       fast clicking doesn't overshoot.</li>
 *   <li><b>Lights / lever device (S2):</b> of the six levers at x 58/60/62, y 133–136, z 142 every lever that
 *       is still off is boxed red (positions as in Skyblocker's LightsOn; no code taken).</li>
 *   <li><b>Sharp Shooter solver:</b> the emerald block to shoot in the 3x3 target (around x 64–68,
 *       y 126–130, z 50) is boxed green.</li>
 * </ul>
 * Simon Says is its own solver ({@code simonsays/}). Not from the original.
 */
public final class F7Devices {
    private record Marker(Vec3 pos, String label, int rgb) {}

    private static final List<Marker> markers = new ArrayList<>();
    /** frame id -> needed rotation (0–7) */
    private static final Map<Integer, Integer> targets = new HashMap<>();
    private static final Map<Integer, ItemFrame> frames = new HashMap<>();
    /** frame id -> {rotation when clicked, clicks sent since} */
    private static final Map<Integer, int[]> pending = new HashMap<>();
    private static final List<BlockPos> emeralds = new ArrayList<>();
    private static final List<BlockPos> offLevers = new ArrayList<>();
    private static final BlockPos[] LIGHTS_LEVERS = {
            new BlockPos(62, 136, 142), new BlockPos(58, 136, 142), new BlockPos(60, 135, 142),
            new BlockPos(60, 134, 142), new BlockPos(62, 133, 142), new BlockPos(58, 133, 142)};
    /** Odin's Arrow Align solutions (BSD-3-Clause): target rotation per frame index, -1 = no arrow there. */
    private static final int[][] SOLUTIONS = {
            {7, 7, -1, -1, -1, 1, -1, -1, -1, -1, 1, 3, 3, 3, 3, -1, -1, -1, -1, 1, -1, -1, -1, 7, 1},
            {-1, -1, 7, 7, 5, -1, 7, 1, -1, 5, -1, -1, -1, -1, -1, -1, 7, 5, -1, 1, -1, -1, 7, 7, 1},
            {7, 7, -1, -1, -1, 1, -1, -1, -1, -1, 1, 3, -1, 7, 5, -1, -1, -1, -1, 5, -1, -1, -1, 3, 3},
            {5, 3, 3, 3, -1, 5, -1, -1, -1, -1, 7, 7, -1, -1, -1, 1, -1, -1, -1, -1, 1, 3, 3, 3, -1},
            {5, 3, 3, 3, 3, 5, -1, -1, -1, 1, 7, 7, -1, -1, 1, -1, -1, -1, -1, 1, -1, 7, 7, 7, 1},
            {7, 7, 7, 7, -1, 1, -1, -1, -1, -1, 1, 3, 3, 3, 3, -1, -1, -1, -1, 1, -1, 7, 7, 7, 1},
            {-1, -1, -1, -1, -1, 1, -1, 1, -1, 1, 1, -1, 1, -1, 1, 1, -1, 1, -1, 1, -1, -1, -1, -1, -1},
            {-1, -1, -1, -1, -1, 1, 3, 3, 3, 3, -1, -1, -1, -1, 1, 7, 7, 7, 7, 1, -1, -1, -1, -1, -1},
            {-1, -1, -1, -1, -1, -1, 1, -1, 1, -1, 7, 1, 7, 1, 3, 1, -1, 1, -1, 1, -1, -1, -1, -1, -1},
    };
    private static int tick;

    private F7Devices() {}

    /** F7/M7 boss. Device solvers only need "in a dungeon": their coordinates only exist in the F7 boss room. */
    private static boolean active() {
        return ScoreboardUtil.inDungeon() && ScoreboardUtil.dungeonFloor() == 7 && DungeonState.inBoss();
    }

    private static boolean devicesActive() {
        int floor = ScoreboardUtil.dungeonFloor();
        return ScoreboardUtil.inDungeon() && (floor == 7 || floor == -1);
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || tick++ % 5 != 0) {
                return;
            }
            markers.clear();
            frames.clear();
            targets.clear();
            emeralds.clear();
            offLevers.clear();
            Config c = Config.get();
            if (c.terminalWaypoints && active()) {
                scanStands(mc);
            }
            if (!devicesActive()) {
                pending.clear();
                return;
            }
            if (c.lightsDeviceSolver) {
                for (BlockPos p : LIGHTS_LEVERS) {
                    var st = mc.level.getBlockState(p);
                    if (st.is(Blocks.LEVER) && !st.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED)) {
                        offLevers.add(p);
                    }
                }
            }
            if (c.arrowAlignSolver) {
                scanArrows(mc);
            }
            if (c.sharpShooterSolver) {
                for (int x = 62; x <= 70; x++) {
                    for (int y = 124; y <= 132; y++) {
                        for (int z = 49; z <= 51; z++) {
                            BlockPos p = new BlockPos(x, y, z);
                            if (mc.level.getBlockState(p).is(Blocks.EMERALD_BLOCK)) {
                                emeralds.add(p);
                            }
                        }
                    }
                }
            }
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!level.isClientSide() || !(entity instanceof ItemFrame frame) || !targets.containsKey(frame.getId())) {
                return InteractionResult.PASS;
            }
            int left = remaining(frame);
            if (left == 0 && Config.get().arrowAlignBlockWrong && !player.isShiftKeyDown()) {
                return InteractionResult.FAIL;
            }
            int[] p = pending.computeIfAbsent(frame.getId(), k -> new int[] {frame.getRotation(), 0});
            if (p[0] != frame.getRotation()) {
                p[0] = frame.getRotation();
                p[1] = 0;
            }
            p[1]++;
            return InteractionResult.PASS;
        });
        WorldRender.register(frame -> {
            for (Marker m : markers) {
                float r = ((m.rgb >> 16) & 255) / 255f;
                float g = ((m.rgb >> 8) & 255) / 255f;
                float b = (m.rgb & 255) / 255f;
                Esp.box(frame, new AABB(m.pos.x - 0.5, m.pos.y, m.pos.z - 0.5, m.pos.x + 0.5, m.pos.y + 2, m.pos.z + 0.5),
                        r, g, b, 0.2F, 1.0F, true, 0.02F, true);
            }
            for (BlockPos p : offLevers) {
                Esp.box(frame, new AABB(p), 1F, 0.25F, 0.25F, 0.4F, 1.0F, true, 0.03F, true);
            }
            for (BlockPos p : emeralds) {
                Esp.box(frame, new AABB(p), 0.2F, 1F, 0.2F, 0.35F, 1.0F, true, 0.03F, true);
            }
        });
        WorldText.register(() -> {
            List<WorldText.Text> out = new ArrayList<>();
            Minecraft mc = Minecraft.getInstance();
            for (Marker m : markers) {
                String dist = mc.player == null ? "" : " \u00a77" + (int) mc.player.position().distanceTo(m.pos) + "m";
                out.add(WorldText.timer(m.label + dist, m.pos.x, m.pos.y + 2.4, m.pos.z, 1.2f, 0xFF000000 | m.rgb));
            }
            for (var e : frames.entrySet()) {
                int left = remaining(e.getValue());
                ItemFrame f = e.getValue();
                out.add(WorldText.timer(left == 0 ? "\u2714" : String.valueOf(left), f.getX() + 0.1, f.getY() - 0.15, f.getZ(),
                        0.8f, left == 0 ? 0xFF55FF55 : 0xFFFFFF55));
            }
            return out;
        });
    }

    private static int remaining(ItemFrame f) {
        Integer target = targets.get(f.getId());
        if (target == null) {
            return 0;
        }
        int rot = f.getRotation();
        int[] p = pending.get(f.getId());
        if (p != null) {
            if (p[0] == rot) {
                rot += p[1];
            } else {
                pending.remove(f.getId());
            }
        }
        return Math.floorMod(target - rot, 8);
    }

    private static String name(Entity e) {
        return e.getCustomName() == null ? "" : e.getCustomName().getString().replaceAll("\u00a7.", "").trim();
    }

    private static void scanStands(Minecraft mc) {
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand)) {
                continue;
            }
            String n = name(e);
            Vec3 pos = new Vec3(e.getX(), e.getY() - 1.0, e.getZ());
            switch (n) {
                case "Inactive Terminal" -> markers.add(new Marker(pos, "\u00a76Terminal", 0xFFAA00));
                case "Not Activated" -> markers.add(new Marker(pos, "\u00a7eLever", 0xFFFF55));
                case "Inactive" -> markers.add(new Marker(pos, "\u00a7bDevice", 0x55FFFF));
                default -> { }
            }
        }
    }

    private static void scanArrows(Minecraft mc) {
        ItemFrame[] grid = new ItemFrame[25];
        int[] current = new int[25];
        java.util.Arrays.fill(current, -1);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ItemFrame f) {
                BlockPos p = f.blockPosition();
                if (p.getX() == -2 && p.getY() >= 120 && p.getY() <= 124 && p.getZ() >= 75 && p.getZ() <= 79) {
                    int idx = (p.getZ() - 75) * 5 + (p.getY() - 120);
                    if (f.getItem().is(Items.ARROW)) {
                        grid[idx] = f;
                        current[idx] = f.getRotation();
                    }
                }
            }
        }
        for (int[] sol : SOLUTIONS) {
            boolean match = true;
            for (int i = 0; i < 25 && match; i++) {
                match = (sol[i] == -1) == (current[i] == -1);
            }
            if (!match) {
                continue;
            }
            for (int i = 0; i < 25; i++) {
                if (sol[i] != -1 && grid[i] != null) {
                    targets.put(grid[i].getId(), sol[i]);
                    frames.put(grid[i].getId(), grid[i]);
                }
            }
            return;
        }
    }
}
