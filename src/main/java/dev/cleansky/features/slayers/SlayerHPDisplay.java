package dev.cleansky.features.slayers;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Slayer HP Display: shows your own slayer boss's timer and health, e.g.
 * "(02:09) Sven Packmaster 1.1M❤", above the crosshair. Port of the reference mod's
 * SlayerHPDisplay: every 2 ticks it scans armor stands within 32 blocks, groups their nametag
 * lines by the mob body under them (entity-id offsets 3/4 for the owner line, 1 for the boss line,
 * 2 for the timer, else nearest body), and picks the nearest body whose lines name you as owner.
 *
 * <p>Simplification: fixed position (the original's default: centered, 60 px above the middle).
 */
public final class SlayerHPDisplay {
    private static final String DEMO = "(02:59) Atoned Horror 9.8M\u00a7c\u2764";
    private static int tickCounter;
    private static SlayerBossLabels.Lines current;
    /** Body of your own boss from the last scan (also used by SlayerFocus), or null. */
    private static LivingEntity ownBoss;
    /** Every body with slayer boss labels from the last scan (anyone's boss). */
    private static java.util.Set<LivingEntity> bossBodies = java.util.Set.of();
    private static Map<LivingEntity, List<String>> bossLabels = Map.of();
    /** Lower-case owner name -> boss body, from the owner name tags of the last scan. */
    private static Map<String, LivingEntity> bossByOwner = Map.of();
    private static ClientLevel trackedWorld;

    private SlayerHPDisplay() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(SlayerHPDisplay::tick);
        dev.cleansky.gui.MovableHud.register("slayer_hp", "Slayer HP", (gw, gh) -> new int[] {gw / 2 - 70, gh / 2 - 69, 140, 10}, SlayerHPDisplay::render);
    }

    private static void tick(Minecraft mc) {
        ClientLevel world = mc.level;
        LocalPlayer player = mc.player;
        if (!(Config.get().slayerHPDisplayEnabled || Config.get().slayerHideOtherMobs
                || Config.get().slayerOnlyBossHittable || SlayerCounter.active() || SlayerFocus.shownPlayer() != null
                || !SlayerCarries.customers().isEmpty() || SlayerAlerts.wanted())
                || world == null || player == null) {
            current = null;
            ownBoss = null;
            bossBodies = java.util.Set.of();
            bossByOwner = Map.of();
            trackedWorld = null;
            tickCounter = 0;
            return;
        }
        if (trackedWorld != world) {
            current = null;
            ownBoss = null;
            bossBodies = java.util.Set.of();
            bossByOwner = Map.of();
            trackedWorld = world;
            tickCounter = 0;
        }
        if (++tickCounter < 2) {
            return;
        }
        tickCounter = 0;
        double r = 32;
        AABB bb = new AABB(player.getX() - r, player.getY() - r, player.getZ() - r, player.getX() + r, player.getY() + r, player.getZ() + r);
        List<LivingEntity> bodies = world.getEntitiesOfClass(LivingEntity.class, bb,
                e -> e.isAlive() && !(e instanceof ArmorStand) && e != player);
        List<ArmorStand> stands = world.getEntitiesOfClass(ArmorStand.class, bb, s -> s.isAlive() && s.getCustomName() != null);
        Map<LivingEntity, List<String>> labels = new LinkedHashMap<>();
        for (ArmorStand stand : stands) {
            Component name = stand.getCustomName();
            if (name == null) {
                continue;
            }
            String text = name.getString();
            int[] offsets;
            if (SlayerBossLabels.ownerName(text) != null) {
                offsets = new int[] {3, 4};
            } else if (SlayerBossLabels.isBossLine(text)) {
                offsets = new int[] {1};
            } else if (SlayerBossLabels.isTimer(text)) {
                offsets = new int[] {2};
            } else {
                continue;
            }
            List<LivingEntity> candidates = new ArrayList<>();
            for (LivingEntity b : bodies) {
                if (b.getBoundingBox().inflate(0, 1, 0).intersects(stand.getBoundingBox())) {
                    candidates.add(b);
                }
            }
            LivingEntity body = null;
            for (int offset : offsets) {
                for (LivingEntity c : candidates) {
                    if (c.getId() == stand.getId() - offset) {
                        body = c;
                        break;
                    }
                }
                if (body != null) {
                    break;
                }
            }
            if (body == null) {
                body = candidates.stream()
                        .min(Comparator.<LivingEntity>comparingDouble(c -> c.distanceToSqr(stand.getX(), stand.getY(), stand.getZ()))
                                .thenComparingInt(c -> Math.abs(c.tickCount - stand.tickCount)))
                        .orElse(null);
            }
            if (body != null) {
                labels.computeIfAbsent(body, k -> new ArrayList<>()).add(text);
            }
        }
        String me = player.getName().getString();
        java.util.Set<LivingEntity> bosses = new java.util.HashSet<>();
        for (Map.Entry<LivingEntity, List<String>> e : labels.entrySet()) {
            for (String line : e.getValue()) {
                if (SlayerBossLabels.isBossLine(line) || SlayerBossLabels.ownerName(line) != null) {
                    bosses.add(e.getKey());
                    break;
                }
            }
        }
        bossBodies = bosses;
        Map<LivingEntity, List<String>> bl = new java.util.HashMap<>();
        for (LivingEntity b : bosses) {
            bl.put(b, labels.get(b));
        }
        bossLabels = bl;
        Map<String, LivingEntity> byOwner = new java.util.HashMap<>();
        for (Map.Entry<LivingEntity, List<String>> e : labels.entrySet()) {
            for (String line : e.getValue()) {
                String owner = SlayerBossLabels.ownerName(line);
                if (owner != null) {
                    byOwner.put(owner.toLowerCase(java.util.Locale.ROOT), e.getKey());
                }
            }
        }
        bossByOwner = byOwner;
        Map.Entry<LivingEntity, SlayerBossLabels.Lines> own = labels.entrySet().stream()
                .sorted(Comparator.comparingDouble(e -> e.getKey().distanceToSqr(player.getX(), player.getY(), player.getZ())))
                .map(e -> {
                    SlayerBossLabels.Lines l = SlayerBossLabels.select(me, e.getValue());
                    return l == null ? null : Map.entry(e.getKey(), l);
                })
                .filter(java.util.Objects::nonNull)
                .findFirst().orElse(null);
        current = own == null ? null : own.getValue();
        ownBoss = own == null ? null : own.getKey();
    }

    /** The boss spawned by {@code player} (case-insensitive) within 32 blocks, or null. */
    public static LivingEntity bossOf(String player) {
        return player == null ? null : bossByOwner.get(player.toLowerCase(java.util.Locale.ROOT));
    }

    public static LivingEntity ownBoss() {
        return ownBoss;
    }

    /** Name-tag lines of a boss body from the last scan (empty if unknown). */
    public static List<String> labelsOf(net.minecraft.world.entity.Entity entity) {
        List<String> l = entity instanceof LivingEntity b ? bossLabels.get(b) : null;
        return l == null ? List.of() : l;
    }

    public static boolean isBossBody(net.minecraft.world.entity.Entity entity) {
        return entity instanceof LivingEntity l && bossBodies.contains(l);
    }

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker delta) {
        SlayerBossLabels.Lines cur = current;
        if (!Config.get().slayerHPDisplayEnabled || cur == null) {
            return;
        }
        if (SlayerBossLabels.isZeroHealth(cur.bottomColored())) {
            current = null;
            return;
        }
        var font = Minecraft.getInstance().font;
        int x = ctx.guiWidth() / 2 - font.width(DEMO) / 2;
        int y = ctx.guiHeight() / 2 - 60 - font.lineHeight;
        ctx.text(font, SlayerBossLabels.display(cur), x, y, 0xFFFFFFFF);
    }
}
