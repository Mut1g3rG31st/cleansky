package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.util.MenuText;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ChestMenu;

/**
 * Auto-close secret chests: in a dungeon (sidebar shows "The Catacombs", same check as the
 * reference mod's Utils.inDungeon), a plain chest menu titled exactly "Chest" or "Large Chest" is
 * closed right away, like pressing Esc. Other dungeon menus (terminals, reward chests such as
 * "Wood Chest"/"Bedrock Chest", Croesus, ready-up) have different titles and are left alone.
 *
 * <p>Own addition requested by the user - the reference mod has no such feature.
 */
public final class SecretChestCloser {
    private SecretChestCloser() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(SecretChestCloser::tick);
    }

    private static void tick(Minecraft mc) {
        if (!Config.get().autoCloseSecretChests || mc.player == null
                || !(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)
                || !(screen.getMenu() instanceof ChestMenu menu)
                || mc.player.containerMenu != menu) {
            return;
        }
        String title = MenuText.stripColor(screen.getTitle().getString()).trim();
        if ((title.equals("Chest") || title.equals("Large Chest")) && ScoreboardUtil.inDungeon()) {
            mc.player.closeContainer();
        }
    }
}
