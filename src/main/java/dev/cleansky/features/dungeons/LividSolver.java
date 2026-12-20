package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

/**
 * Livid solver (user request, <b>not in the original</b>): in the F5/M5 boss, the colour of the wool block at
 * 5 108 42 tells which of the nine Livids is the real one (red = Hockey, yellow = Arcade, ...). The real
 * Livid gets a box (through walls) and a tracer, and its name is shown under the crosshair. The block
 * position and colour table are the commonly used ones, not from the original mod; if the block isn't
 * wool/glass the solver shows "unknown". Purely visual.
 */
public final class LividSolver {
    private static final BlockPos COLOR_BLOCK = new BlockPos(5, 108, 42);
    private static final Map<String, String> LIVIDS = Map.of(
            "white", "Vendetta", "magenta", "Crossed", "yellow", "Arcade", "lime", "Smile", "gray", "Doctor",
            "purple", "Purple", "blue", "Scream", "green", "Frog", "red", "Hockey");
    private static final Map<String, Integer> COLORS = Map.of(
            "white", 0xFFFFFF, "magenta", 0xFF55FF, "yellow", 0xFFFF55, "lime", 0x55FF55, "gray", 0xAAAAAA,
            "purple", 0xAA00AA, "blue", 0x5555FF, "green", 0x00AA00, "red", 0xFF5555);

    private static String color;
    private static Entity livid;

    private LividSolver() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(LividSolver::onTick);
        WorldRender.register(LividSolver::render);
        MovableHud.register("livid_solver", "Livid Solver", (gw, gh) -> new int[] {gw / 2 - 60, gh / 2 + 34, 120, 10},
                (ctx, delta) -> {
                    if (!active() || color == null) {
                        return;
                    }
                    Minecraft mc = Minecraft.getInstance();
                    String name = LIVIDS.get(color);
                    String text = name == null ? "\u00a77Livid: unknown" : "\u00a77Livid: \u00a7l" + name + " Livid";
                    int rgb = COLORS.getOrDefault(color, 0xFFFFFF);
                    ctx.text(mc.font, text, ctx.guiWidth() / 2 - mc.font.width(text) / 2, ctx.guiHeight() / 2 + 34,
                            0xFF000000 | rgb);
                });
    }

    private static boolean active() {
        return Config.get().lividSolver && ScoreboardUtil.inDungeon() && DungeonState.inBoss()
                && ScoreboardUtil.dungeonFloor() == 5;
    }

    private static void onTick(Minecraft mc) {
        if (!active() || mc.level == null) {
            color = null;
            livid = null;
            return;
        }
        String path = BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(COLOR_BLOCK).getBlock()).getPath();
        String c = null;
        for (String suffix : new String[] {"_wool", "_stained_glass"}) {
            if (path.endsWith(suffix)) {
                c = path.substring(0, path.length() - suffix.length());
            }
        }
        color = c == null ? "?" : c;
        String name = LIVIDS.get(color);
        livid = null;
        if (name == null) {
            return;
        }
        String wanted = name + " Livid";
        Entity tag = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            String n = e.getName().getString().replaceAll("\u00a7.", "");
            if (e instanceof Player && n.contains(wanted)) {
                livid = e;
                return;
            }
            if (e instanceof ArmorStand && e.hasCustomName() && n.contains(wanted)) {
                tag = e;
            }
        }
        if (tag != null) {
            double best = 9;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof Player && e != mc.player && e.distanceToSqr(tag) < best) {
                    best = e.distanceToSqr(tag);
                    livid = e;
                }
            }
        }
    }

    private static void render(WorldRender.Frame frame) {
        Entity e = livid;
        if (e == null || !e.isAlive() || !active()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int rgb = COLORS.getOrDefault(color, 0xFFFFFF);
        float r = (rgb >> 16 & 0xFF) / 255F, g = (rgb >> 8 & 0xFF) / 255F, b = (rgb & 0xFF) / 255F;
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        AABB box = Esp.interpolatedBox(e, pt);
        Esp.box(frame, box, r, g, b, 0.2F, 1F, true, 0.05F, true);
        Camera camera = frame.camera();
        Vec3 origin = frame.cameraPos().add(camera.getNearPlane(1.0F).getPointOnPlane(0.0F, 0.0F).normalize().scale(0.25));
        Esp.tracer(frame, origin, box.getCenter(), camera.getFov(), mc.getWindow().getHeight(), r, g, b);
    }
}
