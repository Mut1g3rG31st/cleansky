package dev.cleansky.features.carnival;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Automatic Fruit Digging (port of the reference mod's AutomaticFruitDigging + CarnivalFruitDigRules):
 * arms when the Carnival Pirateman hands you the shovel, then digs the 7×7 sand board (-112..-106,
 * y 72, 19..25) like Minesweeper: every "MINES! There are n bombs hidden" message is a clue for the
 * block just dug; slots next to a 0-clue are safe, slots whose clue equals the hidden neighbours are
 * avoided, otherwise lowest bomb probability, then corners/edges, more hidden neighbours, the four
 * start positions; ties by x, then z. Waits 10 ticks after each dig (200 in singleplayer), skips a
 * block that doesn't break within 5 s, stops when "You earned … Carnival Tokens!" arrives or you
 * leave the board area. The current target is outlined. Pause with the Carnival HUD.
 *
 * <p>Walks with the original's 8-direction movement keys along the way found by {@link dev.cleansky.dojo.PathWalker}
 * (CleanSky's own pathfinder; the original uses its WalkingPathfinder here), straight at the target if there is none.
 */
public final class FruitDigging {
    private static final String OWNER = "carnival_automatic_fruit_digging";
    private static final Pattern BOMBS = Pattern.compile("MINES!\\s+There\\s+(?:are|is)\\s+(\\d+)\\s+bombs?\\s+hidden", Pattern.CASE_INSENSITIVE);
    private static final Set<BlockPos> START = Set.of(new BlockPos(-111, 72, 24), new BlockPos(-107, 72, 20),
            new BlockPos(-111, 72, 20), new BlockPos(-107, 72, 24));

    private enum State { WAITING, NAVIGATING, WAITING_AFTER_DIG }

    private static final LinkedHashSet<BlockPos> dug = new LinkedHashSet<>();
    private static final LinkedHashMap<BlockPos, Integer> clues = new LinkedHashMap<>();
    private static final LinkedHashSet<BlockPos> stalled = new LinkedHashSet<>();
    private static boolean boardArmed;
    private static final PlayerController.Feature control = PlayerController.feature(OWNER,
            () -> Config.get().autoCarnivalFruitDiggingEnabled && boardArmed, 10);
    private static ClientLevel observedLevel;
    private static State state = State.WAITING;
    private static BlockPos currentTarget;
    private static BlockPos pendingClueTarget;
    private static long waitUntilTick;
    private static long tickCounter;
    private static BlockPos miningTarget;
    private static long miningStartedAt;
    private static boolean attacking;
    private static String lastControlMessage;
    private static long lastControlMessageTick;

    private FruitDigging() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(FruitDigging::tick);
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> onMessage(message.getString()));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                onMessage(message.getString());
            }
        });
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> resetRuntime());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> resetRuntime());
        WorldRender.register(frame -> {
            if (Config.get().autoCarnivalFruitDiggingEnabled && boardArmed && currentTarget != null) {
                Esp.box(frame, new AABB(currentTarget), 0.2F, 1.0F, 0.2F, 0.15F, 1.0F, true);
            }
        });
    }

    // ---- rules (CarnivalFruitDigRules) ----

    private static boolean isBoardSlot(BlockPos p) {
        return p.getY() == 72 && p.getX() >= -112 && p.getX() < -105 && p.getZ() >= 19 && p.getZ() < 26;
    }

    private static List<BlockPos> allSlots() {
        List<BlockPos> out = new ArrayList<>();
        for (int x = -112; x < -105; x++) {
            for (int z = 19; z < 26; z++) {
                out.add(new BlockPos(x, 72, z));
            }
        }
        return out;
    }

    private static List<BlockPos> neighbors(BlockPos pos) {
        List<BlockPos> out = new ArrayList<>();
        for (int dx = -1; dx < 2; dx++) {
            for (int dz = -1; dz < 2; dz++) {
                if (dx != 0 || dz != 0) {
                    BlockPos n = pos.offset(dx, 0, dz);
                    if (isBoardSlot(n)) {
                        out.add(n);
                    }
                }
            }
        }
        return out;
    }

    private static int hidden(BlockPos pos) {
        int n = 0;
        for (BlockPos b : neighbors(pos)) {
            if (!dug.contains(b)) {
                n++;
            }
        }
        return n;
    }

    static int priority(BlockPos c) {
        if (!isBoardSlot(c) || dug.contains(c)) {
            return Integer.MIN_VALUE;
        }
        double probability = 0.1;
        for (BlockPos clue : neighbors(c)) {
            Integer bombs = clues.get(clue);
            if (bombs == null) {
                continue;
            }
            int hidden = hidden(clue);
            if (hidden > 0) {
                if (bombs == 0) {
                    return 2147383647;
                }
                if (bombs == hidden) {
                    return -2147483647;
                }
                probability = Math.max(probability, (double) bombs / hidden);
            }
        }
        int score = (int) ((1.0 - Math.clamp(probability, 0.0, 1.0)) * 10000.0);
        boolean xEdge = c.getX() == -112 || c.getX() == -106;
        boolean zEdge = c.getZ() == 19 || c.getZ() == 25;
        if (xEdge && zEdge) {
            score += 100;
        } else if (xEdge || zEdge) {
            score += 50;
        }
        score += hidden(c) * 10;
        if (START.contains(c)) {
            score += 1030;
        }
        return score;
    }

    private static BlockPos chooseNext() {
        BlockPos best = null;
        int bestScore = 0;
        for (BlockPos c : allSlots()) {
            if (dug.contains(c) || stalled.contains(c)) {
                continue;
            }
            int s = priority(c);
            if (best == null || compare(c, s, best, bestScore) > 0) {
                best = c;
                bestScore = s;
            }
        }
        return best;
    }

    /** compareBy(score).thenBy(start).thenByDescending(-x).thenBy(z), maximum wins (like the original). */
    private static int compare(BlockPos a, int sa, BlockPos b, int sb) {
        int r = Integer.compare(sa, sb);
        if (r == 0) {
            r = Boolean.compare(START.contains(a), START.contains(b));
        }
        if (r == 0) {
            r = Integer.compare(a.getX(), b.getX());
        }
        if (r == 0) {
            r = Integer.compare(a.getZ(), b.getZ());
        }
        return r;
    }

    // ---- chat ----

    private static void onMessage(String raw) {
        if (!Config.get().autoCarnivalFruitDiggingEnabled) {
            return;
        }
        String message = CarnivalRules.clean(raw);
        Matcher m = BOMBS.matcher(message);
        BlockPos clueTarget = pendingClueTarget != null ? pendingClueTarget : currentTarget;
        if (m.find() && clueTarget != null) {
            clues.put(clueTarget, Integer.parseInt(m.group(1)));
        }
        String control = message.equals("[NPC] Carnival Pirateman: Here's yer shovel, then.") ? "shovel"
                : message.contains("You earned") && message.contains("Carnival Tokens!") ? "tokens" : null;
        if (control == null) {
            return;
        }
        if (control.equals(lastControlMessage) && tickCounter - lastControlMessageTick < 20) {
            return;
        }
        lastControlMessage = control;
        lastControlMessageTick = tickCounter;
        if (control.equals("shovel")) {
            resetBoard();
            boardArmed = true;
            state = State.NAVIGATING;
        } else {
            resetBoard();
            state = State.WAITING;
        }
    }

    // ---- tick ----

    private static void tick(Minecraft mc) {
        tickCounter++;
        if (mc.level != observedLevel) {
            resetRuntime();
            observedLevel = mc.level;
        }
        if (!Config.get().autoCarnivalFruitDiggingEnabled) {
            resetRuntime();
            return;
        }
        LocalPlayer p = mc.player;
        if (mc.level == null || p == null || mc.gui.screen() != null || !ScoreboardUtil.inSkyblock()) {
            release();
            return;
        }
        if (boardArmed && CarnivalAutomationHud.activate(OWNER, "Fruit Digging")) {
            release();
            return;
        }
        if (!boardArmed) {
            CarnivalAutomationHud.deactivate(OWNER);
        }
        switch (state) {
            case WAITING -> {
                release();
                if (boardArmed) {
                    state = State.NAVIGATING;
                }
            }
            case NAVIGATING -> {
                if (!withinBoardArea(p)) {
                    resetBoard();
                    return;
                }
                control.capture();
                int shovel = CarnivalRules.hotbarSlotContaining(p, "carnival shovel");
                if (shovel < 0) {
                    release();
                    return;
                }
                if (p.getInventory().getSelectedSlot() != shovel) {
                    control.selectHotbar(shovel);
                }
                if (!CarnivalRules.clean(p.getInventory().getSelectedItem().getHoverName().getString()).equals("Carnival Shovel")) {
                    return;
                }
                navigate(mc, mc.level, p);
            }
            case WAITING_AFTER_DIG -> {
                release();
                if (tickCounter >= waitUntilTick) {
                    currentTarget = null;
                    pendingClueTarget = null;
                    state = State.NAVIGATING;
                }
            }
        }
    }

    private static final dev.cleansky.dojo.PathWalker walker = new dev.cleansky.dojo.PathWalker();

    private static void navigate(Minecraft mc, ClientLevel level, LocalPlayer p) {
        if (currentTarget == null) {
            currentTarget = chooseNext();
        }
        BlockPos target = currentTarget;
        if (target == null) {
            release();
            boardArmed = false;
            state = State.WAITING;
            CarnivalAutomationHud.deactivate(OWNER);
            return;
        }
        if (!level.getBlockState(target).is(Blocks.SAND)) {
            release();
            dug.add(target);
            pendingClueTarget = target;
            waitUntilTick = tickCounter + (mc.hasSingleplayerServer() ? 200 : 10);
            state = State.WAITING_AFTER_DIG;
            return;
        }
        Vec3 aim = new Vec3(target.getX() + 0.5, target.getY() + 0.95, target.getZ() + 0.5);
        float[] yp = CarnivalRules.yawPitch(aim, p.getEyePosition());
        control.rotateTo(yp[0], yp[1], 100, 240.0F, 0.35F, 0.0F);
        if (Math.hypot(p.getX() - aim.x, p.getZ() - aim.z) > 1.05) {
            var step = walker.steer(new Vec3(aim.x, target.getY() + 1.0, aim.z), 1.05, dev.cleansky.dojo.PathFinder.Options.NORMAL);
            switch (step.status()) {
                case MOVING -> moveToward(mc, p, step.aim());
                case FAILED -> moveToward(mc, p, aim);
                default -> stopMovement(mc);
            }
            control.setKeyDown(mc.options.keyJump, step.jump());
        } else {
            stopMovement(mc);
        }
        boolean reach = p.getEyePosition().distanceToSqr(Vec3.atCenterOf(target)) <= 20.25;
        if (CarnivalRules.settled(p, yp[0], yp[1], 1.5F) && reach && mc.hitResult instanceof BlockHitResult hit
                && hit.getBlockPos().equals(target)) {
            long now = System.nanoTime();
            if (target.equals(miningTarget) && miningStartedAt > 0 && now - miningStartedAt >= 5_000_000_000L) {
                stopMining(mc);
                stalled.add(target);
                currentTarget = null;
                pendingClueTarget = null;
                return;
            }
            if (!target.equals(miningTarget)) {
                miningTarget = target;
                miningStartedAt = now;
            }
            control.setKeyDown(mc.options.keyAttack, true);
            attacking = true;
        } else {
            stopMining(mc);
        }
    }

    /** movementKeysToward: one of 8 directions relative to the view. */
    private static void moveToward(Minecraft mc, LocalPlayer p, Vec3 target) {
        double dx = target.x - p.getX();
        double dz = target.z - p.getZ();
        double yaw = Math.toRadians(p.getYRot());
        double fwd = dx * -Math.sin(yaw) + dz * Math.cos(yaw);
        double side = dx * Math.cos(yaw) + dz * Math.sin(yaw);
        int sector = (int) Math.floor(Math.atan2(side, fwd) / (Math.PI / 4) + 0.5);
        boolean f = sector == -1 || sector == 0 || sector == 1;
        boolean b = sector == -4 || sector == 4 || sector == -3 || sector == 3;
        boolean l = sector == 1 || sector == 2 || sector == 3;
        boolean r = sector == -1 || sector == -2 || sector == -3;
        control.setKeyDown(mc.options.keyUp, f);
        control.setKeyDown(mc.options.keyDown, b);
        control.setKeyDown(mc.options.keyLeft, l);
        control.setKeyDown(mc.options.keyRight, r);
    }

    private static void stopMovement(Minecraft mc) {
        control.setKeyDown(mc.options.keyUp, false);
        control.setKeyDown(mc.options.keyDown, false);
        control.setKeyDown(mc.options.keyLeft, false);
        control.setKeyDown(mc.options.keyRight, false);
        control.setKeyDown(mc.options.keyJump, false);
    }

    private static void stopMining(Minecraft mc) {
        if (attacking) {
            control.setKeyDown(mc.options.keyAttack, false);
            attacking = false;
        }
    }

    private static boolean withinBoardArea(LocalPlayer p) {
        return p.getX() >= -115 && p.getX() <= -103 && p.getY() >= 70 && p.getY() <= 77 && p.getZ() >= 17 && p.getZ() <= 33;
    }

    private static void release() {
        Minecraft mc = Minecraft.getInstance();
        stopMovement(mc);
        stopMining(mc);
        miningTarget = null;
        miningStartedAt = 0;
        control.clearAim();
        control.cancel();
    }

    private static void resetBoard() {
        release();
        dug.clear();
        clues.clear();
        stalled.clear();
        currentTarget = null;
        pendingClueTarget = null;
        waitUntilTick = 0;
        boardArmed = false;
        CarnivalAutomationHud.deactivate(OWNER);
    }

    private static void resetRuntime() {
        resetBoard();
        state = State.WAITING;
        observedLevel = null;
    }
}
