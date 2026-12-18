package dev.cleansky.features.slayers;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Slayer ESP: boxes slayer bosses and their minis. Port of the reference mod's SlayerESP: an armor
 * stand within 64 blocks whose name contains a slayer mob name marks the nearest living mob within
 * 3 blocks of it; tracked mobs are dropped when dead, over 72 blocks away or unseen for 10 s;
 * drawn up to 64 blocks in the configured color (default #32CD32), fill = opacity x 0.12, full
 * outline, optionally through walls. SkyBlock only.
 */
public final class SlayerESP {
    private static final List<String> MOB_NAMES = List.of("revenant horror", "acolyte", "deformed",
            "tarantula broodfather", "tarantula vermin", "tarantula beast", "sven packmaster", "pack enforcer",
            "sven follower", "voidgloom seraph", "voidling", "riftstalker bloodfiend", "inferno demonlord");

    private record Tracked(LivingEntity entity, long lastSeen, int rgb) {}

    private static final Map<Entity, Tracked> tracked = new ConcurrentHashMap<>();

    private SlayerESP() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != null && mc.player != null) {
                update(mc.level, mc.player);
            }
        });
        WorldRender.register(SlayerESP::render);
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> tracked.clear());
    }

    private static int color() {
        String hex = Config.get().slayerESPColor.trim();
        try {
            return Integer.decode(hex.startsWith("#") ? hex : "#" + hex) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return 0x32CD32;
        }
    }

    private static void update(ClientLevel world, LocalPlayer player) {
        Vec3 playerPos = player.position();
        long now = System.currentTimeMillis();
        tracked.entrySet().removeIf(e -> e.getValue().entity().position().distanceTo(playerPos) > 72
                || !e.getValue().entity().isAlive() || now - e.getValue().lastSeen() > 10_000);
        List<Entity> entities = new ArrayList<>();
        world.entitiesForRendering().forEach(entities::add);
        for (Entity e : entities) {
            if (!(e instanceof ArmorStand) || e.position().distanceTo(playerPos) > 64) {
                continue;
            }
            String name = e.getName().getString().toLowerCase(Locale.ROOT);
            if (MOB_NAMES.stream().noneMatch(name::contains)) {
                continue;
            }
            LivingEntity closest = null;
            double minDist = 9.0;
            for (Entity mob : entities) {
                if (mob instanceof LivingEntity living && mob != e && mob != player && !(mob instanceof ArmorStand)
                        && living.isAlive() && !mob.isSpectator()) {
                    double d = mob.position().distanceToSqr(e.position());
                    if (d < minDist) {
                        minDist = d;
                        closest = living;
                    }
                }
            }
            if (closest != null) {
                tracked.put(closest, new Tracked(closest, now, color()));
            }
        }
    }

    private static void render(WorldRender.Frame frame) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!Config.get().slayerESPEnabled || player == null || !ScoreboardUtil.inSkyblock()) {
            return;
        }
        float fill = Math.max(1, Math.min(100, Config.get().slayerESPOpacityPct)) / 100F * 0.12F;
        boolean throughWalls = Config.get().slayerESPThroughWalls;
        for (Tracked t : tracked.values()) {
            LivingEntity e = t.entity();
            if (!e.isAlive() || e.position().distanceTo(player.position()) > 64) {
                continue;
            }
            int c = t.rgb();
            Esp.box(frame, Esp.interpolatedBox(e, 1.0F),
                    ((c >> 16) & 0xFF) / 255F, ((c >> 8) & 0xFF) / 255F, (c & 0xFF) / 255F, fill, 1.0F, throughWalls);
        }
    }
}
