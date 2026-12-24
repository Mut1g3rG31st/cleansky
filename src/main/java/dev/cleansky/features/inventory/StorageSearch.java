package dev.cleansky.features.inventory;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.Config.StoredItem;
import dev.cleansky.features.prices.ContainerValue;
import dev.cleansky.features.prices.ItemPrices;
import dev.cleansky.util.Island;
import dev.cleansky.util.ScoreboardUtil;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Storage search (user request, <b>not in the original</b>): remembers the items of your ender chest, backpacks, bags and
 * private island chests whenever you open them (per profile, {@code config/cleansky-storage.json}, only on your computer).
 * {@code /cs find <item>} lists where matching items are; clicking a line opens that ender chest page or backpack, and for a
 * minute matching items get an orange frame. {@code /cs storage} sums up the values. Shows the state of the last time you
 * looked: items moved without opening the menu aren't noticed.
 */
public final class StorageSearch {
    private static final Pattern PROFILE = Pattern.compile("^Profile: (\\w+)");
    private static final Pattern NUMBER = Pattern.compile("(\\d+)");
    private static final int MAX_LINES = 15;

    private static Map<String, List<StoredItem>> storage;
    private static String query = "";
    private static long queryUntil;

    private StorageSearch() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> s) || !Config.get().storageSearch || !storageMenu(screen)) {
                return;
            }
            int[] ticks = {0};
            ScreenEvents.afterTick(screen).register(x -> {
                // the items arrive a moment after the menu
                if (++ticks[0] % 20 == 10) {
                    read(s, ticks[0] >= 30);
                }
            });
            ScreenEvents.remove(screen).register(x -> {
                if (ticks[0] >= 10) {
                    read(s, ticks[0] >= 30);
                    Config.saveStorage(storage());
                }
            });
        });
    }

    private static boolean storageMenu(Screen screen) {
        String title = ItemInfo.plain(screen.getTitle().getString());
        if (!ContainerValue.STORAGE.matcher(title).matches() || !ScoreboardUtil.inSkyblock()) {
            return false;
        }
        return !title.equals("Chest") && !title.equals("Large Chest") || Island.current().contains("Private Island");
    }

    private static Map<String, List<StoredItem>> storage() {
        if (storage == null) {
            storage = Config.loadStorage();
        }
        return storage;
    }

    /** "Apple|": names of containers start with the profile, so profiles don't mix. */
    private static String profile() {
        String p = TabList.find(PROFILE);
        return (p == null ? "" : p) + "|";
    }

    private static void read(AbstractContainerScreen<?> s, boolean settled) {
        List<StoredItem> items = new ArrayList<>();
        boolean empty = true;
        for (Slot slot : s.getMenu().slots) {
            ItemStack stack = slot.getItem();
            if (slot.container instanceof Inventory || stack.isEmpty()) {
                continue;
            }
            empty = false;
            String id = ItemPrices.rawId(stack);
            if (!id.isEmpty()) {
                items.add(new StoredItem(slot.index, id, ItemInfo.name(stack), stack.getCount(), ItemPrices.value(stack)));
            }
        }
        String key = profile() + ContainerOverlays.menuName(s);
        if (empty && !settled && storage().containsKey(key)) {
            return;
        }
        storage().put(key, items);
    }

    /** Matching item of the last search, while its frame is shown. */
    static boolean found(ItemStack stack) {
        return !query.isEmpty() && System.currentTimeMillis() < queryUntil && !stack.isEmpty()
                && ItemInfo.name(stack).toLowerCase(Locale.ROOT).contains(query);
    }

    /** Item ID -> how many are in the remembered storage of this profile. */
    public static Map<String, Integer> counts() {
        Map<String, Integer> out = new java.util.HashMap<>();
        String profile = profile();
        storage().forEach((where, items) -> {
            if (where.startsWith(profile)) {
                items.forEach(i -> out.merge(i.id(), i.count(), Integer::sum));
            }
        });
        return out;
    }

    public static void find(String text) {
        String q = text.trim().toLowerCase(Locale.ROOT);
        String profile = profile();
        query = q;
        queryUntil = System.currentTimeMillis() + 60_000;
        int total = 0;
        int lines = 0;
        double value = 0;
        List<Component> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            int n = 0;
            for (ItemStack stack : mc.player.getInventory()) {
                if (!stack.isEmpty() && ItemInfo.name(stack).toLowerCase(Locale.ROOT).contains(q)) {
                    n += stack.getCount();
                }
            }
            if (n > 0) {
                total += n;
                out.add(Component.literal("  \u00a7f" + n + "x \u00a77in your \u00a7ainventory"));
            }
        }
        for (var e : storage().entrySet()) {
            if (!e.getKey().startsWith(profile)) {
                continue;
            }
            String where = e.getKey().substring(profile.length());
            Map<String, int[]> counts = new java.util.LinkedHashMap<>();
            for (StoredItem i : e.getValue()) {
                if (i.name().toLowerCase(Locale.ROOT).contains(q) || i.id().toLowerCase(Locale.ROOT).replace('_', ' ').contains(q)) {
                    counts.computeIfAbsent(i.name(), k -> new int[] {0, i.slot()})[0] += i.count();
                    total += i.count();
                    value += i.value();
                }
            }
            for (var c : counts.entrySet()) {
                if (lines++ < MAX_LINES) {
                    out.add(line(c.getValue()[0], c.getKey(), where, c.getValue()[1]));
                }
            }
        }
        if (out.isEmpty()) {
            Chat.info("\u00a7cNothing found for \"" + text + "\". \u00a77Only menus you have opened since this feature exists are known.");
            return;
        }
        Chat.info("\u00a7a" + total + "x \u00a77\"" + text + "\"" + (value > 0 ? "\u00a77, stored ones worth \u00a7e" + ItemPrices.coins(value) : ""));
        for (Component c : out) {
            show(c);
        }
        if (lines > MAX_LINES) {
            show(Component.literal("  \u00a78+" + (lines - MAX_LINES) + " more"));
        }
    }

    private static Component line(int count, String name, String where, int slot) {
        String command = command(where);
        var c = Component.literal("  \u00a7f" + count + "x " + name + " \u00a77- \u00a7a" + where + " \u00a78row " + (slot / 9 + 1) + ", column "
                + (slot % 9 + 1) + (command == null ? "" : " \u00a7e[open]"));
        return command == null ? c : c.withStyle(st -> st.withClickEvent(new ClickEvent.RunCommand(command)));
    }

    /** "Ender Chest (2)" -> /ec 2, "Backpack (Slot #3)" -> /backpack 3; null for chests and bags. */
    private static String command(String where) {
        Matcher m = NUMBER.matcher(where);
        String n = m.find() ? m.group(1) : "1";
        return where.startsWith("Ender Chest") ? "/ec " + n : where.contains("Backpack") ? "/backpack " + n : null;
    }

    private static void show(Component c) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(c);
        }
    }

    public static void summary() {
        String profile = profile();
        double sum = 0;
        List<Map.Entry<String, Double>> list = new ArrayList<>();
        for (var e : storage().entrySet()) {
            if (e.getKey().startsWith(profile)) {
                double v = e.getValue().stream().mapToDouble(StoredItem::value).sum();
                sum += v;
                list.add(Map.entry(e.getKey().substring(profile.length()), v));
            }
        }
        if (list.isEmpty()) {
            Chat.info("\u00a77Nothing stored yet. Open your ender chest and backpacks once.");
            return;
        }
        list.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        Chat.info("\u00a77Storage value: \u00a7e" + ItemPrices.coins(sum) + " \u00a78(estimate, as of the last time you opened each)");
        for (var e : list.subList(0, Math.min(MAX_LINES, list.size()))) {
            show(Component.literal("  \u00a7a" + e.getKey() + "\u00a77: \u00a7e" + ItemPrices.coins(e.getValue())));
        }
    }
}
