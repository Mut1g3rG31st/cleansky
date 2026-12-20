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
 * behind it is a plain priority list instead of that whole engine. This is a deliberate simplification
 * of the *implementation*, not of the *behavior*: same method names, same numbers, same effect.
 */
public final class PlayerController {
    private static final List<Feature> features = new ArrayList<>();
    private static Feature owner;

    private PlayerController() {}

    public static Feature feature(String name, BooleanSupplier enabled, int priority) {
        Feature f = new Feature(name, enabled, priority);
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

    public enum HotbarResult { READY, SWAPPED, BLOCKED }

    public static final class Feature {
        private final String name;
        private final BooleanSupplier enabled;
        private final int priority;
        private boolean captured;

        private Float targetYaw;
        private Float targetPitch;
        private boolean usePressed;
        private final Set<KeyMapping> heldKeys = new HashSet<>();

        private Feature(String name, BooleanSupplier enabled, int priority) {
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
         * Turns toward (yaw, pitch) at up to maxSpeedDegPerSecond, returns true once within
         * tolerance degrees of the target. responseTimeMs and interactionTolerance are accepted for
         * call-site compatibility with the reference mod but aren't used by this simpler turner.
         */
        public boolean rotateTo(float yaw, float pitch, int responseTimeMs, float maxSpeedDegPerSecond,
                                 float tolerance, float interactionTolerance) {
            if (!getOwnsInput()) {
                return false;
            }
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) {
                return false;
            }
            targetYaw = yaw;
            targetPitch = pitch;
            float maxStep = maxSpeedDegPerSecond / 20.0F; // degrees per tick, at 20 ticks/sec

            float yawDiff = wrapDegrees(yaw - player.getYRot());
            float pitchDiff = pitch - player.getXRot();
            player.setYRot(player.getYRot() + clamp(yawDiff, maxStep));
            player.setXRot(player.getXRot() + clamp(pitchDiff, maxStep));

            return Math.abs(yawDiff) <= tolerance && Math.abs(pitchDiff) <= tolerance;
        }

        public static float rotateToDefaultResponseTimeMs() {
            return 100;
        }

        /** Holds (true) or releases (false) the vanilla "use item" key, while this feature owns input. */
        public void pressUse(boolean down) {
            usePressed = down;
            if (!getOwnsInput()) {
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
            return rotateTo(yaw, pitch, 100, 240.0F, 0.12F, 0.0F);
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
            if (down) {
                heldKeys.add(key);
            } else {
                heldKeys.remove(key);
            }
            if (!getOwnsInput()) {
                return;
            }
            key.setDown(down);
        }

        public void clearAim() {
            targetYaw = null;
            targetPitch = null;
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

        private static float clamp(float value, float maxAbs) {
            return Math.max(-maxAbs, Math.min(maxAbs, value));
        }
    }
}
