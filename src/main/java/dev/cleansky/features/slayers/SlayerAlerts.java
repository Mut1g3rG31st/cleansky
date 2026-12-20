package dev.cleansky.features.slayers;

import dev.cleansky.Config;
import dev.cleansky.util.AlertBanner;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashSet;
import java.util.Set;

/**
 * Boss and miniboss alerts (user request, <b>not in the original</b>): a big banner + ping when your own
 * slayer boss spawns ("Slay the Boss!" in the sidebar), when the boss of a carry customer or of the
 * /cs show boss player appears near you, and (separate switch) when a slayer miniboss spawns near you.
 */
public final class SlayerAlerts {
    private static final Set<Integer> alertedBosses = new HashSet<>();
    private static ClientLevel world;

    private SlayerAlerts() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(SlayerAlerts::tick);
    }

    private static void tick(Minecraft mc) {
        if (mc.level != world) {
            world = mc.level;
            alertedBosses.clear();
        }
        if (!Config.get().slayerBossAlert || mc.level == null) {
            return;
        }
        java.util.List<String> names = new java.util.ArrayList<>(SlayerCarries.customers());
        if (SlayerFocus.shownPlayer() != null) {
            names.add(SlayerFocus.shownPlayer());
        }
        for (String name : names) {
            LivingEntity boss = SlayerHPDisplay.bossOf(name);
            if (boss != null && boss.isAlive() && alertedBosses.add(boss.getId())) {
                AlertBanner.show("\u00a7cBOSS SPAWNED!", "\u00a7f" + name + "\u00a77's boss", 1.0F);
            }
        }
    }

    /** From the Slayer Spawn Overlay: the sidebar switched to "Slay the Boss!". */
    static void ownBossSpawned(String boss) {
        if (Config.get().slayerBossAlert) {
            AlertBanner.show("\u00a7cBOSS SPAWNED!", "\u00a7f" + (boss.isEmpty() ? "Your slayer boss" : boss), 1.0F);
        }
    }

    /** From the Miniboss ESP scan: a miniboss it hadn't seen before. */
    static void minibossSpawned(String name) {
        SlayerStats.minibossSpawned();
        if (Config.get().slayerMinibossAlert) {
            AlertBanner.show("\u00a7dMINIBOSS!", "\u00a7f" + name, 1.6F);
        }
    }

    static boolean wanted() {
        Config cfg = Config.get();
        return cfg.slayerBossAlert || cfg.slayerMinibossAlert || cfg.slayerStatsHud;
    }
}
