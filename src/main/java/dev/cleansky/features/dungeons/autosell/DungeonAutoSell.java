package dev.cleansky.features.dungeons.autosell;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.ThemedButton;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Auto Sell (Dungeons), port of the reference mod's AutoSell + AutoSellRules + AutoSellRun: in the
 * "Trades" or "Booster Cookie" menu, a start/stop button shift-clicks matching inventory items one by
 * one (6 ticks apart, each waiting for the server's slot change, stop after 40 ticks without
 * confirmation). Same default item list and ID rules as the original; "/cs autosell" opens /trades and
 * starts immediately, closing the menu when done.
 *
 * <p>Simplifications: a button above the menu instead of the original's clock in the menu (needs no
 * item-render mixin); the original's item manager screen is replaced by two text settings - extra item
 * name prefixes and default entries to switch off (comma separated).
 */
public final class DungeonAutoSell {
    private static final Pattern FORMATTING = Pattern.compile("(?i)§[0-9A-FK-OR]");
    static final List<String> DEFAULTS = List.of("enchanted ice", "superboom tnt", "rotten", "skeleton master",
            "skeleton grunt", "cutlass", "skeleton lord", "skeleton soldier", "zombie soldier", "zombie knight",
            "zombie commander", "zombie lord", "skeletor", "super heavy", "heavy", "sniper helmet", "dreadlord",
            "earth shard", "zombie commander whip", "machine gun", "sniper bow", "soulstealer bow", "silent death",
            "training weight", "beating heart", "premium flesh", "mimic fragment", "enchanted rotten flesh", "sign",
            "enchanted bone", "defuse kit", "optical lens", "tripwire hook", "button", "carpet", "lever",
            "diamond atom", "healing viii splash potion", "healing 8 splash potion", "candycomb", "conjuring",
            "bouncy", "crypt bow", "hunk of ice", "hunk of blue ice", "dungeon lore paper", "vitamin death");
    private static final Set<String> ARMOR = Set.of("zombie knight", "zombie soldier", "bouncy", "skeleton master",
            "skeleton soldier", "rotten", "super heavy", "skeleton lord", "skeletor", "zombie commander",
            "skeleton grunt", "heavy", "zombie lord");
    private static final Map<String, Set<String>> EXACT_IDS = Map.ofEntries(
            Map.entry("earth shard", Set.of("EARTH_SHARD")), Map.entry("crypt bow", Set.of("CRYPT_BOW")),
            Map.entry("machine gun", Set.of("MACHINE_GUN_BOW")), Map.entry("cutlass", Set.of("ZOMBIE_SOLDIER_CUTLASS")),
            Map.entry("silent death", Set.of("SILENT_DEATH")), Map.entry("dreadlord", Set.of("CRYPT_DREADLORD_SWORD")),
            Map.entry("zombie knight", Set.of("ZOMBIE_KNIGHT_SWORD")),
            Map.entry("zombie commander whip", Set.of("ZOMBIE_COMMANDER_WHIP")),
            Map.entry("conjuring", Set.of("CONJURING", "CONJURING_SWORD")), Map.entry("sniper helmet", Set.of("SNIPER_HELMET")),
            Map.entry("premium flesh", Set.of("PREMIUM_FLESH")), Map.entry("optical lens", Set.of("OPTICAL_LENS")),
            Map.entry("tripwire hook", Set.of("TRIPWIRE_HOOK")), Map.entry("button", Set.of("STONE_BUTTON")),
            Map.entry("dungeon lore paper", Set.of("DUNGEON_LORE_PAPER")), Map.entry("defuse kit", Set.of("DEFUSE_KIT")),
            Map.entry("beating heart", Set.of("BEATING_HEART")), Map.entry("training weight", Set.of("TRAINING_WEIGHTS")),
            Map.entry("hunk of ice", Set.of("ICE_HUNK")), Map.entry("hunk of blue ice", Set.of("BLUE_ICE_HUNK")),
            Map.entry("lever", Set.of("LEVER")), Map.entry("sign", Set.of("SIGN")), Map.entry("vitamin death", Set.of("VITAMIN_DEATH")));

    private static AbstractContainerScreen<?> screen;
    private static ThemedButton button;
    private static boolean active;
    private static boolean commandOwned;
    private static Integer pendingSlot;
    private static ItemStack pendingStack = ItemStack.EMPTY;
    private static long sentTick;
    private static long nextTick;
    private static long tick;
    private static long commandUntil = -1;

    private DungeonAutoSell() {}

    static String plain(String s) {
        return FORMATTING.matcher(s).replaceAll("");
    }

    private static boolean isMenu(Screen s) {
        if (!(s instanceof AbstractContainerScreen<?> c) || !(c.getMenu() instanceof ChestMenu chest) || chest.getRowCount() != 6) {
            return false;
        }
        String t = plain(s.getTitle().getString());
        return t.equals("Trades") || t.equals("Booster Cookie");
    }

    private static List<String> csv(String s) {
        List<String> out = new ArrayList<>();
        for (String p : s.split(",")) {
            if (!p.isBlank()) {
                out.add(p.trim().toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    static String skyblockId(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return "";
        }
        CompoundTag tag = data.copyTag();
        String id = tag.getStringOr("id", "");
        return id.isEmpty() ? tag.getCompoundOrEmpty("ExtraAttributes").getStringOr("id", "") : id;
    }

    private static boolean defaultMatches(String key, String clean, String id) {
        if (!id.isEmpty() && (EXACT_IDS.containsKey(key) || ARMOR.contains(key))) {
            if (EXACT_IDS.getOrDefault(key, Set.of()).contains(id)) {
                return true;
            }
            if (ARMOR.contains(key)) {
                String base = key.toUpperCase(Locale.ROOT).replace(' ', '_');
                for (String part : new String[] {"HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS"}) {
                    if (id.equals(base + "_" + part)) {
                        return true;
                    }
                }
            }
            return false;
        }
        return clean.toLowerCase(Locale.ROOT).contains(key);
    }

    /** AutoSellRules.matches. */
    static boolean matches(String name, String skyblockId) {
        String clean = plain(name);
        String id = skyblockId.toUpperCase(Locale.ROOT);
        if (clean.isEmpty() || clean.toLowerCase(Locale.ROOT).contains("skeleton master chestplate")
                || id.equals("SKELETON_MASTER_CHESTPLATE")) {
            return false;
        }
        List<String> disabled = csv(Config.get().autoSellDisabledDefaults);
        for (String key : DEFAULTS) {
            if (!disabled.contains(key) && defaultMatches(key, clean, id)) {
                return true;
            }
        }
        String lower = clean.toLowerCase(Locale.ROOT);
        for (String extra : csv(Config.get().autoSellExtraItems)) {
            if (lower.startsWith(extra)) {
                return true;
            }
        }
        return false;
    }

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, s, w, h) -> {
            if (!Config.get().autoSellEnabled || !isMenu(s)) {
                return;
            }
            AbstractContainerScreen<?> c = (AbstractContainerScreen<?>) s;
            if (screen != c) {
                stopQuietly();
                screen = c;
            }
            ThemedButton b = ThemedButton.of(s.width / 2 - 60, 4, 120, 20, label(), btn -> toggle());
            b.risky();
            button = b;
            Screens.getWidgets(s).add(b);
            if (commandUntil >= tick && plain(s.getTitle().getString()).equals("Trades")) {
                commandUntil = -1;
                start(true);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(DungeonAutoSell::update);
    }

    /** "/cs autosell": opens Trades and starts selling once it is open. */
    public static void startFromCommand() {
        Minecraft mc = Minecraft.getInstance();
        if (!Config.get().autoSellEnabled) {
            message("Enable Auto Sell in the CleanSky settings first.");
            return;
        }
        if (active) {
            message("Already starting or selling.");
            return;
        }
        if (mc.getConnection() == null) {
            return;
        }
        commandUntil = tick + 100;
        mc.getConnection().sendCommand("trades");
    }

    private static String label() {
        return active ? "§cStop Auto Sell" : "Auto Sell";
    }

    private static void message(String text) {
        Chat.info("§aAuto Sell: §7" + text);
    }

    private static void toggle() {
        if (active) {
            stopQuietly();
            message("Stopped.");
        } else {
            start(false);
        }
    }

    private static void start(boolean fromCommand) {
        Minecraft mc = Minecraft.getInstance();
        if (screen == null || !mc.isWindowActive() || !screen.getMenu().getCarried().isEmpty()) {
            message("Clear your cursor and focus the game before starting.");
            return;
        }
        active = true;
        commandOwned = fromCommand;
        pendingSlot = null;
        nextTick = tick + 6;
        if (button != null) {
            button.setMessage(Component.literal(label()));
        }
    }

    private static void stopQuietly() {
        active = false;
        pendingSlot = null;
        commandOwned = false;
        if (button != null) {
            button.setMessage(Component.literal(label()));
        }
    }

    private static void update(Minecraft mc) {
        tick++;
        if (commandUntil >= 0 && tick > commandUntil) {
            commandUntil = -1;
            message("Timed out waiting for Trades. Try again when ready.");
        }
        if (mc.gui.screen() != screen) {
            if (active) {
                stopQuietly();
            }
            screen = null;
            return;
        }
        if (!active || mc.player == null) {
            return;
        }
        if (!mc.isWindowActive() || !screen.getMenu().getCarried().isEmpty()) {
            stopQuietly();
            return;
        }
        if (pendingSlot != null) {
            Slot s = screen.getMenu().slots.get(pendingSlot);
            if (!ItemStack.matches(pendingStack, s.getItem())) {
                pendingSlot = null;
            } else if (tick - sentTick >= 40) {
                stopQuietly();
                message("Stopped: no server confirmation. Check the menu before starting again.");
                return;
            }
        }
        if (pendingSlot != null || tick < nextTick) {
            return;
        }
        Slot match = null;
        for (Slot s : screen.getMenu().slots) {
            if (s.container == mc.player.getInventory() && !s.getItem().isEmpty()
                    && !dev.cleansky.features.inventory.ContainerOverlays.isLocked(screen, s)
                    && matches(s.getItem().getHoverName().getString(), skyblockId(s.getItem()))) {
                match = s;
                break;
            }
        }
        if (match == null) {
            boolean close = commandOwned;
            stopQuietly();
            message("Finished: no matching items remain.");
            if (close) {
                mc.player.closeContainer();
            }
            return;
        }
        if (mc.gameMode == null) {
            stopQuietly();
            return;
        }
        pendingStack = match.getItem().copy();
        mc.gameMode.handleContainerInput(screen.getMenu().containerId, match.index, 0, ContainerInput.QUICK_MOVE, mc.player);
        pendingSlot = match.index;
        sentTick = tick;
        nextTick = tick + 6;
    }
}
