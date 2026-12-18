package dev.cleansky.features.custommobesp;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Custom Mob ESP: boxes every mob whose name (or the name of an armor-stand nametag above it)
 * contains one of your configured names, in that entry's color. Port of the reference mod's
 * CustomMobEsp: SkyBlock only, rescan every "Update Delay" ticks (2-20, default 4), nametag
 * search box inflated 2.5/4.5/2.5 and max 4.5 blocks to the mob, first matching entry wins,
 * box fill 0.3 / outline 1.0 / thickness 0.018 with exact bounds, optionally through walls.
 */
public final class CustomMobEsp {
    private record TrackedMob(Entity entity, int definitionIndex, int rgb) {}

    private static Map<UUID, TrackedMob> tracked = Map.of();
    private static int scanTicks;

    private CustomMobEsp() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (Config.get().customMobEspEnabled && ScoreboardUtil.inSkyblock()) {
                if (++scanTicks >= Math.max(2, Math.min(20, Config.get().customMobEspUpdateDelay))) {
                    scanTicks = 0;
                    if (mc.level != null && mc.player != null) {
                        scan(mc.level, mc.player);
                    }
                }
            } else {
                reset();
            }
        });
        WorldRender.register(CustomMobEsp::render);
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> reset());
    }

    private static void reset() {
        scanTicks = 0;
        tracked = Map.of();
    }

    /** Original CustomMobEspRules: index of the first entry whose name is contained (ignoring case) in a candidate name. */
    static Integer matchingDefinitionIndex(List<String> candidateNames, List<CustomMobEspStore.Definition> definitions) {
        List<String> names = new ArrayList<>();
        for (String n : candidateNames) {
            String t = n.trim();
            if (!t.isEmpty()) {
                names.add(t.toLowerCase(Locale.ROOT));
            }
        }
        for (int i = 0; i < definitions.size(); i++) {
            String filter = definitions.get(i).name().toLowerCase(Locale.ROOT);
            for (String candidate : names) {
                if (candidate.contains(filter)) {
                    return i;
                }
            }
        }
        return null;
    }

    private static boolean isMob(Entity e, Player localPlayer) {
        return e instanceof LivingEntity && e.isAlive() && e != localPlayer && !(e instanceof Player) && !(e instanceof ArmorStand);
    }

    private static void scan(ClientLevel level, Player localPlayer) {
        List<CustomMobEspStore.Definition> definitions = CustomMobEspStore.snapshot();
        if (definitions.isEmpty()) {
            tracked = Map.of();
            return;
        }
        List<Entity> entities = new ArrayList<>();
        level.entitiesForRendering().forEach(entities::add);
        Map<UUID, TrackedMob> next = new LinkedHashMap<>();
        for (Entity e : entities) {
            if (isMob(e, localPlayer)) {
                List<String> names = new ArrayList<>();
                names.add(e.getName().getString());
                Component custom = e.getCustomName();
                if (custom != null && !custom.getString().isBlank()) {
                    names.add(custom.getString());
                }
                Integer match = matchingDefinitionIndex(names, definitions);
                if (match != null) {
                    addMatch(next, e, match, definitions);
                }
            }
        }
        for (Entity e : entities) {
            if (e instanceof ArmorStand stand && stand.isAlive() && stand.getCustomName() != null) {
                Integer match = matchingDefinitionIndex(List.of(stand.getCustomName().getString()), definitions);
                if (match != null) {
                    Entity mob = nearestMob(stand, entities, localPlayer);
                    if (mob != null) {
                        addMatch(next, mob, match, definitions);
                    }
                }
            }
        }
        tracked = next;
    }

    private static void addMatch(Map<UUID, TrackedMob> dest, Entity entity, int index, List<CustomMobEspStore.Definition> definitions) {
        TrackedMob existing = dest.get(entity.getUUID());
        if (existing == null || existing.definitionIndex() > index) {
            dest.put(entity.getUUID(), new TrackedMob(entity, index, CustomMobEspStore.rgb(definitions.get(index).color())));
        }
    }

    private static Entity nearestMob(ArmorStand stand, List<Entity> entities, Player localPlayer) {
        AABB search = stand.getBoundingBox().inflate(2.5, 4.5, 2.5);
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : entities) {
            if (isMob(e, localPlayer) && search.intersects(e.getBoundingBox())) {
                double d = e.distanceToSqr(stand);
                if (d < bestDist) {
                    bestDist = d;
                    best = e;
                }
            }
        }
        return best != null && bestDist <= 20.25 ? best : null;
    }

    private static void render(WorldRender.Frame frame) {
        if (!Config.get().customMobEspEnabled || tracked.isEmpty() || !ScoreboardUtil.inSkyblock()) {
            return;
        }
        boolean throughWalls = Config.get().customMobEspThroughWalls;
        float pt = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (TrackedMob mob : tracked.values()) {
            if (mob.entity().isAlive()) {
                int c = mob.rgb();
                Esp.box(frame, Esp.interpolatedBox(mob.entity(), pt),
                        ((c >> 16) & 0xFF) / 255F, ((c >> 8) & 0xFF) / 255F, (c & 0xFF) / 255F,
                        0.3F, 1.0F, throughWalls, 0.018F, true);
            }
        }
    }
}
