package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Auto Jax (port of the reference mod's AutoJax + AutoJaxRules + AutoJaxShortbowAim): during Jax's
 * Practice Mode in the Hub, standing on the pressure plate (-55.5 62 -81.5, ±0.9) with a shortbow
 * (name contains "Shortbow" or id TERMINATOR), shoots the 14 redstone lamps that are still unlit,
 * starting at a random lamp. Each aim is simulated like an arrow (velocity 3, gravity 0.05, drag 0.99,
 * 5×5×5 sample points per lamp face, 15 pitch iterations, only points the arrow actually reaches
 * first), the centre-most valid point is chosen, and the camera turns in the bow's shot cooldown
 * (lore "Shot Cooldown: x s", default 0.25 s, ±10 ms jitter) before firing. Starts on
 * "Duration: 0s" / "Goal: Shoot all targets in …", stops on cancel/completion messages.
 *
 * <p>Simplified: the turn is a constant-speed rotation over the cooldown instead of the original's
 * timed rotation engine; shots are not server-confirmed.
 */
public final class AutoJax {
    private static final double START_X = -55.5;
    private static final double START_Y = 62.0;
    private static final double START_Z = -81.5;
    private static final List<BlockPos> LAMPS = List.of(new BlockPos(-52, 66, -86), new BlockPos(-46, 64, -88),
            new BlockPos(-44, 62, -87), new BlockPos(-44, 63, -82), new BlockPos(-46, 62, -80), new BlockPos(-47, 64, -78),
            new BlockPos(-46, 60, -75), new BlockPos(-51, 63, -71), new BlockPos(-55, 61, -71), new BlockPos(-56, 63, -71),
            new BlockPos(-61, 63, -73), new BlockPos(-63, 61, -78), new BlockPos(-63, 62, -82), new BlockPos(-63, 63, -86));
    private static final Pattern START_GOAL = Pattern.compile("^Goal:\\s*Shoot all targets in \\d+(?:\\.\\d+)?s!?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern COOLDOWN = Pattern.compile("Shot Cooldown: \\+?([\\d,]+(?:\\.\\d+)?)");
    private static final Pattern AREA = Pattern.compile("\\bArea\\s*:", Pattern.CASE_INSENSITIVE);
    private static final Pattern HUB = Pattern.compile("\\bArea\\s*:\\s*(?:The\\s+)?Hub\\b", Pattern.CASE_INSENSITIVE);

    private enum Round { START, CANCEL, COMPLETE, OTHER }

    private record Aim(float yaw, float pitch, long completesAt, float speed) {}

    private static boolean active;
    private static final PlayerController.Feature control = PlayerController.feature("Auto Jax",
            () -> Config.get().autoJaxEnabled && active && Minecraft.getInstance().gui.screen() == null, 10);
    private static ClientLevel observedLevel;
    private static boolean bowWarned;
    private static boolean awaitingShot;
    private static int nextLamp;
    private static long lastShotAt;
    private static Aim aim;
    private static boolean lastKnownHub;
    private static Round lastRound = Round.OTHER;
    private static long lastRoundAt = Long.MIN_VALUE;

    private AutoJax() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> worldBoundary());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> worldBoundary());
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> handle(message.getString()));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> handle(message.getString()));
        ClientTickEvents.START_CLIENT_TICK.register(AutoJax::tick);
    }

    private static String clean(String s) {
        return s.replaceAll("(?i)§[0-9A-FK-OR]", "").trim();
    }

    private static Round classify(String message) {
        if (message.contains("Duration: 0s") || START_GOAL.matcher(message).matches()) {
            return Round.START;
        }
        if (message.equals("Cancelled! You cannot leave the pressure plate!")) {
            return Round.CANCEL;
        }
        if (message.startsWith("You completed Practice Mode in") || message.startsWith("HIGH SCORE You completed Practice Mode in")) {
            return Round.COMPLETE;
        }
        return Round.OTHER;
    }

    private static void handle(String raw) {
        if (!Config.get().autoJaxEnabled) {
            return;
        }
        Round round = classify(clean(raw));
        long now = System.currentTimeMillis();
        if (round == Round.OTHER) {
            return;
        }
        long elapsed = now - lastRoundAt;
        if (round == lastRound && elapsed >= 0 && elapsed <= 1000) {
            return;
        }
        lastRound = round;
        lastRoundAt = now;
        if (round == Round.START) {
            startRound();
        } else {
            reset();
        }
    }

    private static boolean atStart(LocalPlayer p) {
        return Math.abs(p.getY() - START_Y) < 0.001 && Math.abs(p.getX() - START_X) <= 0.9 && Math.abs(p.getZ() - START_Z) <= 0.9;
    }

    private static boolean inHub(Minecraft mc) {
        if (mc.getConnection() == null) {
            return false;
        }
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            Component d = info.getTabListDisplayName();
            String line = clean(d != null ? d.getString() : info.getProfile().name());
            if (AREA.matcher(line).find()) {
                lastKnownHub = HUB.matcher(line).find();
                return lastKnownHub;
            }
        }
        return lastKnownHub;
    }

    private static boolean isShortbow(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        String id = "";
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            CompoundTag root = data.copyTag();
            id = root.getCompoundOrEmpty("ExtraAttributes").getStringOr("id", "");
            if (id.isEmpty()) {
                id = root.getStringOr("id", "");
            }
        }
        return stack.getHoverName().getString().toLowerCase().contains("shortbow") || id.equals("TERMINATOR");
    }

    private static long cooldownMs(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (Component line : lore.lines()) {
                Matcher m = COOLDOWN.matcher(line.getString());
                if (m.find()) {
                    try {
                        return Math.clamp((long) (Double.parseDouble(m.group(1).replace(",", "")) * 1000.0), 50L, 2000L);
                    } catch (NumberFormatException ignored) {
                        // fall through to the default
                    }
                }
            }
        }
        return 250L;
    }

    private static void warnNoBow(LocalPlayer p) {
        if (!bowWarned) {
            p.sendSystemMessage(Component.literal("§b[CleanSky] §cHold your shortbow to start."));
            bowWarned = true;
        }
    }

    private static void startRound() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || !inHub(mc) || !atStart(p)) {
            return;
        }
        clearAim();
        active = true;
        nextLamp = ThreadLocalRandom.current().nextInt(LAMPS.size());
        if (!isShortbow(p.getMainHandItem())) {
            warnNoBow(p);
        } else {
            bowWarned = false;
            lastShotAt = System.currentTimeMillis();
        }
    }

    private static void tick(Minecraft mc) {
        if (mc.level != observedLevel) {
            reset();
            observedLevel = mc.level;
        }
        if (!Config.get().autoJaxEnabled) {
            if (active) {
                reset();
            }
            return;
        }
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            reset();
            return;
        }
        if (!active) {
            return;
        }
        if (!inHub(mc) || !atStart(p) || mc.gui.screen() != null) {
            clearAim();
            return;
        }
        ItemStack stack = p.getMainHandItem();
        if (!isShortbow(stack)) {
            warnNoBow(p);
            clearAim();
            return;
        }
        bowWarned = false;
        control.capture();
        long now = System.currentTimeMillis();
        long cooldown = cooldownMs(stack);
        if (awaitingShot) {
            if (aim == null) {
                awaitingShot = false;
                return;
            }
            boolean settled = control.rotateTo(aim.yaw(), aim.pitch(), 100, aim.speed(), 0.35F, 0.0F);
            if (now - lastShotAt >= cooldown && settled && control.useItem()) {
                lastShotAt = now;
                clearAim();
                nextLamp = (nextLamp + 1) % LAMPS.size();
            }
            return;
        }
        if (aim != null) {
            boolean settled = control.rotateTo(aim.yaw(), aim.pitch(), 100, aim.speed(), 0.35F, 0.0F);
            if (now >= aim.completesAt() && settled) {
                awaitingShot = true;
            }
            return;
        }
        Integer target = nextUnlit(mc.level);
        if (target == null) {
            return;
        }
        float[] angles = findClearAim(mc.level, p, LAMPS.get(target));
        if (angles == null) {
            nextLamp = (nextLamp + 1) % LAMPS.size();
            return;
        }
        int jitter = ThreadLocalRandom.current().nextInt(-10, 11);
        long duration = Math.max(cooldown + jitter, 1L);
        double turn = Math.hypot(Mth.wrapDegrees(angles[0] - p.getYRot()), angles[1] - p.getXRot());
        float speed = (float) Math.max(turn / (duration / 1000.0), 30.0);
        aim = new Aim(angles[0], angles[1], now + duration, speed);
        control.rotateTo(aim.yaw(), aim.pitch(), 100, aim.speed(), 0.35F, 0.0F);
    }

    private static Integer nextUnlit(ClientLevel level) {
        int n = LAMPS.size();
        int first = Math.floorMod(nextLamp, n);
        for (int offset = 0; offset < n; offset++) {
            int i = (first + offset) % n;
            BlockState s = level.getBlockState(LAMPS.get(i));
            if (s.is(Blocks.REDSTONE_LAMP) && !s.getValue(RedstoneLampBlock.LIT)) {
                nextLamp = i;
                return i;
            }
        }
        return null;
    }

    // ---- AutoJaxShortbowAim ----

    private static Vec3 direction(float yawDeg, float pitchDeg) {
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        double cp = Math.cos(pitch);
        return new Vec3(-cp * Math.sin(yaw), -Math.sin(pitch), cp * Math.cos(yaw));
    }

    private static double horizontal(Vec3 a, Vec3 b) {
        double dx = b.x - a.x;
        double dz = b.z - a.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static Double arrowYAtRange(Vec3 eye, float yaw, float pitch, double range) {
        Vec3 pos = eye;
        Vec3 vel = direction(yaw, pitch).scale(3.0);
        for (int i = 0; i < 120; i++) {
            Vec3 prev = pos;
            pos = pos.add(vel);
            double h = horizontal(eye, pos);
            if (h >= range) {
                double ph = horizontal(eye, prev);
                double span = h - ph;
                double t = span > 1.0E-9 ? (range - ph) / span : 0.0;
                return prev.y + (pos.y - prev.y) * t;
            }
            vel = new Vec3(vel.x * 0.99, vel.y * 0.99 - 0.05, vel.z * 0.99);
        }
        return null;
    }

    static float[] computeAim(Vec3 eye, Vec3 target) {
        double dx = target.x - eye.x;
        double dz = target.z - eye.z;
        double range = Math.sqrt(dx * dx + dz * dz);
        if (range < 1.0E-4) {
            return null;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = Math.clamp((float) -Math.toDegrees(Math.atan2(target.y - eye.y, range)), -88.0F, 88.0F);
        for (int i = 0; i < 15; i++) {
            Double y = arrowYAtRange(eye, yaw, pitch, range);
            if (y == null) {
                return null;
            }
            double miss = target.y - y;
            if (Math.abs(miss) < 0.02) {
                return new float[] {yaw, pitch};
            }
            Double probe = arrowYAtRange(eye, yaw, pitch + 1.0F, range);
            if (probe == null) {
                return null;
            }
            double slope = probe - y;
            if (Math.abs(slope) < 1.0E-4) {
                return null;
            }
            pitch = Math.clamp(pitch + (float) Math.clamp(miss / slope, -25.0, 25.0), -88.0F, 88.0F);
        }
        return new float[] {yaw, pitch};
    }

    private static BlockPos firstHit(ClientLevel level, LocalPlayer p, Vec3 eye, float[] angles) {
        Vec3 pos = eye;
        Vec3 vel = direction(angles[0], angles[1]).scale(3.0);
        for (int i = 0; i < 120; i++) {
            Vec3 next = pos.add(vel);
            BlockHitResult hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, (Entity) p));
            if (hit.getType() == HitResult.Type.BLOCK) {
                return hit.getBlockPos();
            }
            pos = next;
            vel = new Vec3(vel.x * 0.99, vel.y * 0.99 - 0.05, vel.z * 0.99);
        }
        return null;
    }

    private static float[] findClearAim(ClientLevel level, LocalPlayer p, BlockPos target) {
        Vec3 eye = p.getEyePosition();
        List<Vec3> points = new ArrayList<>();
        List<float[]> angles = new ArrayList<>();
        for (int xi = 0; xi < 5; xi++) {
            for (int yi = 0; yi < 5; yi++) {
                for (int zi = 0; zi < 5; zi++) {
                    Vec3 point = new Vec3(target.getX() + 0.05 + 0.9 * xi / 4.0, target.getY() + 0.05 + 0.9 * yi / 4.0,
                            target.getZ() + 0.05 + 0.9 * zi / 4.0);
                    float[] a = computeAim(eye, point);
                    if (a != null && target.equals(firstHit(level, p, eye, a))) {
                        points.add(point);
                        angles.add(a);
                    }
                }
            }
        }
        if (points.isEmpty()) {
            return null;
        }
        double cx = 0;
        double cy = 0;
        double cz = 0;
        for (Vec3 v : points) {
            cx += v.x;
            cy += v.y;
            cz += v.z;
        }
        Vec3 centroid = new Vec3(cx / points.size(), cy / points.size(), cz / points.size());
        int best = 0;
        for (int i = 1; i < points.size(); i++) {
            if (points.get(i).distanceToSqr(centroid) < points.get(best).distanceToSqr(centroid)) {
                best = i;
            }
        }
        return angles.get(best);
    }

    private static void clearAim() {
        control.cancel();
        aim = null;
        awaitingShot = false;
        control.clearAim();
    }

    private static void reset() {
        clearAim();
        active = false;
        bowWarned = false;
        nextLamp = 0;
        lastShotAt = 0;
    }

    private static void worldBoundary() {
        reset();
        observedLevel = null;
        lastKnownHub = false;
        lastRound = Round.OTHER;
        lastRoundAt = Long.MIN_VALUE;
    }
}
