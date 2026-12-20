package dev.cleansky.features.slayers;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.EspColor;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Slayer Miniboss ESP (user request, <b>not in the original</b>): box always through walls plus an
 * optional tracer on slayer minibosses. A named armor stand within 64 blocks whose name contains a
 * miniboss name marks the nearest living mob within 3 blocks of it (same matching as SlayerESP);
 * rescanned every 5 ticks, drawn up to 64 blocks. SkyBlock only. Read-only, purely visual.
 *
 * <p>"Only my minibosses": slayer minibosses spawn where the killed mob was, so a miniboss counts as yours
 * when it is within "Miniboss spawn range" of you the first time it is seen; only those get ESP, tracer and
 * alert. Minibosses that were already there when you walked up stay hidden. A guess, not exact ownership.
 */
public final class SlayerMinibossESP {
    private static final List<String> MINIBOSSES = List.of(
            // Revenant Horror
            "revenant sycophant", "revenant champion", "deformed revenant", "atoned champion", "atoned revenant",
            // Tarantula Broodfather
            "tarantula vermin", "tarantula beast", "mutant tarantula",
            // Sven Packmaster
            "pack enforcer", "sven follower", "sven alpha",
            // Voidgloom Seraph
            "voidling devotee", "voidling radical", "voidcrazed maniac",
            // Inferno Demonlord
            "flare demon", "kindleheart demon", "burningsoul demon");
    private static final double RANGE = 64;

    private static List<LivingEntity> tracked = List.of();
    /** entity id -> spawned near you (decided once, at first sight) */
    private static final Map<Integer, Boolean> mine = new java.util.HashMap<>();
    /** Minibosses already announced (entity ids, per world). */
    private static final java.util.Set<Integer> announced = new java.util.HashSet<>();
    private static ClientLevel trackedWorld;
    private static int tickCounter;

    private SlayerMinibossESP() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++tickCounter >= 5) {
                tickCounter = 0;
                update(mc);
            }
        });
        WorldRender.register(SlayerMinibossESP::render);
    }

    private static boolean active() {
        Config cfg = Config.get();
        return (cfg.slayerMinibossESPEnabled || cfg.slayerMinibossTracer || cfg.slayerHideOtherMobs || SlayerAlerts.wanted())
                && ScoreboardUtil.inSkyblock();
    }

    /** A miniboss body from the last scan. */
    public static boolean isMiniboss(Entity e) {
        return e instanceof LivingEntity l && tracked.contains(l);
    }

    /** A name tag naming a miniboss. */
    public static boolean isMinibossLabel(ArmorStand stand) {
        if (stand.getCustomName() == null) {
            return false;
        }
        String name = stand.getCustomName().getString().replaceAll("\u00a7.", "").toLowerCase(Locale.ROOT);
        return MINIBOSSES.stream().anyMatch(name::contains);
    }

    private static void update(Minecraft mc) {
        ClientLevel world = mc.level;
        LocalPlayer player = mc.player;
        if (world == null || player == null || !active()) {
            tracked = List.of();
            return;
        }
        if (trackedWorld != world) {
            announced.clear();
            mine.clear();
        }
        trackedWorld = world;
        Vec3 pos = player.position();
        List<Entity> entities = new ArrayList<>();
        world.entitiesForRendering().forEach(entities::add);
        Map<Integer, LivingEntity> found = new LinkedHashMap<>();
        for (Entity e : entities) {
            if (!(e instanceof ArmorStand stand) || stand.getCustomName() == null || e.position().distanceTo(pos) > RANGE) {
                continue;
            }
            String name = stand.getCustomName().getString().replaceAll("\u00a7.", "").toLowerCase(Locale.ROOT);
            if (MINIBOSSES.stream().noneMatch(name::contains)) {
                continue;
            }
            LivingEntity closest = null;
            double best = 9.0;
            for (Entity mob : entities) {
                if (mob instanceof LivingEntity living && !(mob instanceof ArmorStand) && mob != player
                        && living.isAlive() && !mob.isSpectator()) {
                    double d = mob.position().distanceToSqr(e.position());
                    if (d < best) {
                        best = d;
                        closest = living;
                    }
                }
            }
            if (closest != null) {
                found.put(closest.getId(), closest);
                final LivingEntity c = closest;
                boolean own = mine.computeIfAbsent(c.getId(),
                        k -> c.distanceTo(player) <= Config.get().slayerMinibossOwnRange);
                if ((own || !Config.get().slayerMinibossOnlyMine) && announced.add(closest.getId())) {
                    String shown = MINIBOSSES.stream().filter(name::contains).findFirst().orElse("Miniboss");
                    SlayerAlerts.minibossSpawned(capitalize(shown));
                }
            }
        }
        tracked = new ArrayList<>(found.values());
        mine.keySet().retainAll(found.keySet());
    }

    /** ESP/tracer/alert for this miniboss? (all, or only the ones that spawned near you) */
    private static boolean shown(LivingEntity mob) {
        return !Config.get().slayerMinibossOnlyMine || mine.getOrDefault(mob.getId(), false);
    }

    private static String capitalize(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.split(" ")) {
            if (!w.isEmpty()) {
                b.append(b.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
        }
        return b.toString();
    }

    private static void render(WorldRender.Frame frame) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Config cfg = Config.get();
        if (player == null || trackedWorld != mc.level || tracked.isEmpty() || !active()
                || !(cfg.slayerMinibossESPEnabled || cfg.slayerMinibossTracer)) {
            return;
        }
        int rgb = EspColor.rgb(cfg.slayerMinibossColor);
        float r = ((rgb >> 16) & 0xFF) / 255F, g = ((rgb >> 8) & 0xFF) / 255F, b = (rgb & 0xFF) / 255F;
        Camera camera = frame.camera();
        Vec3 origin = frame.cameraPos().add(camera.getNearPlane(1.0F).getPointOnPlane(0.0F, 0.0F).normalize().scale(0.25));
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (LivingEntity mob : tracked) {
            if (!mob.isAlive() || mob.distanceTo(player) > RANGE || !shown(mob)) {
                continue;
            }
            AABB box = Esp.interpolatedBox(mob, pt);
            if (cfg.slayerMinibossESPEnabled) {
                Esp.box(frame, box, r, g, b, 0.15F, 1.0F, true, 0.02F, true);
            }
            if (cfg.slayerMinibossTracer) {
                Esp.tracer(frame, origin, box.getCenter(), camera.getFov(), mc.getWindow().getHeight(), r, g, b);
            }
        }
    }
}
