package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.AlertBanner;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import dev.cleansky.util.ServerTicks;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * M7 dragons (user request, <b>not in the original</b>): which one spawns, the countdown, where to go, the box it has to die in and its
 * health. Positions and the spawn particle (5 s before the dragon) from Odin's WitherDragons (BSD 3-Clause). If two spawn at once, the order
 * in the settings decides which one is marked. Read-only.
 */
public final class M7Dragons {
    private enum Dragon {
        RED("\u00a7c", 0xFF5555, 27, 14, 59, new AABB(14.5, 13, 45.5, 39.5, 28, 70.5), 24, 30, 56, 62),
        ORANGE("\u00a76", 0xFFAA00, 85, 14, 56, new AABB(72, 8, 47, 102, 28, 77), 82, 88, 53, 59),
        GREEN("\u00a7a", 0x55FF55, 27, 14, 94, new AABB(7, 8, 80, 37, 28, 110), 23, 29, 91, 97),
        BLUE("\u00a7b", 0x55FFFF, 84, 14, 94, new AABB(71.5, 13, 82.5, 96.5, 26, 107.5), 82, 88, 91, 97),
        PURPLE("\u00a75", 0xAA00AA, 56, 14, 125, new AABB(45.5, 13, 113.5, 68.5, 23, 136.5), 53, 59, 122, 128);

        final String code;
        final int rgb;
        final BlockPos spawn;
        final AABB box;
        final int[] range;
        long tick;
        long ms;
        /** Seen as an entity in its box after the last spawn. */
        EnderDragon entity;

        Dragon(String code, int rgb, int x, int y, int z, AABB box, int... range) {
            this.code = code;
            this.rgb = rgb;
            this.spawn = new BlockPos(x, y, z);
            this.box = box;
            this.range = range;
        }

        double left() {
            return ServerTicks.available() ? (tick - ServerTicks.now()) / 20.0 : (ms - System.currentTimeMillis()) / 1000.0;
        }

        boolean spawning() {
            return ms != 0 && left() > 0 && System.currentTimeMillis() - ms < 10_000;
        }

        String title() {
            return code + name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
        }
    }

    private static Object world;

    private M7Dragons() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != world) {
                world = mc.level;
                for (Dragon d : Dragon.values()) {
                    d.ms = 0;
                    d.entity = null;
                }
            }
            if (!active() || mc.player.tickCount % 5 != 0) {
                return;
            }
            for (Dragon d : Dragon.values()) {
                if (d.entity != null && (d.entity.isRemoved() || d.entity.getHealth() <= 0)) {
                    d.entity = null;
                }
            }
            for (EnderDragon e : mc.level.getEntitiesOfClass(EnderDragon.class, mc.player.getBoundingBox().inflate(120))) {
                if (e.getHealth() > 0 && Arrays.stream(Dragon.values()).noneMatch(d -> d.entity == e)) {
                    Arrays.stream(Dragon.values()).filter(d -> d.box.contains(e.position())).findFirst().ifPresent(d -> d.entity = e);
                }
            }
        });
        MovableHud.register("m7_dragons", "M7 dragons", (gw, gh) -> new int[] {gw / 2 - 50, gh / 2 + 36, 100, 24}, (ctx, delta) -> {
            if (!active()) {
                return;
            }
            int y = ctx.guiHeight() / 2 + 36;
            for (Dragon d : spawning()) {
                ctx.centeredText(Minecraft.getInstance().font, d.title() + " " + seconds(d), ctx.guiWidth() / 2, y, 0xFFFFFFFF);
                y += 11;
            }
        });
        WorldRender.register(M7Dragons::render);
        WorldText.register(M7Dragons::texts);
    }

    private static boolean active() {
        var p = Minecraft.getInstance().player;
        return p != null && Config.get().m7Dragons && ScoreboardUtil.inDungeon() && ScoreboardUtil.dungeonFloor() == 7 && DungeonState.inBoss() && p.getY() < 45;
    }

    private static String seconds(Dragon d) {
        double s = d.left();
        return (s <= 1 ? "\u00a7c" : s <= 3 ? "\u00a7e" : "\u00a7a") + String.format(Locale.ROOT, "%.1fs", s);
    }

    /** Spawning dragons, the one to go to first. */
    private static List<Dragon> spawning() {
        String order = Config.get().m7DragonOrder.toUpperCase(Locale.ROOT);
        return Arrays.stream(Dragon.values()).filter(Dragon::spawning).sorted(Comparator.comparingInt(d -> Math.floorMod(order.indexOf(d.name().charAt(0)), 99))).toList();
    }

    /** From ClientPacketListenerMixin; only reads. */
    public static void onParticle(ClientboundLevelParticlesPacket p) {
        if (p.getParticle().getType() != ParticleTypes.FLAME || p.getCount() != 20 || p.getY() != 19 || p.getXDist() != 2 || p.getYDist() != 3
                || p.getZDist() != 2 || p.getMaxSpeed() != 0 || p.getX() % 1 != 0 || p.getZ() % 1 != 0 || !active()) {
            return;
        }
        for (Dragon d : Dragon.values()) {
            if (!d.spawning() && p.getX() >= d.range[0] && p.getX() <= d.range[1] && p.getZ() >= d.range[2] && p.getZ() <= d.range[3]) {
                d.tick = ServerTicks.now() + 100;
                d.ms = System.currentTimeMillis() + 5000;
                Dragon first = spawning().getFirst();
                AlertBanner.show(first.title(), spawning().size() > 1 ? "\u00a77also: " + spawning().get(1).title() : "\u00a77spawns in 5 s", 1.5F);
                return;
            }
        }
    }

    private static void render(WorldRender.Frame f) {
        if (!active()) {
            return;
        }
        List<Dragon> next = spawning();
        for (Dragon d : Dragon.values()) {
            float r = (d.rgb >> 16 & 255) / 255F;
            float g = (d.rgb >> 8 & 255) / 255F;
            float b = (d.rgb & 255) / 255F;
            if (d.entity != null || next.contains(d)) {
                Esp.box(f, d.box, r, g, b, 0F, 1F, true, 0.06F, true);
            }
            if (!next.isEmpty() && next.getFirst() == d) {
                Esp.box(f, new AABB(d.spawn).inflate(1), r, g, b, 0.4F, 1F, true, 0.05F, true);
                Vec3 at = Vec3.atCenterOf(d.spawn);
                Esp.line(f, at, at.add(0, 40, 0), r, g, b, 0.7F, 0.3F, true);
            }
        }
    }

    private static List<WorldText.Text> texts() {
        List<WorldText.Text> out = new ArrayList<>();
        if (active()) {
            for (Dragon d : Dragon.values()) {
                if (d.spawning()) {
                    out.add(WorldText.timer(d.title() + " " + seconds(d), d.spawn.getX() + 0.5, d.spawn.getY() + 4, d.spawn.getZ() + 0.5, 8F, 0xFFFFFFFF));
                }
                if (d.entity != null && !d.entity.isRemoved()) {
                    float hp = d.entity.getHealth();
                    out.add(WorldText.timer(d.code + (hp >= 1e9 ? String.format(Locale.ROOT, "%.2fB", hp / 1e9) : Math.round(hp / 1e6) + "M"), d.entity.getX(), d.entity.getY() + 5,
                            d.entity.getZ(), 8F, 0xFFFFFFFF));
                }
            }
        }
        return out;
    }
}
