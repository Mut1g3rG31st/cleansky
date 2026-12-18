package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.EspColor;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Dungeon ESP: highlights starred mobs, Shadow Assassins, Lost Adventurer / Diamond Guy / other
 * mini-bosses and bats in dungeons (not in the boss room). Port of the reference mod's DungeonESP
 * + DungeonEspTargetClassifier: a nametag with a star and a heart (or a mini-boss name with a heart)
 * marks the mob one entity id below it (three for Withermancers), else the best-placed mob under
 * the tag; rescanned every 10 ticks (20 in performance mode) within 60 blocks; box fill =
 * opacity x 0.65, outline 1.0, thickness 0.018, exact bounds.
 *
 * <p>Simplification: party members are recognised by name from the tab list ({@link DungeonState})
 * instead of the original's UUID roster.
 */
public final class DungeonESP {
    private enum Type {
        STARRED_MOB(5), SHADOW_ASSASSIN(4), DIAMOND_GUY(3), LOST_ADVENTURER(3), BAT(1);
        final int priority;
        Type(int p) { priority = p; }
    }

    private record Data(Entity entity, int rgb, int priority) {}

    private static final Set<Character> STARS = Set.of('\u272f', '\u272a', '\u2605', '\u272b');
    private static final Set<Character> HEARTS = Set.of('\u2764', '\u2665');
    private static final Set<String> MINI_BOSSES = Set.of("lost adventurer", "angry archaeologist", "shadow assassin",
            "frozen adventurer", "king midas", "diamond guy");

    private static final Map<Integer, Data> tracked = new LinkedHashMap<>();
    private static final Set<Integer> starMobIds = new HashSet<>();
    private static final Map<Integer, Integer> standToMob = new HashMap<>();
    private static long tickCounter;

    private DungeonESP() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(DungeonESP::tick);
        WorldRender.register(DungeonESP::render);
    }

    private static boolean active() {
        return Config.get().dungeonESPEnabled && ScoreboardUtil.inDungeon() && !DungeonState.inBoss();
    }

    private static void reset() {
        tracked.clear();
        starMobIds.clear();
        standToMob.clear();
        tickCounter = 0;
    }

    // ------------------------------------------------------------------ classifier

    static String clean(String s) {
        return s.replaceAll("(?i)\u00a7[0-9A-FK-OR]", "").replace("\u00c2", "");
    }

    static boolean isMiniBossName(String name) {
        String lowered = clean(name).trim().toLowerCase(Locale.ROOT);
        return MINI_BOSSES.stream().anyMatch(lowered::contains);
    }

    static boolean isDungeonMobStandName(String name) {
        String trimmed = clean(name).trim();
        boolean heart = !trimmed.isEmpty() && HEARTS.contains(trimmed.charAt(trimmed.length() - 1));
        boolean star = trimmed.chars().anyMatch(c -> STARS.contains((char) c));
        return (star && heart) || (heart && isMiniBossName(trimmed));
    }

    static int starMobEntityOffset(String name) {
        return clean(name).toLowerCase(Locale.ROOT).contains("withermancer") ? 3 : 1;
    }

    // ------------------------------------------------------------------ scan

    private static void tick(Minecraft mc) {
        if (!active() || mc.level == null || mc.player == null) {
            if (!tracked.isEmpty() || !standToMob.isEmpty()) {
                reset();
            }
            return;
        }
        tickCounter++;
        if (tickCounter % (Config.get().dungeonESPPerfMode ? 20 : 10) == 0) {
            update(mc.level, mc.player);
        }
    }

    private static boolean isTeammate(Entity e) {
        return e instanceof RemotePlayer p && DungeonState.partyNames().contains(p.getName().getString().toLowerCase(Locale.ROOT));
    }

    private static boolean isValidStarMob(Entity e) {
        if (!e.isAlive() || e instanceof ArmorStand || !(e instanceof LivingEntity) || e == Minecraft.getInstance().player
                || e instanceof WitherBoss) {
            return false;
        }
        return !(e instanceof RemotePlayer p) || (!isTeammate(p) && !p.isInvisible() && p.getUUID().version() == 2);
    }

    private static double associationScore(ArmorStand stand, Entity e) {
        double dx = e.getX() - stand.getX();
        double dz = e.getZ() - stand.getZ();
        double dy = stand.getY() - e.getY();
        return dx * dx * 4 + dz * dz * 4 + dy * dy;
    }

    private static Entity resolveStarMob(ArmorStand stand, String name, ClientLevel level, Map<Integer, Entity> byId, Set<Integer> used) {
        Integer previousId = standToMob.get(stand.getId());
        if (previousId != null) {
            Entity previous = byId.get(previousId);
            if (previous != null && !used.contains(previous.getId()) && isValidStarMob(previous)) {
                return previous;
            }
            standToMob.remove(stand.getId());
        }
        Entity preferred = byId.get(stand.getId() - starMobEntityOffset(name));
        if (preferred != null && !used.contains(preferred.getId()) && isValidStarMob(preferred)) {
            return preferred;
        }
        return level.getEntities(stand, stand.getBoundingBox().move(0, -1, 0), e -> !used.contains(e.getId()) && isValidStarMob(e))
                .stream().min(Comparator.comparingDouble(e -> associationScore(stand, e))).orElse(null);
    }

    private static void update(ClientLevel level, LocalPlayer player) {
        Vec3 playerPos = player.position();
        List<Entity> nearby = new ArrayList<>(64);
        Map<Integer, Entity> byId = new HashMap<>(64);
        for (Entity e : level.entitiesForRendering()) {
            if (e.isAlive() && e.position().distanceToSqr(playerPos) <= 3600) {
                nearby.add(e);
                byId.put(e.getId(), e);
            }
        }
        Set<Integer> used = new HashSet<>();
        Set<Integer> activeStands = new HashSet<>();
        for (Entity e : nearby) {
            if (!(e instanceof ArmorStand stand)) {
                continue;
            }
            Component custom = stand.getCustomName();
            if (custom == null) {
                continue;
            }
            String name = clean(custom.getString());
            if (!isDungeonMobStandName(name)) {
                continue;
            }
            activeStands.add(stand.getId());
            Entity mob = resolveStarMob(stand, name, level, byId, used);
            if (mob != null) {
                standToMob.put(stand.getId(), mob.getId());
                starMobIds.add(mob.getId());
                used.add(mob.getId());
            }
        }
        standToMob.keySet().retainAll(activeStands);
        starMobIds.retainAll(used);

        Map<Integer, Data> next = new HashMap<>();
        Config c = Config.get();
        for (Entity e : nearby) {
            if (starMobIds.contains(e.getId())) {
                track(next, e, Type.STARRED_MOB, c.dungeonESPStarColor);
            }
            if (e instanceof Bat bat) {
                if (!bat.isInvisible() && !bat.isPassenger()) {
                    track(next, bat, Type.BAT, c.dungeonESPBatColor);
                }
            } else if (e instanceof RemotePlayer p && !isTeammate(p)) {
                String name = clean(p.getName().getString()).toLowerCase(Locale.ROOT);
                if (name.contains("shadow assassin")) {
                    track(next, p, Type.SHADOW_ASSASSIN, c.dungeonESPSAColor);
                } else if (name.contains("diamond guy")) {
                    track(next, p, Type.DIAMOND_GUY, c.dungeonESPStarColor);
                } else if (name.contains("lost adventurer")) {
                    track(next, p, Type.LOST_ADVENTURER, c.dungeonESPStarColor);
                } else if (isMiniBossName(name)) {
                    track(next, p, Type.STARRED_MOB, c.dungeonESPStarColor);
                }
            }
        }
        tracked.clear();
        tracked.putAll(next);
    }

    private static void track(Map<Integer, Data> next, Entity e, Type type, String color) {
        Data existing = next.get(e.getId());
        if (existing == null || existing.priority() <= type.priority) {
            next.put(e.getId(), new Data(e, EspColor.rgb(color), type.priority));
        }
    }

    private static void render(WorldRender.Frame frame) {
        if (!active() || tracked.isEmpty()) {
            return;
        }
        float pt = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float fill = Math.max(1, Math.min(100, Config.get().dungeonESPOpacityPct)) / 100F * 0.65F;
        boolean throughWalls = Config.get().dungeonESPThroughWalls;
        for (Data d : tracked.values()) {
            if (!d.entity().isAlive() || d.entity().isRemoved()) {
                continue;
            }
            int c = d.rgb();
            Esp.box(frame, Esp.interpolatedBox(d.entity(), pt),
                    ((c >> 16) & 0xFF) / 255F, ((c >> 8) & 0xFF) / 255F, (c & 0xFF) / 255F,
                    fill, 1.0F, throughWalls, 0.018F, true);
        }
    }
}
