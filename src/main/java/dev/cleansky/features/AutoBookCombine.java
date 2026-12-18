package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.ThemedButton;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Adds an "Auto Combine" button to Hypixel's book-combining menu (titled plain "Anvil", not the
 * vanilla 3-slot anvil - a custom 54-slot GUI). Modeled on the reference mod's AutoBookCombine /
 * AutoBookCombineRules / BookCandidate: same menu title, same output slot (22), same pairing rule
 * (two books with the same single enchantment and level, skipping already-maxed level 5 or 10 books,
 * lowest slot numbers first), same click sequence and timings. All plain Hypixel menu/NBT data, with
 * nothing to do with the stealer code.
 *
 * Click sequence per pair: shift-click book 1, shift-click book 2 (both into the anvil), then click
 * the output slot (22) twice - that second click is odd but matches the reference mod exactly, so
 * it's kept as-is rather than "simplified" into something unconfirmed.
 */
public final class AutoBookCombine {
    private static final String MENU_TITLE = "Anvil";
    private static final int PLAYER_INVENTORY_START = 54;
    private static final int OUTPUT_SLOT = 22;

    private record BookCandidate(int slot, String enchantment, int level) {}

    private record ClickAction(int slot, ContainerInput clickType, long waitAfterMs) {}

    private static boolean active;
    private static long nextActionAt;
    private static final Deque<ClickAction> actions = new ArrayDeque<>();
    private static ThemedButton button;

    private AutoBookCombine() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register(AutoBookCombine::onScreenInit);
        ClientTickEvents.END_CLIENT_TICK.register(AutoBookCombine::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> reset());
    }

    private static void onScreenInit(Minecraft mc, Screen screen, int width, int height) {
        if (!Config.get().autoBookCombine || !(screen instanceof AbstractContainerScreen<?> container)
                || !isValidScreen(container)) {
            return;
        }
        ThemedButton widget = ThemedButton.of(screen.width / 2 - 86, 20, 172, 20, label(), btn -> toggle(container));
        widget.risky();
        button = widget;
        Screens.getWidgets(screen).add(widget);
    }

    private static boolean isValidScreen(AbstractContainerScreen<?> screen) {
        return MENU_TITLE.equals(screen.getTitle().getString());
    }

    private static void toggle(AbstractContainerScreen<?> screen) {
        if (active) {
            stop("\u00a7cStopped Book Combining!");
        } else if (isValidScreen(screen)) {
            active = true;
            actions.clear();
            nextActionAt = 0L;
            updateButton();
            notify("\u00a7aStarting Book Combining!");
        }
    }

    private static void finish() {
        reset();
        notify("\u00a7aFinished Book Combining!");
    }

    private static void stop(String message) {
        reset();
        notify(message);
    }

    private static void reset() {
        active = false;
        actions.clear();
        nextActionAt = 0L;
        updateButton();
    }

    private static void updateButton() {
        if (button != null) {
            button.setMessage(Component.literal(label()));
        }
    }

    private static String label() {
        return active ? "\u00a7cStop Auto Combine" : "Auto Combine";
    }

    private static void notify(String message) {
        if (Config.get().autoBookCombineMessages) {
            Chat.info(message);
        }
    }

    private static void tick(Minecraft mc) {
        if (!active) {
            return;
        }
        Screen screen = mc.gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?> container) || !isValidScreen(container)) {
            stop("\u00a7cStopped Book Combining!");
            return;
        }
        if (mc.player == null || mc.gameMode == null) {
            reset();
            return;
        }
        long now = System.currentTimeMillis();
        if (now < nextActionAt) {
            return;
        }

        AbstractContainerMenu menu = container.getMenu();
        if (actions.isEmpty()) {
            BookCandidate[] pair = nextPair(scanBooks(menu));
            if (pair == null) {
                finish();
                return;
            }
            long extra = Math.max(0, Math.min(200, Config.get().autoBookCombineDelayMs));
            actions.add(new ClickAction(pair[0].slot(), ContainerInput.QUICK_MOVE, 200L + extra));
            actions.add(new ClickAction(pair[1].slot(), ContainerInput.QUICK_MOVE, 200L + extra));
            actions.add(new ClickAction(OUTPUT_SLOT, ContainerInput.PICKUP, 500L + extra));
            actions.add(new ClickAction(OUTPUT_SLOT, ContainerInput.PICKUP, 500L + extra));
        }

        ClickAction action = actions.peekFirst();
        if (action.slot() >= menu.slots.size()) {
            stop("\u00a7cStopped Book Combining!");
            return;
        }
        mc.gameMode.handleContainerInput(menu.containerId, action.slot(), 0, action.clickType(), mc.player);
        actions.removeFirst();
        nextActionAt = now + action.waitAfterMs();
    }

    /** Only the player's inventory (slots 54+), only single-enchantment books. */
    private static List<BookCandidate> scanBooks(AbstractContainerMenu menu) {
        List<BookCandidate> result = new ArrayList<>();
        for (int i = PLAYER_INVENTORY_START; i < menu.slots.size(); i++) {
            BookCandidate candidate = toCandidate(menu.slots.get(i));
            if (candidate != null) {
                result.add(candidate);
            }
        }
        return result;
    }

    private static BookCandidate toCandidate(Slot slot) {
        ItemStack stack = slot.getItem();
        if (!stack.is(Items.ENCHANTED_BOOK)) {
            return null;
        }
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) {
            return null;
        }
        CompoundTag root = customData.copyTag();
        CompoundTag enchantments = root.getCompoundOrEmpty("ExtraAttributes").getCompoundOrEmpty("enchantments");
        if (enchantments.keySet().isEmpty()) {
            enchantments = root.getCompoundOrEmpty("enchantments");
        }
        Set<String> keys = enchantments.keySet();
        if (keys.size() != 1) {
            return null;
        }
        String enchantment = keys.iterator().next();
        int level = enchantments.getIntOr(enchantment, 0);
        if (level <= 0) {
            return null;
        }
        return new BookCandidate(slot.index, enchantment, level);
    }

    /** First same-enchantment-and-level pair (lowest slots first), skipping maxed (5 or 10) books. */
    private static BookCandidate[] nextPair(List<BookCandidate> candidates) {
        List<BookCandidate> sorted = new ArrayList<>();
        for (BookCandidate c : candidates) {
            if (c.level() != 5 && c.level() != 10) {
                sorted.add(c);
            }
        }
        sorted.sort(Comparator.comparingInt(BookCandidate::slot));

        // Group by "enchantment#level". A LinkedHashMap would do, but since every group is fully
        // built before we look at any of them, plain grouping is enough here.
        Map<String, List<BookCandidate>> grouped = new LinkedHashMap<>();
        for (BookCandidate c : sorted) {
            grouped.computeIfAbsent(c.enchantment() + "#" + c.level(), k -> new ArrayList<>()).add(c);
        }
        // Walking `sorted` again (not grouped.values()) means the first candidate, in slot order,
        // whose group ends up with >=2 members decides the winning group - matching the reference
        // mod's "first group to reach size 2, by creation order" behavior.
        for (BookCandidate c : sorted) {
            List<BookCandidate> group = grouped.get(c.enchantment() + "#" + c.level());
            if (group != null && group.size() >= 2) {
                return new BookCandidate[] {group.get(0), group.get(1)};
            }
        }
        return null;
    }
}
