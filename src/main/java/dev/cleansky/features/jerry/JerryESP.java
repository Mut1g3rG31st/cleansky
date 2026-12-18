package dev.cleansky.features.jerry;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jerry ESP + "Line to Jerry" (Jerry Workshop): boxes and/or tracer lines to Green/Blue/Purple/
 * Golden Jerries in their rarity color, within 64 blocks. Port of the reference mod's JerryESP and
 * JerryTargetRules: the Jerry is the mob whose entity id is one below its nametag armor stand;
 * by default only your own Jerries ("Name's Golden Jerry"), or every Jerry with "Highlight every
 * Jerry". Box: fill 0.1, outline 1.0, exact bounds, through walls.
 */
public final class JerryESP {
    private static final double MAX_DISTANCE_SQ = 4096.0;
    private static final Pattern FORMATTING = Pattern.compile("(?i)\u00a7[0-9A-FK-OR]");
    private static final Pattern OWNED = Pattern.compile(
            "(?<![A-Za-z0-9_])([A-Za-z0-9_]{1,16})'s (Green|Blue|Purple|Golden) Jerry(?:a)?(?: \\d+ Hits)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern BARE = Pattern.compile(
            "^(?:\\[Lv\\d+] )?(Green|Blue|Purple|Golden) Jerry(?: \\d+ Hits)?$", Pattern.CASE_INSENSITIVE);

    enum Rarity {
        GREEN(0x55FF55), BLUE(0x5555FF), PURPLE(0xAA00AA), GOLDEN(0xFFAA00);
        final int rgb;
        Rarity(int rgb) { this.rgb = rgb; }
    }

    record Jerry(String owner, Rarity rarity) {
        boolean visibleTo(String playerName, boolean includeOthers) {
            return includeOthers || (owner != null && owner.equalsIgnoreCase(playerName));
        }
    }

    private record Target(LivingEntity mob, Jerry jerry) {}

    private static List<Target> tracked = List.of();
    private static ClientLevel trackedWorld;

    private JerryESP() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(JerryESP::tick);
        WorldRender.register(JerryESP::render);
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> clear());
    }

    static Jerry parse(String name) {
        String plain = FORMATTING.matcher(name).replaceAll("").trim();
        Matcher m = OWNED.matcher(plain);
        if (m.find()) {
            return new Jerry(m.group(1), Rarity.valueOf(m.group(2).toUpperCase(Locale.ROOT)));
        }
        m = BARE.matcher(plain);
        return m.matches() ? new Jerry(null, Rarity.valueOf(m.group(1).toUpperCase(Locale.ROOT))) : null;
    }

    private static boolean active() {
        return Config.get().jerryESPEnabled || Config.get().jerryTracerEnabled;
    }

    private static void clear() {
        tracked = List.of();
        trackedWorld = null;
    }

    private static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !active()) {
            clear();
            return;
        }
        if (trackedWorld != level) {
            clear();
        }
        trackedWorld = level;
        String me = player.getName().getString();
        boolean everyJerry = Config.get().jerryESPIgnorePlayerNames;
        Map<Integer, Target> targets = new LinkedHashMap<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof ArmorStand stand) || !stand.isAlive() || stand.distanceToSqr(player) > MAX_DISTANCE_SQ) {
                continue;
            }
            Jerry jerry = parse(stand.getName().getString());
            if (jerry == null || !jerry.visibleTo(me, everyJerry)) {
                continue;
            }
            if (level.getEntity(stand.getId() - 1) instanceof LivingEntity mob && !(mob instanceof ArmorStand)
                    && !(mob instanceof Player) && mob.isAlive() && mob.distanceToSqr(player) <= MAX_DISTANCE_SQ) {
                targets.put(mob.getId(), new Target(mob, jerry));
            }
        }
        tracked = new ArrayList<>(targets.values());
    }

    private static void render(WorldRender.Frame frame) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!active() || trackedWorld != mc.level || player == null) {
            return;
        }
        Camera camera = frame.camera();
        Vec3 origin = frame.cameraPos().add(camera.getNearPlane(1.0F).getPointOnPlane(0.0F, 0.0F).normalize().scale(0.25));
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        String me = player.getName().getString();
        for (Target t : tracked) {
            LivingEntity mob = t.mob();
            if (!mob.isAlive() || mob.distanceToSqr(player) > MAX_DISTANCE_SQ
                    || !t.jerry().visibleTo(me, Config.get().jerryESPIgnorePlayerNames)) {
                continue;
            }
            int rgb = t.jerry().rarity().rgb;
            float r = ((rgb >> 16) & 0xFF) / 255F, g = ((rgb >> 8) & 0xFF) / 255F, b = (rgb & 0xFF) / 255F;
            AABB box = Esp.interpolatedBox(mob, pt);
            if (Config.get().jerryESPEnabled) {
                Esp.box(frame, box, r, g, b, 0.1F, 1.0F, true, 0.008F, true);
            }
            if (Config.get().jerryTracerEnabled) {
                Esp.tracer(frame, origin, box.getCenter(), camera.getFov(), mc.getWindow().getHeight(), r, g, b);
            }
        }
    }
}
