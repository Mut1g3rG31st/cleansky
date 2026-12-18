package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Auto Melody: plays the Harp ("Harp -" menus). Port of the reference mod's Melody: when the server
 * puts a wool block into a lane of the bottom row (slots 27..35), the note button below it (slot +9)
 * is clicked after the configured delay (0..500 ms, default 150); if the lane above still holds wool,
 * a second click follows delay + 100 ms later. Per-slot debounce delay + 80 ms, duplicate clicks
 * within 80 ms are dropped. Shows "Auto Melody!" and the server TPS (from time packets, refreshed every
 * 5 ticks) above the menu, plus a chat line with the detected song.
 *
 * <p>Simplifications: the original reads the menu position via reflection; CleanSky computes it the
 * way vanilla does for chest menus. A click counts as done at once (the original's input controller
 * waits for a network confirmation).
 */
public final class Melody {
    private record PrimaryClick(long dueMs, int laneSlot, int targetSlot, AbstractContainerMenu menu) {}

    private record SecondaryClick(long dueMs, int targetSlot, AbstractContainerMenu menu) {}

    private static final PlayerController.Feature control =
            PlayerController.feature("Melody", () -> Config.get().enableAutoMelody && Melody.inHarp, 0);
    private static boolean inHarp;
    private static boolean wasInHarp;
    private static AbstractContainerScreen<?> harpScreen;
    private static long tpsPreviousTime;
    private static long tpsPreviousGameTime = Long.MIN_VALUE;
    private static Float averageTps;
    private static Float displayedTps;
    private static int displayedTpsTicker;
    private static final List<PrimaryClick> primaryQueue = new ArrayList<>();
    private static final List<SecondaryClick> secondaryQueue = new ArrayList<>();
    private static final Map<Integer, Long> slotDebounceUntil = new HashMap<>();

    private Melody() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            updateHarpContext(mc);
            updateDisplayedTps();
            processPrimaryQueue();
            processSecondaryQueue();
        });
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> container) {
                ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> renderHarpTooltip(g, container));
            }
        });
    }

    /** From ClientPacketListenerMixin (read-only): server set a slot in an open container. */
    public static void onSlotPacket(ClientboundContainerSetSlotPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            return;
        }
        updateHarpContext(mc);
        if (!Config.get().enableAutoMelody || !inHarp || harpScreen == null) {
            return;
        }
        AbstractContainerMenu menu = harpScreen.getMenu();
        if (mc.gui.screen() != harpScreen || mc.player == null || mc.player.containerMenu != menu
                || menu.containerId != packet.getContainerId() || !isWool(packet.getItem())) {
            return;
        }
        control.capture();
        int slot = packet.getSlot();
        if (slot < 27 || slot >= 36) {
            return;
        }
        long delay = Math.max(Config.get().melodyClickDelayMs, 0);
        long now = System.currentTimeMillis();
        int target = slot + 9;
        if (now < slotDebounceUntil.getOrDefault(target, 0L)) {
            return;
        }
        slotDebounceUntil.put(target, now + delay + 80L);
        for (PrimaryClick c : primaryQueue) {
            if (c.targetSlot() == target && Math.abs(c.dueMs() - (now + delay)) <= 80L) {
                return;
            }
        }
        primaryQueue.add(new PrimaryClick(now + delay, slot, target, menu));
        primaryQueue.sort(Comparator.comparingLong(PrimaryClick::dueMs));
    }

    /** From ClientPacketListenerMixin (read-only): estimates server TPS from game-time updates. */
    public static void onSetTimePacket(ClientboundSetTimePacket packet) {
        long now = System.currentTimeMillis();
        long gameTime = packet.gameTime();
        if (tpsPreviousTime != 0L && tpsPreviousGameTime != Long.MIN_VALUE) {
            long ms = now - tpsPreviousTime;
            long ticks = gameTime - tpsPreviousGameTime;
            if (ms > 0 && ticks > 0 && ticks <= 200) {
                averageTps = Math.clamp(ticks * 1000.0F / ms, 0.0F, 20.0F);
            }
        }
        tpsPreviousTime = now;
        tpsPreviousGameTime = gameTime;
    }

    private static void processPrimaryQueue() {
        if (!Config.get().enableAutoMelody || !inHarp || primaryQueue.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        slotDebounceUntil.entrySet().removeIf(e -> e.getValue() <= now);
        PrimaryClick click = primaryQueue.get(0);
        if (click.dueMs() > now) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        AbstractContainerMenu menu = mc.player.containerMenu;
        if (click.targetSlot() >= menu.slots.size()) {
            return;
        }
        if (menu != click.menu() || !click(menu, click.targetSlot())) {
            clearRuntimeState();
            return;
        }
        primaryQueue.remove(0);
        int upper = click.laneSlot() - 9;
        if (upper >= 0 && upper < menu.slots.size() && isWool(menu.slots.get(upper).getItem())) {
            long stacked = Math.max(Config.get().melodyClickDelayMs, 0) + 100L;
            secondaryQueue.add(new SecondaryClick(System.currentTimeMillis() + stacked, click.targetSlot(), click.menu()));
            secondaryQueue.sort(Comparator.comparingLong(SecondaryClick::dueMs));
        }
    }

    private static void processSecondaryQueue() {
        if (!Config.get().enableAutoMelody || !inHarp || secondaryQueue.isEmpty()) {
            return;
        }
        SecondaryClick click = secondaryQueue.get(0);
        if (click.dueMs() > System.currentTimeMillis()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        AbstractContainerMenu menu = mc.player.containerMenu;
        if (click.targetSlot() >= menu.slots.size()) {
            return;
        }
        if (menu != click.menu() || !click(menu, click.targetSlot())) {
            clearRuntimeState();
            return;
        }
        secondaryQueue.remove(0);
    }

    private static boolean click(AbstractContainerMenu menu, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null || mc.player.containerMenu != menu || !control.getOwnsInput()) {
            return false;
        }
        mc.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.PICKUP, mc.player);
        return true;
    }

    private static void updateHarpContext(Minecraft mc) {
        Screen s = mc.gui.screen();
        AbstractContainerScreen<?> screen = s instanceof AbstractContainerScreen<?> c ? c : null;
        boolean isHarp = Config.get().enableAutoMelody && screen != null && isHarpScreen(screen);
        if (isHarp && screen != harpScreen) {
            clearRuntimeState();
            harpScreen = screen;
            inHarp = true;
            String song = screen.getTitle().getString();
            song = (song.startsWith("Harp -") ? song.substring(6) : song).trim();
            String text = !song.isEmpty() ? "§b[CleanSky] §dDetected song: §l" + song + "§d, starting now!"
                    : "§b[CleanSky] §dDetected Harp, starting now!";
            if (mc.player != null) {
                mc.player.sendSystemMessage(Component.literal(text));
            }
        } else if (!isHarp && wasInHarp) {
            clearRuntimeState();
        }
        wasInHarp = isHarp;
        inHarp = isHarp;
        if (!isHarp) {
            harpScreen = null;
        }
    }

    private static boolean isHarpScreen(AbstractContainerScreen<?> screen) {
        return screen.getTitle().getString().startsWith("Harp -");
    }

    private static void clearRuntimeState() {
        control.cancel();
        primaryQueue.clear();
        secondaryQueue.clear();
        slotDebounceUntil.clear();
        inHarp = false;
        wasInHarp = false;
        harpScreen = null;
    }

    private static boolean isWool(ItemStack stack) {
        return stack.getItem() instanceof BlockItem b && b.getBlock().defaultBlockState().is(BlockTags.WOOL);
    }

    // ---- TPS display ---------------------------------------------------------------------

    private static void updateDisplayedTps() {
        if (++displayedTpsTicker >= 5) {
            displayedTpsTicker = 0;
            displayedTps = averageTps;
        }
    }

    public static String coloredTpsValue() {
        Float tps = displayedTps;
        if (tps == null) {
            return "§7...";
        }
        String color = tps >= 17.0F ? "§a" : tps >= 14.0F ? "§e" : "§c";
        return color + String.format(Locale.US, "%.1f", Math.clamp(tps, 0.0F, 20.0F));
    }

    private static void renderHarpTooltip(net.minecraft.client.gui.GuiGraphicsExtractor g, AbstractContainerScreen<?> screen) {
        if (!Config.get().enableAutoMelody || !inHarp || !isHarpScreen(screen)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int rows = screen.getMenu() instanceof ChestMenu chest ? chest.getRowCount() : 3;
        int imageHeight = 114 + rows * 18;
        int guiTop = (screen.height - imageHeight) / 2;
        int centerX = screen.width / 2;
        int y = Math.max(guiTop - 132, 8);
        for (String line : List.of("§b[CleanSky]§f: §dAuto Melody!", "§7§lTPS: " + coloredTpsValue(), "§7§o(Higher is better!)")) {
            Component text = Component.literal(line);
            g.text(mc.font, text, centerX - mc.font.width(text) / 2, y, -1);
            y += mc.font.lineHeight + 2;
        }
    }
}
