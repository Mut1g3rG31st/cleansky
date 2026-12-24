package dev.cleansky.features.dungeons.simonsays;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.render.Esp;
import dev.cleansky.render.EspColor;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.BlockUpdates;
import dev.cleansky.util.ScoreboardUtil;
import dev.cleansky.util.ServerTicks;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Floor 7 Simon Says (port of the reference mod's SimonSaysHelper + SimonSaysState): after you start
 * the device by hand, the remaining buttons are highlighted (first / second / rest colours). "Automatic
 * Simon Says" (UAYOR) looks at and presses the buttons itself, with the original's click delay
 * (120–240 ms) and the optional start-button skip.
 *
 * <p>Lamp and button changes come from {@code util/BlockUpdates}: packets like in the original for the automation, real
 * block changes for the highlight.
 * The highlight uses {@link SimonSaysSolver} (<b>not in the original</b>), which also understands a skip clicked by
 * hand; {@link SimonSaysState} stays 1:1 and only drives "Automatic Simon Says".
 */
public final class SimonSaysHelper {
    private static final BlockPos START = new BlockPos(110, 121, 91);
    private static final Vec3 START_CENTER = Vec3.atCenterOf(START);
    private static final BlockPos READY = new BlockPos(110, 123, 92);
    private static final AABB STAND_BOUNDS = new AABB(108, 120, 90, 115, 125, 95);

    private static final SimonSaysState state = new SimonSaysState();
    private static final PlayerController.Feature control =
            PlayerController.feature("SimonSaysHelper", () -> canAutomate() && state.running, 0);
    private static final SimonSaysSolver solver = new SimonSaysSolver();
    private static long ticks;

    private static ClientLevel world;
    private static BlockPos automaticClick;
    private static BlockPos aimedButton;
    private static Vec3 aimPoint;

    private SimonSaysHelper() {}

    private static boolean enabled() {
        return Config.get().simonSaysHelperEnabled || Config.get().automaticSimonSays;
    }

    private static boolean inDeviceWorld() {
        return ScoreboardUtil.inDungeon() && ScoreboardUtil.dungeonFloor() == 7;
    }

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    private static boolean canAutomate() {
        Minecraft mc = Minecraft.getInstance();
        var p = mc.player;
        return Config.get().automaticSimonSays && inDeviceWorld() && mc.gui.screen() == null && mc.isWindowActive()
                && p != null && p.isAlive() && !p.isSpectator() && !p.isUsingItem() && p.distanceToSqr(START_CENTER) <= 25.0;
    }

    public static void init() {
        ClientTickEvents.START_CLIENT_TICK.register(mc -> tick());
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide()) {
                onBlockUse(hand, hit.getBlockPos());
            }
            return InteractionResult.PASS;
        });
        BlockUpdates.register(SimonSaysHelper::onBlockUpdate);
        BlockUpdates.registerChange(SimonSaysHelper::onBlockChange);
        WorldRender.register(frame -> {
            Minecraft mc = Minecraft.getInstance();
            if (!Config.get().simonSaysHelperEnabled || solver.order.isEmpty() || !inDeviceWorld()
                    || mc.player == null || mc.player.distanceToSqr(START_CENTER) > 1600.0) {
                return;
            }
            int progress = solver.progress(now());
            for (int i = progress; i < solver.order.size(); i++) {
                SimonSaysState.Button b = solver.order.get(i);
                String hex = switch (i - progress) {
                    case 0 -> Config.get().simonSaysFirstColor;
                    case 1 -> Config.get().simonSaysSecondColor;
                    default -> Config.get().simonSaysThirdColor;
                };
                int rgb = EspColor.rgb(hex);
                AABB box = new AABB(110.875, b.y() + 0.375, b.z() + 0.3125, 111.0, b.y() + 0.625, b.z() + 0.6875);
                Esp.box(frame, box, ((rgb >> 16) & 255) / 255F, ((rgb >> 8) & 255) / 255F, (rgb & 255) / 255F,
                        0.5F, 0.0F, true, 0.0F, true);
            }
        });
    }

    private static void synchronizeWorld() {
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level) {
            stopAutomation();
            state.worldChanged();
            automaticClick = null;
            solver.worldChanged(now20());
            world = mc.level;
        }
    }

    /** For the practice arena: the original skips only once per world. */
    public static void allowSkipAgain() {
        state.worldChanged();
    }

    private static void clearAim() {
        aimedButton = null;
        aimPoint = null;
    }

    private static void stopAutomation() {
        control.cancel();
        clearAim();
    }

    private static List<String> deviceNames() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return List.of();
        }
        return mc.level.getEntitiesOfClass(ArmorStand.class, STAND_BOUNDS, s -> s.distanceToSqr(mc.player) < 36.0)
                .stream().map(s -> s.getDisplayName().getString()).toList();
    }

    private static void onBlockUse(InteractionHand hand, BlockPos pos) {
        synchronizeWorld();
        Minecraft mc = Minecraft.getInstance();
        if (!enabled() || !inDeviceWorld() || hand != InteractionHand.MAIN_HAND || mc.player == null
                || !mc.player.isAlive() || mc.player.distanceToSqr(START_CENTER) > 25.0) {
            return;
        }
        if (pos.equals(START)) {
            if (deviceNames().stream().anyMatch(n -> n.contains("Device Active"))) {
                return;
            }
            if (state.startUsed(now(), START.equals(automaticClick), Config.get().automaticSimonSays,
                    Config.get().automaticSimonSaysSkip)) {
                clearAim();
            }
        } else if (onPanel(pos, 110)) {
            SimonSaysState.Button b = new SimonSaysState.Button(pos.getY(), pos.getZ());
            solver.clicked(b, now());
            if (pos.equals(automaticClick)) {
                state.deviceUsed(b, now());
            }
        }
    }

    private static boolean onPanel(BlockPos pos, int x) {
        return pos.getX() == x && pos.getY() >= 120 && pos.getY() < 124 && pos.getZ() >= 92 && pos.getZ() < 96;
    }

    /** Server ticks on Hypixel (pings), client ticks elsewhere. */
    private static long now20() {
        return ServerTicks.available() ? ServerTicks.now() : ticks;
    }

    /** How many of the 16 panel buttons are there right now. */
    private static int buttons() {
        int n = 0;
        for (int y = 120; y < 124; y++) {
            for (int z = 92; z < 96; z++) {
                if (world.getBlockState(new BlockPos(110, y, z)).getBlock() == Blocks.STONE_BUTTON) {
                    n++;
                }
            }
        }
        return n;
    }

    /** Packets, like the original: only for the 1:1 state of "Automatic Simon Says". */
    private static void onBlockUpdate(BlockPos pos, BlockState block) {
        if (pos.getX() != 110 && pos.getX() != 111 || !enabled() || !inDeviceWorld()) {
            return;
        }
        synchronizeWorld();
        SimonSaysState.Button b = new SimonSaysState.Button(pos.getY(), pos.getZ());
        if (onPanel(pos, 111) && block.getBlock() == Blocks.SEA_LANTERN) {
            state.lamp(b);
        } else if (onPanel(pos, 110) && powered(block)) {
            state.powered(b);
        }
    }

    private static boolean powered(BlockState block) {
        return block.getBlock() == Blocks.STONE_BUTTON && block.getValue(BlockStateProperties.POWERED);
    }

    /**
     * Real changes, for the highlight. Packets won't do here: the server sends a clicked block again with every click, so
     * the start button, still pressed, looked like a new start during a skip and the order was thrown away.
     */
    private static void onBlockChange(BlockPos pos, BlockState old, BlockState block) {
        if (pos.getX() != 110 && pos.getX() != 111 || !enabled() || !inDeviceWorld()) {
            return;
        }
        synchronizeWorld();
        if (world == null) {
            return;
        }
        SimonSaysState.Button b = new SimonSaysState.Button(pos.getY(), pos.getZ());
        if (pos.equals(START)) {
            if (powered(block)) {
                solver.started(now20());
            }
        } else if (onPanel(pos, 111)) {
            if (old.getBlock() == Blocks.SEA_LANTERN && block.getBlock() == Blocks.OBSIDIAN) {
                solver.lampShown(b, now20());
            }
        } else if (onPanel(pos, 110)) {
            if (block.isAir()) {
                if (buttons() < 8) {
                    solver.buttonsGone(now20());
                }
            } else if (old.getBlock() == Blocks.STONE_BUTTON && powered(block)) {
                solver.pressed(b, now20());
            }
        }
    }

    private static void tick() {
        synchronizeWorld();
        Minecraft mc = Minecraft.getInstance();
        if (!enabled() || !inDeviceWorld() || mc.player == null || !mc.player.isAlive() || world == null) {
            stopAutomation();
            state.stop();
            solver.stop();
            return;
        }
        ticks++;
        solver.tick(buttons(), now20());
        if (!solver.order.isEmpty() && deviceNames().stream().anyMatch(n -> n.contains("Device Active"))) {
            solver.stop();
        }
        if (!state.running) {
            stopAutomation();
            return;
        }
        List<String> names = deviceNames();
        if (names.stream().anyMatch(n -> n.contains("Device Active")) || names.stream().noneMatch(n -> n.contains("Device"))) {
            stopAutomation();
            state.stop();
            return;
        }
        if (!Config.get().automaticSimonSays || !Config.get().automaticSimonSaysSkip) {
            state.cancelSkip();
        }
        long now = now();
        int delay = Math.clamp(Config.get().automaticSimonSaysDelay, 120, 240);
        boolean inputReady = world.getBlockState(READY).getBlock() == Blocks.STONE_BUTTON;
        if (inputReady && state.clickReady(now, delay)) {
            state.inputReady();
        }
        if (!canAutomate()) {
            stopAutomation();
            return;
        }
        control.capture();
        if (!control.getOwnsInput()) {
            return;
        }
        boolean skipping = state.skipClicksRemaining > 0;
        BlockPos target;
        if (skipping) {
            target = START;
        } else {
            SimonSaysState.Button next = state.nextButton();
            target = next == null ? null : new BlockPos(110, next.y(), next.z());
        }
        if (target == null) {
            clearAim();
            return;
        }
        if (!target.equals(aimedButton)) {
            ThreadLocalRandom r = ThreadLocalRandom.current();
            aimedButton = target;
            aimPoint = new Vec3(target.getX() + 0.9375, target.getY() + 0.5 + r.nextDouble(-0.1, 0.1),
                    target.getZ() + 0.5 + r.nextDouble(-0.15, 0.15));
        }
        if (!control.lookAt(aimPoint)) {
            return;
        }
        boolean due = skipping ? state.skipReady(now) : inputReady && state.clickReady(now, delay);
        if (due && world.getBlockState(target).getBlock() == Blocks.STONE_BUTTON) {
            automaticClick = target;
            if (!control.useOn(target)) {
                automaticClick = null;
            }
        }
    }
}
