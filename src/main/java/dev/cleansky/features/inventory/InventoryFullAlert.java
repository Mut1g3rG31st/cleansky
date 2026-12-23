package dev.cleansky.features.inventory;

import dev.cleansky.Config;
import dev.cleansky.util.AlertBanner;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/** Inventory full alert (user request, <b>not in the original</b>): one banner with a ping when the last free slot fills up. */
public final class InventoryFullAlert {
    private static boolean full;

    private InventoryFullAlert() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (!Config.get().inventoryFullAlert || mc.player == null || mc.player.tickCount % 10 != 0) {
                return;
            }
            boolean now = mc.player.getInventory().getFreeSlot() < 0;
            if (now && !full && ScoreboardUtil.inSkyblock()) {
                AlertBanner.show("\u00a7cInventory full!", "", 0.8F);
            }
            full = now;
        });
    }
}
