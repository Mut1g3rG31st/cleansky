package dev.cleansky.features.dungeons.simonsays;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.render.Esp;
import dev.cleansky.render.EspColor;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.ScoreboardUtil;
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
 * <p>Simplification: lamp (sea lantern) and pressed-button changes are detected by checking the 4x4
 * panel every tick instead of hooking block-update packets.
 */
public final class SimonSaysHelper {
    private static final BlockPos START = new BlockPos(110, 121, 91);
    private static final Vec3 START_CENTER = Vec3.atCenterOf(START);
    private static final BlockPos READY = new BlockPos(110, 123, 92);
    private static final AABB STAND_BOUNDS = new AABB(108, 120, 90, 115, 125, 95);

    private static final SimonSaysState state = new SimonSaysState();
    private static final PlayerController.Feature control =
            PlayerController.feature("SimonSaysHelper", () -> canAutomate() && state.running, 0);
    private static final boolean[] lampWas = new boolean[16];
    private static final boolean[] poweredWas = new boolean[16];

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
        WorldRender.register(frame -> {
            Minecraft mc = Minecraft.getInstance();
            if (!Config.get().simonSaysHelperEnabled || !state.running || !inDeviceWorld()
                    || mc.player == null || mc.player.distanceToSqr(START_CENTER) > 1600.0) {
                return;
            }
            for (int i = state.progress; i < state.sequence.size(); i++) {
                SimonSaysState.Button b = state.sequence.get(i);
                String hex = switch (i - state.progress) {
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
            java.util.Arrays.fill(lampWas, false);
            java.util.Arrays.fill(poweredWas, false);
            world = mc.level;
        }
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
        } else if (pos.getX() == 110 && pos.equals(automaticClick)) {
            state.deviceUsed(new SimonSaysState.Button(pos.getY(), pos.getZ()), now());
        }
    }

    /** Edge detection on the 4x4 panel, standing in for the original's block-update hook. */
    private static void scanPanel() {
        int i = 0;
        for (int y = 120; y < 124; y++) {
            for (int z = 92; z < 96; z++, i++) {
                SimonSaysState.Button button = new SimonSaysState.Button(y, z);
                boolean lamp = world.getBlockState(new BlockPos(111, y, z)).getBlock() == Blocks.SEA_LANTERN;
                BlockState b = world.getBlockState(new BlockPos(110, y, z));
                boolean powered = b.getBlock() == Blocks.STONE_BUTTON && b.getValue(BlockStateProperties.POWERED);
                if (lamp && !lampWas[i]) {
                    state.lamp(button);
                }
                if (powered && !poweredWas[i]) {
                    state.powered(button);
                }
                lampWas[i] = lamp;
                poweredWas[i] = powered;
            }
        }
    }

    private static void tick() {
        synchronizeWorld();
        Minecraft mc = Minecraft.getInstance();
        if (!enabled() || !inDeviceWorld() || mc.player == null || !mc.player.isAlive() || world == null) {
            stopAutomation();
            state.stop();
            return;
        }
        scanPanel();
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
