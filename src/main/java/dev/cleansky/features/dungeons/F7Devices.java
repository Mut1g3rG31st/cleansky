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
 *   <li><b>Terminal locations:</b> every terminal, device and lever of the current Goldor section that isn't done
 *       yet, through walls and at any distance. The positions are fixed (checked against Skyblocker's waypoint list; no
 *       code taken); the section and what is done come from Goldor's chat lines ("X activated a terminal! (3/7)") and the
 *       armor-stand names near you. If someone out of sight finishes one, it stays marked until you get close or all of
 *       its kind are done, because the chat line doesn't say which one it was. Inactive stands of other sections in
 *       sight are marked too.</li>
 *   <li><b>Arrow Align solver:</b> the 5x5 item-frame device (frames at x = -2, y 120–124, z 75–79, index i =
 *       y 120 + i % 5, z 75 + i / 5). Which of the nine known layouts is active is recognised from which frames
 *       hold an arrow; its target rotations come from Odin's solution table (BSD-3-Clause, see
 *       THIRD_PARTY_DATA.md). Each frame shows how many right-clicks it still needs. "Block wrong clicks"
 *       ignores clicks on frames that are already right (sneak overrides). Your own clicks are counted ahead so
 *       fast clicking doesn't overshoot.</li>
 *   <li><b>Lights / lever device (S2):</b> of the six levers at x 58/60/62, y 133–136, z 142 every lever that
 *       is still off is boxed red (positions as in Skyblocker's LightsOn; no code taken).</li>
 *   <li><b>Sharp Shooter solver:</b> the emerald block to shoot in the 3x3 target (around x 64–68,
 *       y 126–130, z 50) is boxed green, the blocks you already hit (emerald turned into blue terracotta) blue. The
 *       blue ones are forgotten when no emerald has been lit for 5 s (device left or finished).</li>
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

    private enum Kind { TERMINAL, DEVICE, LEVER }

    private record Goal(Kind kind, String label, BlockPos pos) {}

    private static Goal goal(Kind kind, String label, int x, int y, int z) {
        return new Goal(kind, label, new BlockPos(x, y, z));
    }

    /** Terminals, devices and levers of the four Goldor sections. */
    private static final List<List<Goal>> SECTIONS = List.of(
            List.of(goal(Kind.DEVICE, "Simon Says", 110, 121, 91), goal(Kind.TERMINAL, "Terminal", 111, 113, 73),
                    goal(Kind.TERMINAL, "Terminal", 111, 119, 79), goal(Kind.TERMINAL, "Terminal", 89, 112, 92),
                    goal(Kind.TERMINAL, "Terminal", 89, 122, 101), goal(Kind.LEVER, "Lever", 106, 124, 113),
                    goal(Kind.LEVER, "Lever", 94, 124, 113)),
            List.of(goal(Kind.DEVICE, "Lights", 60, 132, 143), goal(Kind.TERMINAL, "Terminal", 68, 109, 121),
                    goal(Kind.TERMINAL, "Terminal", 59, 120, 122), goal(Kind.TERMINAL, "Terminal", 47, 109, 121),
                    goal(Kind.TERMINAL, "Terminal", 40, 124, 122), goal(Kind.TERMINAL, "Terminal", 39, 108, 143),
                    goal(Kind.LEVER, "Lever", 27, 124, 127), goal(Kind.LEVER, "Lever", 23, 132, 138)),
            List.of(goal(Kind.DEVICE, "Arrow Align", 0, 120, 77), goal(Kind.TERMINAL, "Terminal", -3, 109, 112),
                    goal(Kind.TERMINAL, "Terminal", -3, 119, 93), goal(Kind.TERMINAL, "Terminal", 19, 123, 93),
                    goal(Kind.TERMINAL, "Terminal", -3, 109, 77), goal(Kind.LEVER, "Lever", 14, 122, 55),
                    goal(Kind.LEVER, "Lever", 2, 122, 55)),
            List.of(goal(Kind.DEVICE, "Sharp Shooter", 63, 127, 35), goal(Kind.TERMINAL, "Terminal", 41, 109, 29),
                    goal(Kind.TERMINAL, "Terminal", 44, 121, 29), goal(Kind.TERMINAL, "Terminal", 67, 109, 29),
                    goal(Kind.TERMINAL, "Terminal", 72, 115, 48), goal(Kind.LEVER, "Lever", 86, 128, 46),
                    goal(Kind.LEVER, "Lever", 84, 121, 34)));
    private static final java.util.regex.Pattern PROGRESS = java.util.regex.Pattern.compile(
            "^(\\w{1,16}) (?:activated|completed) a (terminal|device|lever)! \\((\\d)/(\\d)\\)$");
    /** Current Goldor section (0-3), -1 = not in the terminal phase. */
    private static int section = -1;
    private static final java.util.Set<BlockPos> done = new java.util.HashSet<>();
    private static final int[] doneByKind = new int[Kind.values().length];
    private static Object world;

    /** Sharp Shooter: the nine blocks, which of them was the lit one, and which are hit. */
    private static final java.util.Set<BlockPos> TARGET_BLOCKS = new java.util.HashSet<>();
    private static final java.util.Set<BlockPos> litTargets = new java.util.HashSet<>();
    private static final java.util.Set<BlockPos> hitTargets = new java.util.HashSet<>();
    private static long lastEmerald;

    static {
        for (int x = 64; x <= 68; x += 2) {
            for (int y = 126; y <= 130; y += 2) {
                TARGET_BLOCKS.add(new BlockPos(x, y, 50));
            }
        }
    }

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
        dev.cleansky.util.BlockUpdates.register(F7Devices::onBlockUpdate);
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && devicesActive()) {
                onChat(message.getString().replaceAll("\u00a7.", "").trim());
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != world) {
                world = mc.level;
                startSection(-1);
                litTargets.clear();
                hitTargets.clear();
            }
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
            if (System.currentTimeMillis() - lastEmerald > 5000) {
                litTargets.clear();
                hitTargets.clear();
            }
            if (c.sharpShooterSolver) {
                for (int x = 62; x <= 70; x++) {
                    for (int y = 124; y <= 132; y++) {
                        for (int z = 49; z <= 51; z++) {
                            BlockPos p = new BlockPos(x, y, z);
                            if (mc.level.getBlockState(p).is(Blocks.EMERALD_BLOCK)) {
                                emeralds.add(p);
                                lit(p);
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
            if (Config.get().sharpShooterSolver && devicesActive()) {
                for (BlockPos p : hitTargets) {
                    Esp.box(frame, new AABB(p), 0.25F, 0.5F, 1F, 0.4F, 1.0F, true, 0.03F, true);
                }
            }
            for (BlockPos p : emeralds) {
                Esp.box(frame, new AABB(p), 0.2F, 1F, 0.2F, 0.35F, 1.0F, true, 0.03F, true);
            }
        });
        WorldText.register(() -> {
            List<WorldText.Text> out = new ArrayList<>();
            Minecraft mc = Minecraft.getInstance();
            for (Marker m : markers) {
                double d = mc.player == null ? 0 : mc.player.position().distanceTo(m.pos);
                out.add(WorldText.timer(m.label + " \u00a7f" + (int) d + "m", m.pos.x, m.pos.y + 2.4, m.pos.z,
                        (float) Math.max(1.2, d / 14.0), 0xFF000000 | m.rgb));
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

    private static void lit(BlockPos p) {
        lastEmerald = System.currentTimeMillis();
        if (TARGET_BLOCKS.contains(p)) {
            litTargets.add(p);
            hitTargets.remove(p);
        }
    }

    /** Sharp Shooter, without waiting for the next scan. */
    private static void onBlockUpdate(BlockPos p, net.minecraft.world.level.block.state.BlockState state) {
        if (!TARGET_BLOCKS.contains(p) || !Config.get().sharpShooterSolver || !devicesActive()) {
            return;
        }
        if (state.is(Blocks.EMERALD_BLOCK)) {
            lit(p);
            if (!emeralds.contains(p)) {
                emeralds.add(p);
            }
        } else {
            emeralds.remove(p);
            if (litTargets.remove(p) && state.is(Blocks.DYED_TERRACOTTA.blue())) {
                hitTargets.add(p);
            }
        }
    }

    /** "S1" to "S4" by the nearest goal within 20 blocks, null outside the terminal phase. */
    static String sectionAt(Vec3 p) {
        int best = -1;
        double distance = 20 * 20;
        for (int i = 0; section >= 0 && i < SECTIONS.size(); i++) {
            for (Goal g : SECTIONS.get(i)) {
                double d = Vec3.atCenterOf(g.pos).distanceToSqr(p);
                if (d < distance) {
                    distance = d;
                    best = i;
                }
            }
        }
        return best < 0 ? null : "S" + (best + 1);
    }

    private static void startSection(int s) {
        section = s;
        done.clear();
        java.util.Arrays.fill(doneByKind, 0);
    }

    private static void onChat(String text) {
        if (text.startsWith("[BOSS] Goldor: Who dares trespass into my domain")) {
            startSection(0);
            return;
        }
        if (text.startsWith("The Core entrance is opening")) {
            startSection(-1);
            return;
        }
        java.util.regex.Matcher m = PROGRESS.matcher(text);
        if (!m.matches()) {
            return;
        }
        int count = Integer.parseInt(m.group(3));
        int total = Integer.parseInt(m.group(4));
        if (section < 0) {
            // joined late: only the second section has 8 goals
            startSection(total == 8 ? 1 : 0);
        }
        if (count >= total) {
            startSection(section < 3 ? section + 1 : -1);
            return;
        }
        Kind kind = Kind.valueOf(m.group(2).toUpperCase(java.util.Locale.ROOT));
        doneByKind[kind.ordinal()]++;
        // the player who did it stands in front of it, if we can see them
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            for (var p : mc.level.players()) {
                if (p.getGameProfile().name().equals(m.group(1))) {
                    SECTIONS.get(section).stream().filter(g -> g.kind == kind && !done.contains(g.pos))
                            .min(java.util.Comparator.comparingDouble(g -> p.distanceToSqr(Vec3.atCenterOf(g.pos))))
                            .filter(g -> p.distanceToSqr(Vec3.atCenterOf(g.pos)) < 100).ifPresent(g -> done.add(g.pos));
                }
            }
        }
    }

    private static Kind kindOf(String stand) {
        String n = stand.toLowerCase(java.util.Locale.ROOT);
        return switch (n) {
            case "inactive terminal", "terminal active" -> Kind.TERMINAL;
            case "not activated", "activated" -> Kind.LEVER;
            case "inactive", "active", "inactive device", "device inactive", "device active" -> Kind.DEVICE;
            default -> null;
        };
    }

    private static Marker marker(Kind kind, String label, Vec3 pos) {
        return switch (kind) {
            case TERMINAL -> new Marker(pos, "\u00a76" + label, 0xFFAA00);
            case LEVER -> new Marker(pos, "\u00a7e" + label, 0xFFFF55);
            case DEVICE -> new Marker(pos, "\u00a7b" + label, 0x55FFFF);
        };
    }

    private static void scanStands(Minecraft mc) {
        List<Goal> goals = section < 0 ? List.of() : SECTIONS.get(section);
        Map<BlockPos, Vec3> seen = new HashMap<>();
        List<Marker> others = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand)) {
                continue;
            }
            String n = name(e);
            Kind kind = kindOf(n);
            if (kind == null) {
                continue;
            }
            String low = n.toLowerCase(java.util.Locale.ROOT);
            boolean open = low.contains("inactive") || low.startsWith("not ");
            Vec3 pos = new Vec3(e.getX(), e.getY() - 1.0, e.getZ());
            Goal g = goals.stream().filter(x -> x.kind == kind && e.distanceToSqr(Vec3.atCenterOf(x.pos)) < 36)
                    .min(java.util.Comparator.comparingDouble(x -> e.distanceToSqr(Vec3.atCenterOf(x.pos)))).orElse(null);
            if (g != null) {
                if (open) {
                    done.remove(g.pos);
                    seen.put(g.pos, pos);
                } else {
                    done.add(g.pos);
                }
            } else if (open) {
                others.add(marker(kind, kind == Kind.TERMINAL ? "Terminal" : kind == Kind.LEVER ? "Lever" : "Device", pos));
            }
        }
        for (Goal g : goals) {
            long ofKind = goals.stream().filter(x -> x.kind == g.kind).count();
            if (!done.contains(g.pos) && (seen.containsKey(g.pos) || doneByKind[g.kind.ordinal()] < ofKind)) {
                markers.add(marker(g.kind, g.label, seen.getOrDefault(g.pos, Vec3.atBottomCenterOf(g.pos))));
            }
        }
        markers.addAll(others);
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
