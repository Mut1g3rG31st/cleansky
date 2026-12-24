package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.ScoreboardUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;
import java.util.Map;

/**
 * Teammate highlight (user request, <b>not in the original</b>): in a dungeon, your teammates get an outline
 * in their class colour (the same colours as the Spirit Leap overlay: Healer pink, Mage aqua, Berserk red,
 * Archer gold, Tank green), optionally through walls. Class from the tab list. Purely visual.
 */
public final class TeammateHighlight {
    private TeammateHighlight() {}

    public static void init() {
        WorldRender.register(frame -> {
            Minecraft mc = Minecraft.getInstance();
            if (!Config.get().teammateHighlight || mc.level == null || mc.player == null || !ScoreboardUtil.inDungeon()) {
                return;
            }
            Map<String, String> classes = LeapOverlay.classes();
            if (classes.isEmpty()) {
                return;
            }
            float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            boolean walls = Config.get().teammateHighlightThroughWalls;
            for (Player p : mc.level.players()) {
                if (p == mc.player || !p.isAlive() || p.isInvisible()) {
                    continue;
                }
                String c = classes.get(p.getGameProfile().name().toLowerCase(Locale.ROOT));
                if (c == null || c.equals("DEAD") || c.equals("EMPTY")) {
                    continue;
                }
                int rgb = LeapOverlay.classColor(c);
                Esp.box(frame, Esp.interpolatedBox(p, pt), ((rgb >> 16) & 0xFF) / 255F, ((rgb >> 8) & 0xFF) / 255F,
                        (rgb & 0xFF) / 255F, 0.0F, 1.0F, walls, 0.018F, true);
            }
        });
    }
}
