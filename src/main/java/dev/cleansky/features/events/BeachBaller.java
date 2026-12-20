package dev.cleansky.features.events;

import com.mojang.authlib.properties.Property;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Automatic Beach Baller (Year of the Seal event; port of the reference mod's BeachBaller): toggled with
 * the "Toggle Automatic Beach Baller" key. Places a Bouncy Beach Ball from the hotbar (right-click every
 * 10 ticks until a ball appears), then runs under it so it bounces on your head: target = ball position
 * + 3 ticks of its movement, straight-line W/A/S/D toward it (8 sectors), optional sneaking, until the
 * action bar reaches "Bounces: 40"; then walks back to the start (within 2 blocks), right-clicks once
 * and places the next ball. Ball detection: entity named "Beach Ball", nearest slime while the server
 * says a ball is in the air, a "Dinnerbone" carrier, or an armor stand wearing the beach-ball head
 * (texture compared as text) or named "Beach Ball". Trajectory render: cyan trail (30 points), orange
 * prediction (gravity 0.03, drag 0.99) and a green landing marker at head height. HUD with state,
 * bounces n/40 and total completed. Turns off when a screen other than chat opens or no balls are left.
 *
 * <p>Simplified: HUD at a fixed position; right-clicks are not server-confirmed (the original's
 * BeachBallerUseFlow waits for the hotbar/screen to match before counting a use).
 */
public final class BeachBaller {
    private enum State { WAITING, BOUNCE, RETURN, PLACE }

    private static final Pattern BOUNCES = Pattern.compile("Bounces: (\\d{1,3})");
    private static final String BALL_TEXTURE_A = "ewogICJ0aW1lc3RhbXAiIDogMTczNjQyNzQ4ODAwNCwKICAicHJvZmlsZUlkIiA6ICIzN2JhNjRkYzkxOTg0OGI4YjZhNDdiYTg0ZDgwNDM3MCIsCiAgInByb2ZpbGVOYW1lIiA6ICJTb3lLb3NhIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzJhZGY5ZDcxMzY3Y2Q2ZTUwNWZiNDhjYWFhNWFjZGNkZmYyYTA5ZjY2YzQ4OGRhZjA0ZDA0NWVlMGJmNTI4ZTEiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==";
    private static final String BALL_TEXTURE_B = "eyJ0aW1lc3RhbXAiOjE1ODY2NjcxNjgzNzksInByb2ZpbGVJZCI6ImJlY2RkYjI4YTJjODQ5YjRhOWIwOTIyYTU4MDUxNDIwIiwicHJvZmlsZU5hbWUiOiJTdFR2Iiwic2lnbmF0dXJlUmVxdWlyZWQiOnRydWUsInRleHR1cmVzIjp7IlNLSU4iOnsidXJsIjoiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS8yOTllYTEyMGJkODNkMGM4MWEzYzQ2MjdmNWJjZTFiMTJmYjAzYmNiNTc3NzljNjNkY2M3N2UzZjRhZThhNzkzIn19fQ==";

    private static boolean enabled;
    private static final PlayerController.Feature control = PlayerController.feature("Beach Baller", () -> enabled
            && (Minecraft.getInstance().gui.screen() == null || Minecraft.getInstance().gui.screen() instanceof ChatScreen), 10);
    private static State state = State.WAITING;
    private static Vec3 startPos = Vec3.ZERO;
    private static Entity trackedBall;
    private static final ArrayDeque<Vec3> trail = new ArrayDeque<>();
    private static List<Vec3> predicted = new ArrayList<>();
    private static Vec3 landing;
    private static boolean descending;
    private static int awaitingDescendingTicks;
    private static int awaitingPlacedBallTicks;
    private static long serverBallActiveUntil;
    private static double lastVelocityY;
    private static boolean hasActiveRun;
    private static int bounceCount;
    private static long bounceTimer;
    private static int totalBounced;
    private static int tickCounter;

    private BeachBaller() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(BeachBaller::tick);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) {
                onActionBar(message.getString());
            } else {
                onServerMessage(message.getString());
            }
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> onServerMessage(message.getString()));
        WorldRender.register(BeachBaller::render);
        dev.cleansky.gui.MovableHud.register("beach_baller", "Beach Baller", (gw, gh) -> new int[] {6, 190, 140, 40}, (ctx, delta) -> renderHud(ctx));
    }

    private static void msg(String text) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) {
            p.sendSystemMessage(Component.literal("§b[CleanSky] §r" + text));
        }
    }

    private static String clean(String s) {
        return s.replaceAll("§.", "");
    }

    private static void onActionBar(String text) {
        Matcher m = BOUNCES.matcher(clean(text));
        if (m.find()) {
            bounceCount = Integer.parseInt(m.group(1));
            bounceTimer = System.currentTimeMillis();
        }
        if (System.currentTimeMillis() - bounceTimer > 2000L) {
            bounceCount = 0;
        }
    }

    private static void onServerMessage(String text) {
        String lower = clean(text).toLowerCase(Locale.US);
        long now = System.currentTimeMillis();
        if (lower.contains("bounce bonanza") || lower.contains("already have an active beach ball")
                || (lower.contains("bouncy beach ball") && lower.contains("in the air"))
                || (lower.contains("giant bouncy beach ball") && lower.contains("in the air"))) {
            serverBallActiveUntil = now + 65000L;
            awaitingPlacedBallTicks = Math.max(awaitingPlacedBallTicks, 40);
        }
        if (lower.contains("was kept in the air") || (lower.contains("earned") && lower.contains("fishy treat"))) {
            serverBallActiveUntil = 0;
        }
    }

    // ---- enable / disable ----

    private static void enable() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) {
            return;
        }
        if (!Config.get().beachBallerEnabled) {
            msg("§cBeach Baller is off. Turn it on in the CleanSky menu (Events).");
            return;
        }
        enabled = true;
        control.capture();
        setState(State.PLACE);
        startPos = p.position();
        trackedBall = null;
        trail.clear();
        predicted = new ArrayList<>();
        landing = null;
        descending = false;
        awaitingDescendingTicks = 0;
        awaitingPlacedBallTicks = 0;
        serverBallActiveUntil = 0;
        lastVelocityY = 0;
        hasActiveRun = false;
        bounceCount = 0;
        msg("§aBeach Baller enabled.");
        msg("§7It's highly recommended to use Beach Baller in an open area, to avoid collisions.");
    }

    private static void disable(boolean showMessage) {
        if (!enabled) {
            return;
        }
        enabled = false;
        releaseAll();
        control.cancel();
        trackedBall = null;
        state = State.WAITING;
        trail.clear();
        predicted = new ArrayList<>();
        landing = null;
        bounceCount = 0;
        if (showMessage) {
            msg("§cBeach Baller disabled.");
        }
    }

    private static void setState(State next) {
        state = next;
        tickCounter = 0;
        if (next != State.BOUNCE) {
            hasActiveRun = false;
        }
        if (next == State.WAITING || next == State.RETURN) {
            trackedBall = null;
            trail.clear();
            predicted = new ArrayList<>();
            landing = null;
            descending = false;
            awaitingDescendingTicks = 0;
        }
    }

    // ---- tick ----

    private static void tick(Minecraft mc) {
        while (KeyBinds.BEACH_BALLER.consumeClick()) {
            if (enabled) {
                disable(true);
            } else {
                enable();
            }
        }
        if (!enabled) {
            return;
        }
        if (!Config.get().beachBallerEnabled) {
            disable(true);
            return;
        }
        if (mc.gui.screen() != null && !(mc.gui.screen() instanceof ChatScreen)) {
            disable(true);
            return;
        }
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            return;
        }
        updateTrajectory(p);
        switch (state) {
            case BOUNCE -> bounce(mc, p);
            case RETURN -> returnToStart(mc, p);
            case PLACE -> place(mc, p);
            case WAITING -> { }
        }
    }

    private static boolean alive(Entity e) {
        return e != null && e.isAlive() && !e.isRemoved();
    }

    private static void updateTrajectory(LocalPlayer p) {
        Entity ball = trackedBall;
        if (!alive(ball)) {
            trail.clear();
            predicted = new ArrayList<>();
            landing = null;
            descending = false;
            awaitingDescendingTicks = 0;
            return;
        }
        Vec3 pos = ball.position();
        Vec3 vel = new Vec3(ball.getX() - ball.xo, ball.getY() - ball.yo, ball.getZ() - ball.zo);
        if (lastVelocityY > 0 && vel.y <= 0) {
            awaitingDescendingTicks = 5;
        }
        if (awaitingDescendingTicks > 0 && --awaitingDescendingTicks == 0) {
            descending = true;
        }
        if (vel.y > 0.1) {
            descending = false;
            awaitingDescendingTicks = 0;
        }
        lastVelocityY = vel.y;
        trail.addLast(pos);
        while (trail.size() > 30) {
            trail.removeFirst();
        }
        List<Vec3> path = new ArrayList<>();
        path.add(pos);
        landing = null;
        if (descending && vel.y <= 0) {
            double x = pos.x;
            double y = pos.y;
            double z = pos.z;
            double vx = vel.x;
            double vy = vel.y;
            double vz = vel.z;
            double bounceY = p.getY() + 1.8;
            for (int i = 0; i < 100; i++) {
                double px = x;
                double py = y;
                double pz = z;
                vx *= 0.99;
                vy = (vy - 0.03) * 0.99;
                vz *= 0.99;
                x += vx;
                y += vy;
                z += vz;
                path.add(new Vec3(x, y, z));
                if (vy < 0 && py > bounceY && y <= bounceY) {
                    double t = (py - bounceY) / (py - y);
                    landing = new Vec3(px + t * (x - px), bounceY, pz + t * (z - pz));
                    break;
                }
                if (y < bounceY - 10) {
                    break;
                }
            }
        } else {
            for (int i = 1; i <= 10; i++) {
                path.add(pos.add(vel.scale(i)));
            }
        }
        predicted = path;
    }

    private static void bounce(Minecraft mc, LocalPlayer p) {
        Entity ball = trackedBall;
        boolean has = alive(ball);
        boolean recent = System.currentTimeMillis() - bounceTimer < 1500L;
        if (has && bounceCount >= 1 && bounceCount <= 40) {
            hasActiveRun = true;
        }
        if (bounceCount <= 40) {
            if (has) {
                tickCounter = 0;
                double tx = ball.getX() + (ball.getX() - ball.xo) * 3.0;
                double tz = ball.getZ() + (ball.getZ() - ball.zo) * 3.0;
                double flat = Math.hypot(p.getX() - tx, p.getZ() - tz);
                control.setKeyDown(mc.options.keyShift, Config.get().beachBallerHoldShift);
                if (flat > 0.5) {
                    moveToward(mc, p, tx, tz);
                }
                if (flat < 0.2) {
                    stopMovement(mc);
                }
            } else if (++tickCounter > 10) {
                setState(State.RETURN);
            }
        } else {
            if (has && hasActiveRun && recent) {
                totalBounced++;
                setState(State.RETURN);
            }
            bounceCount = 0;
            hasActiveRun = false;
            trackedBall = null;
        }
    }

    private static void returnToStart(Minecraft mc, LocalPlayer p) {
        control.setKeyDown(mc.options.keyShift, false);
        trackedBall = null;
        if (p.position().distanceTo(startPos) < 2.0) {
            stopMovement(mc);
            if (ballSlot(p) == -1) {
                noBalls();
            } else if (control.useItem()) {
                setState(State.PLACE);
            }
        } else {
            moveToward(mc, p, startPos.x, startPos.z);
        }
    }

    private static void place(Minecraft mc, LocalPlayer p) {
        if (!alive(trackedBall)) {
            trackedBall = findBall(mc, p);
            if (trackedBall != null) {
                bounceCount = 0;
                hasActiveRun = false;
                awaitingPlacedBallTicks = 0;
                msg("Found ball!");
                setState(State.BOUNCE);
                return;
            }
        }
        int slot = ballSlot(p);
        if (slot == -1) {
            if (System.currentTimeMillis() < serverBallActiveUntil) {
                awaitingPlacedBallTicks = Math.max(awaitingPlacedBallTicks, 5);
            } else if (awaitingPlacedBallTicks > 0) {
                awaitingPlacedBallTicks--;
            } else {
                noBalls();
            }
            return;
        }
        if (p.getInventory().getSelectedSlot() != slot) {
            control.selectHotbar(slot);
            return;
        }
        if (++tickCounter % 10 == 0) {
            boolean last = p.getInventory().getItem(slot).getCount() <= 1;
            if (control.useItem() && last) {
                awaitingPlacedBallTicks = 40;
            }
        }
    }

    private static void noBalls() {
        msg("§cNo Bouncy Beach Ball found in your hotbar.");
        disable(true);
    }

    // ---- detection ----

    private static int ballSlot(LocalPlayer p) {
        for (String name : new String[] {"Bouncy Beach Ball", "Beach Ball"}) {
            for (int i = 0; i < 9; i++) {
                if (clean(p.getInventory().getItem(i).getHoverName().getString()).contains(name)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String name(Entity e) {
        Component c = e.getCustomName() != null ? e.getCustomName() : e.getName();
        return clean(c.getString());
    }

    private static String profileData(ItemStack stack) {
        ResolvableProfile profile = stack.get(DataComponents.PROFILE);
        if (profile == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Property prop : profile.partialProfile().properties().values()) {
            sb.append(prop.value()).append('\n');
        }
        return sb.toString();
    }

    private static boolean isBallHead(ItemStack head) {
        String data = profileData(head);
        return data.contains(BALL_TEXTURE_A) || data.contains(BALL_TEXTURE_B);
    }

    private static boolean hasBallName(ItemStack stack) {
        String n = clean(stack.getHoverName().getString()).toLowerCase(Locale.ROOT);
        return n.contains("bouncy beach ball") || n.contains("beach ball");
    }

    private static Entity findBall(Minecraft mc, LocalPlayer p) {
        AABB box = p.getBoundingBox().inflate(18.0);
        List<Entity> entities = mc.level.getEntities(p, box, e -> e != p && e.isAlive() && !e.isRemoved());
        for (Entity e : entities) {
            String n = name(e).toLowerCase(Locale.ROOT);
            if (n.contains("bouncy beach ball") || n.contains("beach ball")) {
                return e;
            }
        }
        if (System.currentTimeMillis() < serverBallActiveUntil) {
            Entity nearest = null;
            for (Entity e : entities) {
                if (e instanceof Slime && (nearest == null || e.distanceToSqr(p) < nearest.distanceToSqr(p))) {
                    nearest = e;
                }
            }
            if (nearest != null) {
                return nearest;
            }
            for (Entity e : entities) {
                if (name(e).equalsIgnoreCase("Dinnerbone")) {
                    return e;
                }
            }
        }
        List<ArmorStand> stands = new ArrayList<>();
        for (Entity e : entities) {
            if (e instanceof ArmorStand a) {
                ItemStack head = a.getItemBySlot(EquipmentSlot.HEAD);
                if (!head.isEmpty() && ((head.is(Items.PLAYER_HEAD) && head.get(DataComponents.PROFILE) != null) || hasBallName(head))) {
                    stands.add(a);
                }
            }
        }
        for (ArmorStand a : stands) {
            if (isBallHead(a.getItemBySlot(EquipmentSlot.HEAD))) {
                return a;
            }
        }
        for (ArmorStand a : stands) {
            if (hasBallName(a.getItemBySlot(EquipmentSlot.HEAD))) {
                return a;
            }
        }
        ArmorStand nearest = null;
        for (ArmorStand a : stands) {
            if (nearest == null || a.distanceToSqr(p) < nearest.distanceToSqr(p)) {
                nearest = a;
            }
        }
        return nearest;
    }

    // ---- movement (8 sectors like setCardinalMovement) ----

    private static void moveToward(Minecraft mc, LocalPlayer p, double tx, double tz) {
        double angle = -Math.toDegrees(Math.atan2(tx - p.getX(), tz - p.getZ())) - p.getYRot();
        while (angle < -180) {
            angle += 360;
        }
        while (angle > 180) {
            angle -= 360;
        }
        boolean w = angle >= -67.5 && angle <= 67.5;
        boolean s = angle >= 112.5 || angle <= -112.5;
        boolean a = angle >= -157.5 && angle <= -22.5;
        boolean d = angle >= 22.5 && angle <= 157.5;
        control.setKeyDown(mc.options.keyUp, w);
        control.setKeyDown(mc.options.keyDown, s);
        control.setKeyDown(mc.options.keyLeft, a);
        control.setKeyDown(mc.options.keyRight, d);
        control.setKeyDown(mc.options.keyJump, false);
    }

    private static void stopMovement(Minecraft mc) {
        control.setKeyDown(mc.options.keyUp, false);
        control.setKeyDown(mc.options.keyDown, false);
        control.setKeyDown(mc.options.keyLeft, false);
        control.setKeyDown(mc.options.keyRight, false);
        control.setKeyDown(mc.options.keyJump, false);
    }

    private static void releaseAll() {
        Minecraft mc = Minecraft.getInstance();
        stopMovement(mc);
        control.setKeyDown(mc.options.keyShift, false);
        control.pressUse(false);
    }

    // ---- rendering ----

    private static void render(WorldRender.Frame f) {
        if (!enabled) {
            return;
        }
        List<Vec3> t = new ArrayList<>(trail);
        for (int i = 0; i + 1 < t.size(); i++) {
            float alpha = (80 + 120 * i / (float) t.size()) / 255.0F;
            Esp.line(f, t.get(i), t.get(i + 1), 0.0F, 1.0F, 1.0F, alpha, 0.05F, true);
        }
        List<Vec3> path = predicted;
        for (int i = 0; i + 1 < path.size(); i++) {
            float alpha = Math.max(200.0F * (1.0F - (float) i / path.size()), 20.0F) / 255.0F;
            Esp.line(f, path.get(i), path.get(i + 1), 1.0F, 0.647F, 0.0F, alpha, 0.05F, true);
        }
        Vec3 lp = landing;
        if (lp != null) {
            double m = 0.3;
            Esp.line(f, new Vec3(lp.x - m, lp.y, lp.z), new Vec3(lp.x + m, lp.y, lp.z), 0.196F, 1.0F, 0.196F, 1.0F, 0.07F, true);
            Esp.line(f, new Vec3(lp.x, lp.y, lp.z - m), new Vec3(lp.x, lp.y, lp.z + m), 0.196F, 1.0F, 0.196F, 1.0F, 0.07F, true);
            LocalPlayer p = Minecraft.getInstance().player;
            double ground = Math.floor(p != null ? p.getY() : lp.y);
            AABB box = new AABB(Math.floor(lp.x), ground, Math.floor(lp.z), Math.floor(lp.x) + 1, ground + 1, Math.floor(lp.z) + 1);
            Esp.box(f, box, 0.196F, 1.0F, 0.196F, 0.0F, 1.0F, true, 0.03F, false);
        }
    }

    private static void renderHud(GuiGraphicsExtractor g) {
        if (!enabled) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String stateName = switch (state) {
            case BOUNCE -> "Bouncing";
            case RETURN -> "Returning";
            case PLACE -> "Placing";
            case WAITING -> "Waiting";
        };
        String[] lines = {
                "§e§lBeach Baller",
                "§7State: §f" + stateName,
                "§7Bounces: §f" + bounceCount + "/40",
                "§7Total completed: §f" + String.format(Locale.US, "%,d", totalBounced)
        };
        int w = 0;
        for (String l : lines) {
            w = Math.max(w, mc.font.width(l));
        }
        int x = 6;
        int y = 190;
        g.fill(x - 3, y - 3, x + w + 3, y + lines.length * 10 + 1, 0x90000000);
        for (int i = 0; i < lines.length; i++) {
            g.text(mc.font, lines[i], x, y + i * 10, 0xFFFFFFFF);
        }
    }
}
