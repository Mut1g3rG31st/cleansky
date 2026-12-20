package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.features.slayers.SlayerCarries;
import dev.cleansky.features.slayers.SlayerFocus;
import dev.cleansky.util.ScoreboardUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/**
 * Hide other players (user request, <b>not in the original</b>): other real players are not drawn (only on
 * your screen; {@code mixin/EntityRendererMixin}). Real players are told apart from Hypixel's NPCs by their
 * UUID version (players 4, NPCs 2), so NPCs stay visible. Always shown: names on your list, the player of
 * /cs show boss and your carry customers. Optional distance: only players closer than N blocks are hidden
 * (0 = everyone). SkyBlock only. Hitboxes stay.
 */
public final class PlayerHider {
    private PlayerHider() {}

    public static boolean shouldHide(Entity entity) {
        Config cfg = Config.get();
        if (!cfg.hidePlayersEnabled || !(entity instanceof Player p)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (p == mc.player || p.getUUID().version() != 4 || !ScoreboardUtil.inSkyblock()) {
            return false;
        }
        if (cfg.hidePlayersRange > 0 && mc.player != null && p.distanceTo(mc.player) > cfg.hidePlayersRange) {
            return false;
        }
        String name = p.getName().getString();
        if (name.equalsIgnoreCase(SlayerFocus.shownPlayer()) || SlayerCarries.isCustomer(name)) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String allowed : cfg.hidePlayersWhitelist.split(",")) {
            if (allowed.trim().toLowerCase(Locale.ROOT).equals(lower)) {
                return false;
            }
        }
        return true;
    }
}
