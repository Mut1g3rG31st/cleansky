package dev.cleansky.features;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleansky.Chat;
import dev.cleansky.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Player Model (user request, <b>not in the original</b>): changes height, width and length (depth) of your
 * own player model, and of other players by name ({@code /cs model <player> <height> <width> <length>}), in
 * percent, only on your screen. Applied by {@code mixin/AvatarRendererScaleMixin} after vanilla's scale,
 * around the feet. Hitboxes, camera, first-person hand and what others see stay unchanged. Purely visual.
 */
public final class PlayerModelScale {
    private PlayerModelScale() {}

    public static void apply(int entityId, PoseStack poseStack) {
        Config cfg = Config.get();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        int[] s = null;
        if (entityId == mc.player.getId()) {
            if (cfg.playerModelEnabled) {
                s = new int[] {cfg.playerModelHeightPct, cfg.playerModelWidthPct, cfg.playerModelLengthPct};
            }
        } else if (cfg.playerModelOthersEnabled && !others().isEmpty() && mc.level != null) {
            Entity e = mc.level.getEntity(entityId);
            if (e instanceof Player p) {
                s = parse(others().get(p.getName().getString().toLowerCase(Locale.ROOT)));
            }
        }
        if (s == null) {
            return;
        }
        float h = pct(s[0]);
        float w = pct(s[1]);
        float l = pct(s[2]);
        if (w != 1F || h != 1F || l != 1F) {
            poseStack.scale(w, h, l);
        }
    }

    // ---- /cs model ----

    public static void set(String player, int h, int w, int l) {
        others().put(player.toLowerCase(Locale.ROOT), h + "," + w + "," + l);
        Config.save();
        Chat.info("\u00a7aModel of \u00a7f" + player + "\u00a7a: height " + h + "%, width " + w + "%, length " + l + "%"
                + (Config.get().playerModelOthersEnabled ? "" : " \u00a7c(\"Custom size for other players\" is off)"));
    }

    public static void reset(String player) {
        boolean removed = others().remove(player.toLowerCase(Locale.ROOT)) != null;
        Config.save();
        Chat.info(removed ? "\u00a77Model of \u00a7f" + player + "\u00a77 is normal again." : "\u00a77No model set for " + player + ".");
    }

    public static void list() {
        if (others().isEmpty()) {
            Chat.info("\u00a77No player models set. \u00a7a/cs model <player> <height> <width> <length>");
            return;
        }
        for (Map.Entry<String, String> e : others().entrySet()) {
            int[] s = parse(e.getValue());
            if (s != null) {
                Chat.info("\u00a7f " + e.getKey() + "\u00a77: " + s[0] + "% / " + s[1] + "% / " + s[2] + "%");
            }
        }
    }

    private static Map<String, String> others() {
        Config cfg = Config.get();
        if (cfg.playerModelOthers == null) {
            cfg.playerModelOthers = new HashMap<>();
        }
        return cfg.playerModelOthers;
    }

    private static int[] parse(String v) {
        if (v == null) {
            return null;
        }
        try {
            String[] p = v.split(",");
            return new int[] {Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim())};
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static float pct(int value) {
        return Math.max(10, Math.min(300, value)) / 100F;
    }
}
