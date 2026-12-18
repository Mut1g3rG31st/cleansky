package dev.cleansky.features.dungeons.puzzles;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonRooms;
import dev.cleansky.util.MenuText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Three Weirdos Solver: marks the chest of the NPC telling the truth green and the liars' chests red.
 * Port of the reference mod's ThreeWeirdosSolver with the same 6 "correct" and 12 "wrong" statements;
 * the chest is the nearest chest within 4/3/4 blocks of the NPC's name tag, otherwise the room
 * position next to it at y 69. Fill 0.45, outline 1.0 (0.02).
 *
 * <p>Simplification: the original adds a glow through walls when Dungeon ESP "through walls" is on;
 * CleanSky draws the whole box through walls in that case.
 */
public final class ThreeWeirdosSolver {
    private static final Pattern NPC = Pattern.compile("^\\[NPC] (.+?): (.+?)\\.?$");
    private static final List<Pattern> CORRECT = compile("The reward is not in my chest!",
            "At least one of them is lying, and the reward is not in .+'s chest.?",
            "My chest doesn't have the reward. We are all telling the truth.?",
            "My chest has the reward and I'm telling the truth!",
            "The reward isn't in any of our chests.?",
            "Both of them are telling the truth. Also, .+ has the reward in their chest.?");
    private static final List<Pattern> WRONG = compile("One of us is telling the truth!",
            "They are both telling the truth. The reward isn't in .+'s chest.",
            "We are all telling the truth!",
            ".+ is telling the truth and the reward is in his chest.",
            "My chest doesn't have the reward. At least one of the others is telling the truth!",
            "One of the others is lying.",
            "They are both telling the truth, the reward is in .+'s chest.",
            "They are both lying, the reward is in my chest!",
            "The reward is in my chest.",
            "The reward is not in my chest. They are both lying.",
            ".+ is telling the truth.",
            "My chest has the reward.");

    private static BlockPos correctChest;
    private static final Set<BlockPos> wrongChests = new LinkedHashSet<>();
    private static boolean inRoom;

    private ThreeWeirdosSolver() {}

    private static List<Pattern> compile(String... regexes) {
        return java.util.Arrays.stream(regexes).map(Pattern::compile).toList();
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            DungeonRooms.Room room = Config.get().threeWeirdosSolver ? DungeonRooms.current() : null;
            if (room != null && "puzzle".equals(room.type()) && "Three Weirdos".equals(room.name())) {
                inRoom = true;
            } else if (inRoom) {
                reset();
            }
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> handleMessage(message.getString()));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> handleMessage(message.getString()));
        WorldRender.register(frame -> {
            if (!Config.get().threeWeirdosSolver || !inRoom) {
                return;
            }
            if (correctChest != null) {
                renderChest(frame, correctChest, 0F, 1F, 0F);
            }
            for (BlockPos p : wrongChests) {
                renderChest(frame, p, 1F, 0F, 0F);
            }
        });
    }

    private static void reset() {
        inRoom = false;
        correctChest = null;
        wrongChests.clear();
    }

    private static boolean any(List<Pattern> list, String s) {
        for (Pattern p : list) {
            if (p.matcher(s).matches()) {
                return true;
            }
        }
        return false;
    }

    private static void handleMessage(String raw) {
        if (!inRoom) {
            return;
        }
        Matcher m = NPC.matcher(MenuText.stripColor(raw).trim());
        if (!m.matches()) {
            return;
        }
        String npcName = m.group(1);
        String statement = m.group(2);
        boolean correct = any(CORRECT, statement);
        boolean wrong = any(WRONG, statement);
        if (!correct && !wrong) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        ArmorStand stand = null;
        String needle = npcName.toLowerCase(Locale.ROOT);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ArmorStand a && MenuText.stripColor(a.getName().getString()).toLowerCase(Locale.ROOT).contains(needle)) {
                stand = a;
                break;
            }
        }
        DungeonRooms.Room room = DungeonRooms.current();
        if (stand == null || room == null || !room.hasRotation()) {
            return;
        }
        BlockPos chest = nearestChest(stand);
        if (chest == null) {
            int[] rel = room.fromPos((int) stand.getX() - 1, (int) stand.getZ() - 1);
            int[] world = room.fromComp(rel[0] + 1, rel[1]);
            chest = new BlockPos(world[0], 69, world[1]);
        }
        if (correct) {
            correctChest = chest;
        } else {
            wrongChests.add(chest);
        }
    }

    private static BlockPos nearestChest(Entity stand) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos center = stand.blockPosition();
        BlockPos nearest = null;
        double best = Double.MAX_VALUE;
        for (BlockPos c : BlockPos.betweenClosed(center.offset(-4, -3, -4), center.offset(4, 3, 4))) {
            Block b = mc.level.getBlockState(c).getBlock();
            if (b == Blocks.CHEST || b == Blocks.TRAPPED_CHEST) {
                double d = c.distToCenterSqr(stand.getX(), stand.getY(), stand.getZ());
                if (d < best) {
                    best = d;
                    nearest = c.immutable();
                }
            }
        }
        return nearest;
    }

    private static void renderChest(WorldRender.Frame frame, BlockPos pos, float r, float g, float b) {
        Esp.box(frame, new AABB(pos), r, g, b, 0.45F, 1.0F, Config.get().dungeonESPThroughWalls, 0.02F, true);
    }
}
