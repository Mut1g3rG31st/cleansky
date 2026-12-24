package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.Settings;
import dev.cleansky.dojo.PathFinder;
import dev.cleansky.dojo.PathWalker;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.dojo.SimpleNavigator;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.Island;
import dev.cleansky.util.PhysicalKeys;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /cs walk <x> <y> <z>}, {@code /cs walk npc <name>}, {@code /cs walk stop}: walks to a place on its own (user request; the
 * original has the walker, but only uses it inside its features). Uses {@link PathFinder}; far targets are walked in
 * parts, as the world loads. Pressing any movement key stops it, menus pause it, changing worlds ends it.
 * Automation: Hypixel can ban for this, so it has the UAYOR badge.
 */
public final class AutoWalk {
    private static final PlayerController.Feature feature =
            PlayerController.feature("AutoWalk", () -> Config.get().autoWalk, 20, 120);
    private static final SimpleNavigator navigator = new SimpleNavigator();
    private static final double ARRIVE = 1.0;

    private static Vec3 target;
    private static String name;
    private static ClientLevel level;
    private static double closest;
    private static int noProgress;
    private static boolean keysReleased;

    private AutoWalk() {}

    public static void start(double x, double y, double z, String label) {
        if (Settings.uiOnly() || !Config.get().autoWalk) {
            Chat.info("\u00a7cTurn on \"Auto Walk\" first (/cs gui > Auto Walk"
                    + (Settings.uiOnly() ? "; \"UI Features Only\" must be off" : "") + ").");
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        end();
        target = new Vec3(x, y, z);
        name = label;
        level = mc.level;
        closest = Double.MAX_VALUE;
        noProgress = 0;
        keysReleased = false;
        Chat.info("\u00a7aWalking to \u00a7f" + label + "\u00a7a. \u00a77Any movement key stops it.");
    }

    public static void toNpc(String query) {
        NpcWaypoints.Npc npc = NpcWaypoints.match(query);
        if (npc == null) {
            Chat.info("\u00a7cNo NPC matches \"" + query + "\".");
        } else if (!Island.is(npc.island())) {
            Chat.info("\u00a7e" + npc.name() + " is on " + npc.island() + ", go there first.");
        } else {
            start(npc.x(), npc.y(), npc.z(), npc.name());
        }
    }

    public static void stop() {
        if (target == null) {
            Chat.info("\u00a77Not walking.");
        } else {
            finish("\u00a7eStopped walking.");
        }
    }

    public static boolean active() {
        return target != null;
    }

    private static void finish(String message) {
        end();
        Chat.info(message);
    }

    private static void end() {
        target = null;
        navigator.stop(feature);
        navigator.reset();
        feature.cancel();
    }

    private static boolean movementKey(Options o) {
        return PhysicalKeys.down(o.keyUp) || PhysicalKeys.down(o.keyDown) || PhysicalKeys.down(o.keyLeft)
                || PhysicalKeys.down(o.keyRight) || PhysicalKeys.down(o.keyShift);
    }

    private static void tick(Minecraft mc) {
        if (target == null) {
            return;
        }
        LocalPlayer p = mc.player;
        if (p == null || mc.level != level || Settings.uiOnly() || !Config.get().autoWalk) {
            end();
            return;
        }
        if (mc.gui.screen() != null) {
            navigator.stop(feature);
            feature.cancel();
            return;
        }
        boolean key = movementKey(mc.options);
        if (!key) {
            keysReleased = true;
        } else if (keysReleased) {
            finish("\u00a7eStopped walking.");
            return;
        }
        feature.capture();
        if (!feature.getOwnsInput()) {
            return;
        }
        double distance = p.position().distanceTo(target);
        if (distance < closest - 1) {
            closest = distance;
            noProgress = 0;
        } else if (++noProgress > 1200) {
            finish("\u00a7cNo way to " + name + " found (one minute without getting closer).");
            return;
        }
        PathWalker.Step step = navigator.walker().steer(target, ARRIVE, PathFinder.Options.NORMAL);
        switch (step.status()) {
            case ARRIVED -> finish("\u00a7aArrived at \u00a7f" + name + "\u00a7a.");
            case FAILED -> {
                String why = navigator.walker().error();
                finish("\u00a7cCan't walk to " + name + "\u00a7c: " + (why == null ? "target can't be reached" : why) + ".");
            }
            case SEARCHING -> {
                if (p.onGround()) {
                    navigator.stop(feature);
                }
            }
            case MOVING -> navigator.press(feature, step.aim(), step.forward(), step.jump(), target, false, pitch(p, step.aim()));
        }
    }

    /** Looks a bit down the way, more so on stairs and falls. */
    private static float pitch(LocalPlayer p, Vec3 aim) {
        double flat = Math.max(2.5, Math.hypot(aim.x - p.getX(), aim.z - p.getZ()));
        return (float) Mth.clamp(8 + Math.toDegrees(Math.atan2(p.getY() - aim.y, flat)) * 0.7, -30, 40);
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(AutoWalk::tick);
        WorldRender.register(frame -> {
            LocalPlayer p = Minecraft.getInstance().player;
            if (target == null || p == null || !Config.get().autoWalkShowPath) {
                return;
            }
            Vec3 last = p.position().add(0, 0.1, 0);
            for (PathFinder.Point point : navigator.walker().ahead()) {
                Vec3 next = point.pos().add(0, 0.1, 0);
                Esp.line(frame, last, next, 0.3F, 1F, 0.6F, 0.9F, 0.05F, true);
                last = next;
            }
        });
    }
}
