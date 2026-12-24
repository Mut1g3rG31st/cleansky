package dev.cleansky.dojo;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Lets Dojo disciplines smoothly turn the player's view, select a hotbar slot, and hold/release the
 * "use item" key, one discipline at a time.
 *
 * This replaces the reference mod's PlayerControllerUtil (7,726 lines: token/generation/session-based
 * input arbitration meant for arbitrarily many simultaneous "Features"). CleanSky only ever runs one
 * Dojo discipline at a time, so this keeps the same public shape and the same tuning numbers
 * (rotateTo's defaults and the values Mastery calls it with are copied as-is), but the bookkeeping
 * behind it is a plain priority list instead of that whole engine. Rotations follow the original's
 * turn math 1:1 (per frame, as synthetic mouse movement through MouseHandlerTurnMixin, see rotateTo).
 * Left out: the original's request queue, server-confirmed hotbar swaps and click receipts.
 */
public final class PlayerController {
    private static final List<Feature> features = new ArrayList<>();
    private static Feature owner;
    /** The one pending rotation (the original also keeps a single Aim). */
    private static Aim aim;

    private PlayerController() {}

    public static Feature feature(String name, BooleanSupplier enabled, int priority) {
        return feature(name, enabled, priority, 0);
    }

    /** Like the original's feature(...): rotationRampMs (0-250) eases the start of every turn in. */
    public static Feature feature(String name, BooleanSupplier enabled, int priority, int rotationRampMs) {
        Feature f = new Feature(name, enabled, priority, Math.max(0, Math.min(250, rotationRampMs)));
        features.add(f);
        return f;
    }

    /** Re-picks which enabled, captured feature (highest priority first) currently owns input. */
    static void resolveOwnership() {
        Feature best = null;
        for (Feature f : features) {
            if (f.captured && f.isEnabled() && (best == null || f.priority > best.priority)) {
                best = f;
            }
        }
        if (owner != best) {
            if (owner != null) {
                owner.releaseInputNow();
            }
            owner = best;
        }
    }

    /**
     * Called by MouseHandlerTurnMixin right before vanilla turns the player this frame. Returns the extra
     * raw mouse counts (x, y) to add, or null. Same math as the original's turn(): degrees per count from
     * the sensitivity option, inverted axes pre-compensated. Real mouse movement (rawX/rawY != 0) cancels
     * the turn, as does smooth camera or a spyglass.
     */
    public static double[] mouseTurn(double rawX, double rawY) {
        Aim p = aim;
        if (p == null) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || owner != p.feature || !p.feature.getActive()
                || rawX != 0.0 || rawY != 0.0 || mc.options.smoothCamera || player.isScoping()) {
            aim = null;
            return null;
        }
        double[] step = p.step(player.getYRot(), player.getXRot(), System.nanoTime());
        if (step == null) {
            return null;
        }
        double base = mc.options.sensitivity().get() * 0.6 + 0.2;
        double degreesPerCount = base * base * base * 8.0 * 0.15;
        if (!(degreesPerCount > 0.0) || Double.isInfinite(degreesPerCount)) {
            return null;
        }
        double ix = mc.options.invertMouseX().get() ? -1.0 : 1.0;
        double iy = mc.options.invertMouseY().get() ? -1.0 : 1.0;
        return new double[]{step[0] / degreesPerCount * ix, step[1] / degreesPerCount * iy};
    }

    private static final class Aim {
        final Feature feature;
        final long rampStartedAt;
        final double rampSeconds;
        long sampledAt;
        double yaw;
        double pitch;
        double response;
        double speed;
        double tolerance;

        Aim(Feature feature, long now, double rampSeconds) {
            this.feature = feature;
            this.sampledAt = now;
            this.rampStartedAt = now;
            this.rampSeconds = rampSeconds;
        }

        /** One step in degrees (yaw, pitch) for the time since the last step, or null if none is due. */
        double[] step(double currentYaw, double currentPitch, long now) {
            double dt = Math.min(Math.max(now - sampledAt, 0L) / 1.0E9, 0.05);
            sampledAt = now;
            if (dt <= 0.0) {
                return null;
            }
            double dy = yaw - currentYaw;
            double dp = pitch - currentPitch;
            double length = Math.hypot(dy, dp);
            if (length <= tolerance) {
                return null;
            }
            double t = rampSeconds > 0.0
                    ? Math.max(0.0, Math.min(1.0, Math.max(now - rampStartedAt, 0L) / 1.0E9 / rampSeconds)) : 1.0;
            double ramp = t * t * (3.0 - 2.0 * t);
            double scale = Math.min(1.0 - Math.exp(-dt / response), speed * ramp * dt / length);
            return new double[]{dy * scale, dp * scale};
        }
    }

    public enum HotbarResult { READY, SWAPPED, BLOCKED }

    public static final class Feature {
        private final String name;
        private final BooleanSupplier enabled;
        private final int priority;
        private final int rampMs;
        private boolean captured;

        private Float targetYaw;
        private Float targetPitch;
        private boolean usePressed;
        private final Set<KeyMapping> heldKeys = new HashSet<>();

        private Feature(String name, BooleanSupplier enabled, int priority, int rampMs) {
            this.rampMs = rampMs;
            this.name = name;
            this.enabled = enabled;
            this.priority = priority;
        }

        public String name() {
            return name;
        }

        /** Registers this feature as wanting input. Call every tick you want to stay in control. */
        public void capture() {
            captured = true;
            resolveOwnership();
        }

        public void cancel() {
            captured = false;
            if (owner == this) {
                releaseInputNow();
                owner = null;
            }
            targetYaw = null;
            targetPitch = null;
            dropAim();
        }

        private void dropAim() {
            if (aim != null && aim.feature == this) {
                aim = null;
            }
        }

        public boolean getActive() {
            return captured && isEnabled();
        }

        /** Never enabled while "UI Features Only" is on (catch-all, e.g. for /cs rotate). */
        private boolean isEnabled() {
            return !dev.cleansky.Settings.uiOnly() && enabled.getAsBoolean();
        }

        /** True only for the one feature currently allowed to actually move the mouse/press keys. */
        public boolean getOwnsInput() {
            resolveOwnership();
            return owner == this;
        }

        /**
         * Turns toward (yaw, pitch) the way the original does (PlayerControllerUtil.featureRotate + turn):
         * the target is stored, and every rendered frame MouseHandlerTurnMixin moves the view a
         * fraction of the way there as synthetic mouse movement (exponential approach with time constant
         * responseTimeMs, capped at maxSpeedDegPerSecond, optional smoothstep ramp-in). Same clamps as the
         * original: response 10-500 ms, speed 1-720 deg/s, tolerance 0.02-0.5 deg, interaction tolerance
         * up to 15 deg. Moving the real mouse cancels the current turn (the original's MANUAL_INPUT).
         *
         * Returns true once the view is within the interaction tolerance (or the tolerance, if none is
         * given), i.e. when the original's interactionAimReady would let a click through.
         */
        public boolean rotateTo(float yaw, float pitch, int responseTimeMs, float maxSpeedDegPerSecond,
                                 float tolerance, float interactionTolerance) {
            if (!getOwnsInput()) {
                return false;
            }
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || mc.options.smoothCamera || player.isScoping()) {
                return false;
            }
            float targetPitch = Math.max(-90.0F, Math.min(90.0F, pitch));
            int response = Math.max(10, Math.min(500, responseTimeMs));
            float speed = Math.max(1.0F, Math.min(720.0F, maxSpeedDegPerSecond));
            float tol = Math.max(0.02F, Math.min(0.5F, tolerance));
            float actionTol = interactionTolerance > 0.0F ? Math.max(tol, Math.min(15.0F, interactionTolerance)) : tol;
            targetYaw = yaw;
            this.targetPitch = targetPitch;

            float yawErr = wrapDegrees(yaw - player.getYRot());
            float pitchErr = targetPitch - player.getXRot();
            if (Math.abs(yawErr) <= tol && Math.abs(pitchErr) <= tol) {
                if (aim != null && aim.feature == this) {
                    aim = null; // settled, like the original's picked(): aim is dropped
                }
                return true;
            }

            long now = System.nanoTime();
            Aim a = aim != null && aim.feature == this ? aim : null;
            if (a == null) {
                a = new Aim(this, now, rampMs / 1000.0);
                aim = a;
            }
            a.yaw = player.getYRot() + yawErr;
            a.pitch = targetPitch;
            a.response = response / 1000.0;
            a.speed = speed;
            a.tolerance = tol;

            if (!mc.isWindowActive()) {
                // Window not focused: vanilla doesn't turn the player, so apply the same step per tick.
                double[] step = a.step(player.getYRot(), player.getXRot(), now);
                if (step != null) {
                    player.setYRot((float) (player.getYRot() + step[0]));
                    player.setXRot((float) Math.max(-90.0, Math.min(90.0, player.getXRot() + step[1])));
                }
            }
            return Math.abs(yawErr) <= actionTol && Math.abs(pitchErr) <= actionTol;
        }

        public static float rotateToDefaultResponseTimeMs() {
            return 100;
        }

        /** Holds (true) or releases (false) the vanilla "use item" key, while this feature owns input. */
        public void pressUse(boolean down) {
            boolean owns = getOwnsInput(); // first: losing the input here still has to release what was held
            usePressed = down;
            if (!owns) {
                return;
            }
            Minecraft.getInstance().options.keyUse.setDown(down);
        }

        /**
         * Performs one melee attack on the entity, as if you'd left-clicked it: the attack itself
         * (gameMode.attack) plus the arm swing a real click always produces.
         */
        public void attack(net.minecraft.world.entity.Entity target) {
            if (!getOwnsInput()) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.gameMode != null) {
                mc.gameMode.attack(mc.player, target);
                mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        }

        /**
         * Turns toward a world point with the reference mod's lookAt defaults (240 deg/s, 0.12 deg
         * tolerance). Returns true once the view is on target.
         */
        public boolean lookAt(net.minecraft.world.phys.Vec3 point) {
            return lookAt(point, 100, 240.0F, 0.12F, 0.0F);
        }

        /** lookAt with explicit rotation values, like the original's lookAt(point, response, speed, tol, actionTol). */
        public boolean lookAt(net.minecraft.world.phys.Vec3 point, int responseTimeMs, float maxSpeedDegPerSecond,
                              float tolerance, float interactionTolerance) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) {
                return false;
            }
            double dx = point.x - player.getX();
            double dy = point.y - player.getEyeY();
            double dz = point.z - player.getZ();
            double flat = Math.max(Math.sqrt(dx * dx + dz * dz), 0.001);
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float pitch = (float) Math.toDegrees(-Math.atan2(dy, flat));
            return rotateTo(yaw, pitch, responseTimeMs, maxSpeedDegPerSecond, tolerance, interactionTolerance);
        }

        /**
         * Right-clicks the entity like a real click, but only if the crosshair is actually on it
         * (same requirement as the reference mod's expected-hit check). Returns true if the click
         * was made.
         */
        public boolean interact(net.minecraft.world.entity.Entity target) {
            Minecraft mc = Minecraft.getInstance();
            if (!getOwnsInput() || mc.player == null || mc.gameMode == null
                    || !(mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit)
                    || hit.getEntity() != target) {
                return false;
            }
            var result = mc.gameMode.interact(mc.player, target, hit, net.minecraft.world.InteractionHand.MAIN_HAND);
            if (result.consumesAction()) {
                mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
            return true;
        }

        /**
         * Right-clicks the block like a real click, but only if the crosshair is on exactly that block
         * (the reference mod's ExpectedHit.Block check). Returns true if the click was made.
         */
        public boolean useOn(net.minecraft.core.BlockPos target) {
            Minecraft mc = Minecraft.getInstance();
            if (!getOwnsInput() || mc.player == null || mc.gameMode == null
                    || !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit)
                    || !hit.getBlockPos().equals(target)) {
                return false;
            }
            var result = mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
            if (result.consumesAction()) {
                mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
            return true;
        }

        /** Holds (true) or releases (false) any vanilla movement/action key, e.g. options.keyUp. */
        /**
         * One right-click "use item" with the main hand, as if you'd pressed right click once
         * (gameMode.useItem, plus the arm swing when the item reacts). Used by Auto Soulcry.
         */
        public boolean useItem() {
            if (!getOwnsInput()) {
                return false;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.gameMode == null) {
                return false;
            }
            net.minecraft.world.InteractionResult result = mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
            if (result instanceof net.minecraft.world.InteractionResult.Success success
                    && success.swingSource() == net.minecraft.world.InteractionResult.SwingSource.CLIENT) {
                mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
            return true;
        }

        public void setKeyDown(KeyMapping key, boolean down) {
            boolean owns = getOwnsInput(); // first: losing the input here still has to release what was held
            if (down) {
                heldKeys.add(key);
            } else {
                heldKeys.remove(key);
            }
            if (!owns) {
                return;
            }
            key.setDown(down);
        }

        public void clearAim() {
            targetYaw = null;
            targetPitch = null;
            dropAim();
        }

        /**
         * Selects a hotbar slot. Unlike the reference mod (which waits for the server to confirm the
         * swap over the network before continuing), this sets it immediately and reports SWAPPED for
         * one tick so callers can wait a moment before acting, then READY afterwards.
         */
        public HotbarResult selectHotbar(int slot) {
            if (!getOwnsInput() || slot < 0 || slot > 8) {
                return HotbarResult.BLOCKED;
            }
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) {
                return HotbarResult.BLOCKED;
            }
            if (player.getInventory().getSelectedSlot() == slot) {
                return HotbarResult.READY;
            }
            player.getInventory().setSelectedSlot(slot);
            return HotbarResult.SWAPPED;
        }

        private void releaseInputNow() {
            dropAim();
            if (usePressed) {
                Minecraft.getInstance().options.keyUse.setDown(false);
                usePressed = false;
            }
            for (KeyMapping key : heldKeys) {
                key.setDown(false);
            }
            heldKeys.clear();
        }

        private static float wrapDegrees(float degrees) {
            float d = degrees % 360.0F;
            if (d >= 180.0F) {
                d -= 360.0F;
            } else if (d < -180.0F) {
                d += 360.0F;
            }
            return d;
        }

    }
}
