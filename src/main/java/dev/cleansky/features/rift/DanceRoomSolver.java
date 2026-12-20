package dev.cleansky.features.rift;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Dance Room Solver for the Mirrorverse (port of the reference mod's DRSv2). Stand on the green glass
 * at -265/32/-108 and step onto the stone: the solver starts, looks straight down and walks the
 * square route -264.5/-107.5 -> -264.5/-105.5 -> -262.5/-105.5 -> -262.5/-107.5, one step on the first
 * beat and every odd beat. Beats are the bass note-block sounds (pitches 0.524, 1.048, 0.698, 0.889,
 * volume at least 0.9, at least 300 ms apart, the first must be 1.048). From beat 8 it sneaks on beats
 * 4n and stands on 4n+1, from beat 24 it jumps 500 ms after beats 8n and 8n+2, from beat 64 it punches
 * 800 ms after every even beat. Pitch 0.746 = completed, a burp sound = failed. Off-tile it holds a
 * movement key; on the tile but more than 0.34 off centre it taps (every 90 ms). Same chat lines and
 * "DRS Active - Beat n" text as the original; sneak (real key) pauses via the Rift Automation HUD.
 *
 * <p>Simplifications: delayed jumps/punches and the 26 ms correction taps run on the client tick
 * (50 ms steps) instead of the original's sleeping threads.
 */
public final class DanceRoomSolver {
    private static final String OWNER = "mirrorverse_dance_room";
    private static final double[] PITCHES = {0.52380955F, 1.0476191F, 0.6984127F, 0.8888889F};
    private static final double COMPLETE_PITCH = 0.74603176F;
    private static final double[][] ROUTE = {{-264.5, -107.5}, {-264.5, -105.5}, {-262.5, -105.5}, {-262.5, -107.5}};

    private enum PadState { GREEN, STONE, OTHER, OFFPAD }

    private enum MoveTap { W, S, A, D }

    private record Delayed(long dueMs, int generation, Runnable action) {}

    private static final PlayerController.Feature control = PlayerController.feature("MirrorverseDance",
            () -> DanceRoomSolver.isActive && Config.get().drSolverEnabled && !RiftAutomationHud.isPaused(OWNER), 10);
    private static int beats;
    private static boolean isActive;
    private static boolean inMirrorverse;
    private static boolean firstTime = true;
    private static boolean isCompleted;
    private static long lastBeatTime;
    private static int generation;
    private static long nextCorrectionTapAtMs;
    private static int moveTargetIndex;
    private static boolean isCenteringNow;
    private static MoveTap heldMoveKey;
    private static boolean sneakDown;
    private static boolean jumpDown;
    private static PadState lastPadState = PadState.OTHER;
    private static final List<Delayed> delayed = new ArrayList<>();

    private DanceRoomSolver() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> unloadInterrupted());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> unloadInterrupted());
        ClientTickEvents.END_CLIENT_TICK.register(DanceRoomSolver::onTick);
        dev.cleansky.gui.MovableHud.register("dance_room_solver", "Dance Room", (gw, gh) -> new int[] {gw / 2 - 60, gh / 2 + 24, 120, 10}, (ctx, delta) -> {
            if (!isActive) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            String text = "§7[§aCleanSky DRS Active - Beat " + beats + "§7]";
            int x = mc.getWindow().getGuiScaledWidth() / 2 - mc.font.width(text) / 2;
            int y = mc.getWindow().getGuiScaledHeight() / 2 + 10;
            ctx.text(mc.font, text, x, y, 0xFFFFFFFF);
            if (isCenteringNow) {
                String sub = "§7> §cCorrecting position! §7<";
                ctx.text(mc.font, sub, mc.getWindow().getGuiScaledWidth() / 2 - mc.font.width(sub) / 2, y + 10, 0xFFFFFFFF);
            }
        });
    }

    private static void chat(String msg) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) {
            p.sendSystemMessage(Component.literal(msg));
        }
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    // ---- keys -----------------------------------------------------------------------------

    private static KeyMapping keyFor(MoveTap t) {
        var o = mc().options;
        return switch (t) {
            case W -> o.keyUp;
            case S -> o.keyDown;
            case A -> o.keyLeft;
            case D -> o.keyRight;
        };
    }

    private static void releaseMovementKeys() {
        for (MoveTap t : MoveTap.values()) {
            control.setKeyDown(keyFor(t), false);
        }
        heldMoveKey = null;
    }

    private static void releaseAllKeys() {
        releaseMovementKeys();
        if (sneakDown) {
            sneakDown = false;
            control.setKeyDown(mc().options.keyShift, false);
        }
        if (jumpDown) {
            jumpDown = false;
            control.setKeyDown(mc().options.keyJump, false);
        }
    }

    private static void setHeldMovement(MoveTap direction) {
        if (heldMoveKey == direction) {
            return;
        }
        releaseMovementKeys();
        if (direction != null) {
            control.setKeyDown(keyFor(direction), true);
            heldMoveKey = direction;
        }
    }

    private static void setSneak(boolean down) {
        if (sneakDown != down) {
            sneakDown = down;
            control.setKeyDown(mc().options.keyShift, down);
        }
    }

    private static void tapCorrection(MoveTap direction) {
        KeyMapping key = keyFor(direction);
        control.setKeyDown(key, true);
        int gen = generation;
        delayed.add(new Delayed(System.currentTimeMillis() + 26L, gen, () -> {
            if (heldMoveKey != direction) {
                control.setKeyDown(key, false);
            }
        }));
    }

    // ---- state ----------------------------------------------------------------------------

    private static boolean canRunDelayed(int gen) {
        return gen == generation && isActive && !RiftAutomationHud.isPaused(OWNER) && Config.get().drSolverEnabled
                && mc().player != null && mc().level != null;
    }

    private static boolean hasLoadedState() {
        return isActive || inMirrorverse || beats != 0 || heldMoveKey != null || sneakDown || jumpDown || lastPadState != PadState.OTHER;
    }

    private static void unload(boolean resetMirrorverse, boolean resetCompletion) {
        control.cancel();
        generation++;
        delayed.clear();
        isActive = false;
        beats = 0;
        lastBeatTime = 0L;
        nextCorrectionTapAtMs = 0L;
        moveTargetIndex = 0;
        isCenteringNow = false;
        lastPadState = PadState.OTHER;
        if (resetMirrorverse) {
            inMirrorverse = false;
            firstTime = true;
        }
        if (resetCompletion) {
            isCompleted = false;
        }
        releaseAllKeys();
    }

    private static void setInactive() {
        unload(false, false);
        RiftAutomationHud.deactivate(OWNER);
    }

    private static void unloadInterrupted() {
        unload(true, true);
        RiftAutomationHud.deactivate(OWNER);
    }

    private static void setActive() {
        control.cancel();
        generation++;
        delayed.clear();
        releaseAllKeys();
        isActive = true;
        beats = 0;
        isCompleted = false;
        lastBeatTime = 0L;
        nextCorrectionTapAtMs = 0L;
        isCenteringNow = false;
        moveTargetIndex = 0;
        control.capture();
        doMove(0);
        chat("§a§lCleanSky §7» §aDance Room Solver Started! Hold still.");
    }

    private static void doMove(int beat) {
        if (beat == 0 || beat % 2 == 1) {
            moveTargetIndex = (moveTargetIndex + 1) & 3;
        }
        if (beat >= 8) {
            switch (beat % 4) {
                case 0 -> setSneak(true);
                case 1 -> setSneak(false);
                default -> { }
            }
        }
        if (beat >= 24 && (beat % 8 == 0 || beat % 8 == 2)) {
            int gen = generation;
            delayed.add(new Delayed(System.currentTimeMillis() + 500L, gen, () -> jumpPulse(gen)));
        }
        if (beat >= 64 && beat % 2 == 0) {
            int gen = generation;
            delayed.add(new Delayed(System.currentTimeMillis() + 800L, gen, () -> punch(gen)));
        }
    }

    private static void jumpPulse(int gen) {
        if (!canRunDelayed(gen) || jumpDown) {
            return;
        }
        jumpDown = true;
        control.setKeyDown(mc().options.keyJump, true);
        delayed.add(new Delayed(System.currentTimeMillis() + 100L, gen, () -> {
            control.setKeyDown(mc().options.keyJump, false);
            jumpDown = false;
        }));
    }

    private static void punch(int gen) {
        if (!canRunDelayed(gen) || !control.getOwnsInput()) {
            return;
        }
        LocalPlayer player = mc().player;
        Entity target = mc().hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;
        if (target != null && target.isAlive()) {
            control.attack(target);
        } else {
            player.resetAttackStrengthTicker();
            player.swing(InteractionHand.MAIN_HAND);
        }
    }

    private static void runDelayed() {
        long now = System.currentTimeMillis();
        List<Delayed> due = new ArrayList<>();
        delayed.removeIf(d -> {
            if (d.generation() != generation) {
                return true;
            }
            if (d.dueMs() <= now) {
                due.add(d);
                return true;
            }
            return false;
        });
        due.forEach(d -> d.action().run());
    }

    // ---- tick -----------------------------------------------------------------------------

    private static PadState currentPadState() {
        LocalPlayer p = mc().player;
        if (p == null || mc().level == null) {
            return PadState.OFFPAD;
        }
        int bx = Mth.floor(p.getX());
        int by = Mth.floor(p.getY() - 0.1);
        int bz = Mth.floor(p.getZ());
        if (bx != -265 || by != 32 || bz != -108) {
            return PadState.OFFPAD;
        }
        Block b = mc().level.getBlockState(new BlockPos(bx, by, bz)).getBlock();
        if (b == Blocks.STONE) {
            return PadState.STONE;
        }
        return b == Blocks.STAINED_GLASS.lime() || b == Blocks.STAINED_GLASS_PANE.lime()
                || b == Blocks.STAINED_GLASS.green() || b == Blocks.STAINED_GLASS_PANE.green() ? PadState.GREEN : PadState.OTHER;
    }

    private static MoveTap direction(double errorX, double errorZ) {
        return Math.abs(errorX) >= Math.abs(errorZ) ? (errorX > 0 ? MoveTap.W : MoveTap.S) : (errorZ > 0 ? MoveTap.D : MoveTap.A);
    }

    private static void applyContinuousCentering(LocalPlayer player) {
        double tx = ROUTE[moveTargetIndex][0];
        double tz = ROUTE[moveTargetIndex][1];
        double errorX = player.getX() - tx;
        double errorZ = player.getZ() - tz;
        boolean onTile = Mth.floor(player.getX()) == Mth.floor(tx) && Mth.floor(player.getZ()) == Mth.floor(tz);
        if (!onTile) {
            isCenteringNow = true;
            setHeldMovement(direction(errorX, errorZ));
            return;
        }
        setHeldMovement(null);
        if (Math.abs(errorX) <= 0.34 && Math.abs(errorZ) <= 0.34) {
            isCenteringNow = false;
        } else {
            isCenteringNow = true;
            long now = System.currentTimeMillis();
            if (now >= nextCorrectionTapAtMs) {
                tapCorrection(direction(errorX, errorZ));
                nextCorrectionTapAtMs = now + 90L;
            }
        }
    }

    private static void onTick(Minecraft client) {
        if (!Config.get().drSolverEnabled) {
            if (hasLoadedState()) {
                unloadInterrupted();
            }
            return;
        }
        LocalPlayer player = client.player;
        if (player == null || client.level == null) {
            if (hasLoadedState()) {
                unloadInterrupted();
            }
            return;
        }
        if (!client.isWindowActive() || client.gui.screen() != null) {
            control.cancel();
            releaseAllKeys();
            return;
        }
        runDelayed();
        inMirrorverse = player.distanceToSqr(-265.0, 32.0, -108.0) < 10000.0;
        if (isActive && !inMirrorverse) {
            unloadInterrupted();
            return;
        }
        if (inMirrorverse && firstTime) {
            chat("§a§lCleanSky §7» §aDance Room Solver is currently §lENABLED!");
            chat("§a§lCleanSky §7» §7To get started, head to the starting position (green stained glass) and center yourself in the middle!");
            firstTime = false;
        }
        PadState pad = currentPadState();
        if (!isActive && inMirrorverse && lastPadState == PadState.GREEN && pad == PadState.STONE) {
            setActive();
        }
        lastPadState = pad;
        if (!isActive) {
            return;
        }
        if (RiftAutomationHud.activate(OWNER, "Dance Room")) {
            control.cancel();
            releaseAllKeys();
            return;
        }
        control.capture();
        if (!control.rotateTo(90.0F, 90.0F, 40, 720.0F, 0.15F, 0.0F)) {
            releaseMovementKeys();
            return;
        }
        applyContinuousCentering(player);
        player.setSprinting(false);
    }

    /** From ClientPacketListenerMixin (read-only, client thread): beat / completion / failure sounds. */
    public static void onSoundPacket(ClientboundSoundPacket packet) {
        if (!Config.get().drSolverEnabled || RiftAutomationHud.isPaused(OWNER)) {
            return;
        }
        String id = packet.getSound().value().location().getPath();
        if (id.equals("random.burp") || id.equals("entity.player.burp")) {
            if (isActive) {
                chat("§a§lCleanSky §7» §cFailed! Try again by standing on the green glass and staying near the center.");
                setInactive();
            }
            return;
        }
        if (!id.contains("note.bass") && !id.contains("block.note_block.bass")) {
            return;
        }
        if (!inMirrorverse && !isActive) {
            return;
        }
        if (packet.getVolume() < 0.9F) {
            return;
        }
        double p = packet.getPitch();
        boolean validPitch = false;
        for (double v : PITCHES) {
            if (Math.abs(v - p) < 1.0E-4) {
                validPitch = true;
                break;
            }
        }
        if (validPitch) {
            if (!isActive) {
                return;
            }
            long now = System.currentTimeMillis();
            if (now - lastBeatTime < 300L) {
                return;
            }
            if (beats == 0 && Math.abs(p - 1.0476191F) > 0.01) {
                return;
            }
            beats++;
            lastBeatTime = now;
            doMove(beats);
        } else if (Math.abs(p - COMPLETE_PITCH) < 0.001 && !isCompleted) {
            isCompleted = true;
            chat("§a§lCleanSky §7» §aCompleted Dance Room! :)");
            setInactive();
        }
    }
}
