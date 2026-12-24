package dev.cleansky.features.dungeons;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Config;
import dev.cleansky.features.inventory.ItemInfo;
import dev.cleansky.features.prices.LivePrices;
import dev.cleansky.gui.Theme;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Croesus helper (user request, <b>not in the original</b>):
 * <ul>
 *   <li><b>Unopened chests:</b> in the Croesus (and Vesuvius) menu each run is green while no chest is opened, gold when
 *       one is opened and more are possible with a key, dark when it's done.</li>
 *   <li><b>Profit:</b> in a run's chest selection and in a single reward chest, a list next to the menu with every item's
 *       value, the chest's cost and what is left. The best chest is green in the menu, the second best yellow (only if they
 *       make a profit).</li>
 * </ul>
 * Prices are Hypixel's public bazaar (instant sell) and lowest-BIN prices, live from {@link LivePrices} (setting "Croesus:
 * live prices", times shown in the list). Until those are loaded, or for items nobody sells right now, the bundled snapshot
 * {@code dungeons/prices.json} ({@code tools/build-prices.py}) is used and marked with "~". Items without a price show "?"
 * and count as 0. Menu titles and lore lines as in Odin's Croesus module (BSD-3-Clause, see
 * THIRD_PARTY_DATA.md), own code. Only reads item stacks; clicks nothing.
 */
public final class CroesusHelper {
    private static final Pattern CROESUS = Pattern.compile("^(?:\\(\\d+/\\d+\\) )?(?:Croesus|Vesuvius)$");
    private static final Pattern RUN = Pattern.compile("^(?:Master (?:Mode )?)?(?:The )?Catacombs - .+$");
    private static final Pattern CHEST = Pattern.compile("^(?:Wood|Iron|Gold|Diamond|Emerald|Obsidian|Bedrock)(?: Chest)?$|^(?:Free|Paid) Chest(?: Chest)?$");
    private static final Pattern COST = Pattern.compile("^([\\d,]+) Coins$");
    private static final Pattern BOOK = Pattern.compile("^Enchanted Book \\(?([^()]+?) ([IVX]+|\\d+)\\)?$");
    private static final Pattern AMOUNT = Pattern.compile("^(.+?) x([\\d,]+)$");
    private static final int PANEL_W = 190;

    /** @param old from the bundled snapshot although live prices are on */
    private record Price(double value, boolean old) {
        Price times(int n) {
            return new Price(value * n, old);
        }
    }

    private record Item(String name, Price price) {}

    private record Chest(int slot, String name, List<Item> items, double cost) {
        double value() {
            return items.stream().mapToDouble(i -> i.price == null ? 0 : i.price.value).sum();
        }

        double profit() {
            return value() - cost;
        }
    }

    private static Map<String, Double> prices;
    private static Map<String, String> ids;
    private static boolean quiet;
    private static String date = "?";
    private static Screen readScreen;
    private static int readTick = Integer.MIN_VALUE;
    private static List<Chest> chests = List.of();

    private CroesusHelper() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (Config.get().croesusProfit && Config.get().croesusLivePrices && screen instanceof AbstractContainerScreen<?>
                    && CROESUS.matcher(title(screen)).matches()) {
                LivePrices.refreshBazaar(); // ready by the time a run is opened
            }
            if (screen instanceof AbstractContainerScreen<?> container && profitScreen(screen)) {
                ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> drawPanel(g, container));
            }
        });
    }

    private static String title(Screen s) {
        return s.getTitle().getString().replaceAll("\u00a7.", "").trim();
    }

    private static boolean profitScreen(Screen s) {
        String t = title(s);
        return RUN.matcher(t).matches() || CHEST.matcher(t).matches();
    }

    /** Background colour (ARGB) for a slot of the Croesus menus, or 0. */
    public static int slotColor(Screen screen, Slot slot) {
        if (screen == null || slot.container instanceof net.minecraft.world.entity.player.Inventory || slot.getItem().isEmpty()) {
            return 0;
        }
        Config c = Config.get();
        if (c.croesusHighlight && slot.getItem().is(Items.PLAYER_HEAD) && CROESUS.matcher(title(screen)).matches()) {
            return runColor(slot.getItem());
        }
        if (c.croesusProfit && screen instanceof AbstractContainerScreen<?> s && RUN.matcher(title(screen)).matches()) {
            List<Chest> list = chests(s);
            for (int i = 0; i < Math.min(2, list.size()); i++) {
                if (list.get(i).slot == slot.index && list.get(i).profit() > 0) {
                    return i == 0 ? 0xD000AA00 : 0xB0FFFF55;
                }
            }
        }
        return 0;
    }

    private static int runColor(ItemStack stack) {
        boolean opened = false;
        boolean run = false;
        for (Component line : ItemInfo.lore(stack)) {
            String l = line.getString().replaceAll("\u00a7.", "").trim().toLowerCase(Locale.ROOT);
            if (l.startsWith("no more chests to open")) {
                return 0xC0181818;
            }
            opened |= l.startsWith("opened chest:");
            run |= l.contains("chest");
        }
        return opened ? 0xC0FFAA00 : run ? 0xD055FF55 : 0;
    }

    // ---- reading the chests ----

    private static List<Chest> chests(AbstractContainerScreen<?> s) {
        Minecraft mc = Minecraft.getInstance();
        int tick = mc.player == null ? 0 : mc.player.tickCount;
        if (s != readScreen || tick != readTick) {
            readScreen = s;
            readTick = tick;
            List<Chest> list = RUN.matcher(title(s)).matches() ? preview(s) : single(s);
            list.sort(Comparator.comparingDouble(Chest::profit).reversed());
            chests = list;
        }
        return chests;
    }

    /** A run's chest selection: each chest is a head whose lore lists "Contents" and "Cost". */
    private static List<Chest> preview(AbstractContainerScreen<?> s) {
        List<Chest> out = new ArrayList<>();
        List<Slot> slots = s.getMenu().slots;
        for (int i = 0; i < slots.size() - 36; i++) {
            ItemStack stack = slots.get(i).getItem();
            List<Component> lore = ItemInfo.lore(stack);
            int start = -1;
            for (int k = 0; k < lore.size(); k++) {
                if (plain(lore.get(k)).equals("Contents")) {
                    start = k + 1;
                    break;
                }
            }
            if (start < 0) {
                continue;
            }
            List<Item> items = new ArrayList<>();
            int k = start;
            for (; k < lore.size() && !plain(lore.get(k)).isEmpty(); k++) {
                items.add(value(plain(lore.get(k)), lore.get(k)));
            }
            double cost = 0;
            for (; k < lore.size(); k++) {
                cost += cost(plain(lore.get(k)));
            }
            out.add(new Chest(i, ItemInfo.name(stack), items, cost));
        }
        return out;
    }

    /** A single reward chest: real items, the cost in the lore of the "Open Reward Chest" button. */
    private static List<Chest> single(AbstractContainerScreen<?> s) {
        List<Item> items = new ArrayList<>();
        double cost = 0;
        List<Slot> slots = s.getMenu().slots;
        for (int i = 0; i < slots.size() - 36; i++) {
            ItemStack stack = slots.get(i).getItem();
            String name = ItemInfo.name(stack);
            if (stack.isEmpty() || name.isEmpty()) {
                continue;
            }
            if (stack.is(Items.CHEST)) {
                for (Component line : ItemInfo.lore(stack)) {
                    cost += cost(plain(line));
                }
                continue;
            }
            Item item = realItem(stack, name);
            if (item != null) {
                items.add(item);
            }
        }
        List<Chest> out = new ArrayList<>();
        if (!items.isEmpty()) {
            out.add(new Chest(-1, title(s), items, cost));
        }
        return out;
    }

    private static Item realItem(ItemStack stack, String name) {
        if (name.contains("Essence")) {
            return value(name, stack.getHoverName());
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null; // filler panes and buttons
        }
        var tag = data.copyTag();
        String id = tag.getStringOr("id", "");
        if (id.isEmpty()) {
            return null;
        }
        if (id.equals("ENCHANTED_BOOK")) {
            var enchants = tag.getCompoundOrEmpty("enchantments");
            for (String e : enchants.keySet()) {
                String key = e.toUpperCase(Locale.ROOT);
                String level = String.valueOf(enchants.getIntOr(e, 1));
                return new Item(pretty(key) + " " + level, price("ENCHANTMENT_" + key + "_" + level));
            }
        }
        if (id.equals("PET")) {
            return value(name, stack.getHoverName());
        }
        Price p = price(id);
        return p == null ? value(name, stack.getHoverName()) : new Item(name, p.times(stack.getCount()));
    }

    private static String pretty(String id) {
        StringBuilder sb = new StringBuilder();
        for (String w : id.split("_")) {
            sb.append(sb.isEmpty() ? "" : " ").append(w.charAt(0)).append(w.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static String plain(Component c) {
        return c.getString().replaceAll("\u00a7.", "").trim();
    }

    private static double cost(String line) {
        Matcher m = COST.matcher(line);
        return m.matches() ? Double.parseDouble(m.group(1).replace(",", "")) : 0;
    }

    /** "Enchanted Book (Rend I)", "Wither Essence x32", "[Lvl 1] Spirit", "Necron's Handle" -> value. */
    private static Item value(String text, Component line) {
        Matcher book = BOOK.matcher(text);
        if (book.matches()) {
            String key = key(book.group(1));
            String level = String.valueOf(level(book.group(2)));
            Price p = price("ENCHANTMENT_ULTIMATE_" + key + "_" + level);
            return new Item(book.group(1) + " " + book.group(2), p != null ? p : price("ENCHANTMENT_" + key + "_" + level));
        }
        String name = text;
        int amount = 1;
        Matcher m = AMOUNT.matcher(text);
        if (m.matches()) {
            name = m.group(1);
            amount = Integer.parseInt(m.group(2).replace(",", ""));
        }
        Price p;
        if (name.endsWith(" Essence")) {
            p = price("ESSENCE_" + key(name.substring(0, name.length() - 8)));
        } else if (name.endsWith(" Shard")) {
            p = price("SHARD_" + key(name.substring(0, name.length() - 6)));
        } else if (name.startsWith("[Lvl ")) {
            String pet = key(name.substring(name.indexOf(']') + 1).trim());
            p = price("PET_" + pet + "_" + (isEpic(line) ? "EPIC" : "LEGENDARY"));
        } else {
            String clean = name.replace("\u272a", "").replace("Shiny ", "").trim();
            String id = ids().get(clean.toLowerCase(Locale.ROOT));
            p = id != null ? price(id) : clean.endsWith(" Dye") ? price("DYE_" + key(clean.substring(0, clean.length() - 4))) : price(key(clean));
        }
        return new Item(text, p == null ? null : p.times(amount));
    }

    private static boolean isEpic(Component line) {
        if (line.getString().contains("\u00a75")) {
            return true;
        }
        var epic = net.minecraft.network.chat.TextColor.fromLegacyFormat(net.minecraft.ChatFormatting.DARK_PURPLE);
        return line.toFlatList().stream().anyMatch(c -> epic.equals(c.getStyle().getColor()));
    }

    private static String key(String name) {
        return name.toUpperCase(Locale.ROOT).replace("'", "").replace("-", " ").trim().replaceAll("\\s+", "_");
    }

    private static int level(String s) {
        if (Character.isDigit(s.charAt(0))) {
            return Integer.parseInt(s);
        }
        int sum = 0;
        for (int i = 0; i < s.length(); i++) {
            int v = roman(s.charAt(i));
            sum += i + 1 < s.length() && roman(s.charAt(i + 1)) > v ? -v : v;
        }
        return sum;
    }

    private static int roman(char c) {
        return c == 'I' ? 1 : c == 'V' ? 5 : 10;
    }

    // ---- prices ----

    private static void load() {
        if (prices != null) {
            return;
        }
        Map<String, Double> p = new java.util.HashMap<>();
        Map<String, String> n = new java.util.HashMap<>();
        try (InputStream in = CroesusHelper.class.getResourceAsStream("/assets/cleansky/dungeons/prices.json")) {
            if (in != null) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                date = o.get("date").getAsString();
                o.getAsJsonObject("prices").entrySet().forEach(e -> p.put(e.getKey(), e.getValue().getAsDouble()));
                o.getAsJsonObject("names").entrySet().forEach(e -> n.put(e.getKey(), e.getValue().getAsString()));
            }
        } catch (Exception e) {
            // broken resource: everything shows "?"
        }
        prices = p;
        ids = n;
    }

    private static Price price(String id) {
        load();
        boolean live = Config.get().croesusLivePrices;
        if (live) {
            if (!quiet && LivePrices.bazaarLoaded() && !LivePrices.inBazaar(id) && !id.startsWith("ENCHANTMENT_")
                    && !id.startsWith("ESSENCE_") && !id.startsWith("SHARD_")) {
                LivePrices.refreshAuctions();
            }
            Double p = LivePrices.get(id);
            if (p != null) {
                return new Price(p, false);
            }
        }
        Double p = prices.get(id);
        return p == null ? null : new Price(p, live);
    }

    /** Value of a drop or reward by its text, from the prices loaded so far (starts no download); null = unknown. */
    public static Double worth(String text, Component line) {
        quiet = true;
        try {
            Item i = value(text, line);
            return i.price == null ? null : i.price.value;
        } finally {
            quiet = false;
        }
    }

    /** "Open Reward Chest" was clicked: hands the chest's profit to the drop tracker. */
    public static void onClick(Screen screen, Slot slot) {
        if (screen instanceof AbstractContainerScreen<?> s && slot != null && CHEST.matcher(title(screen)).matches()
                && !(slot.container instanceof net.minecraft.world.entity.player.Inventory)
                && ItemInfo.name(slot.getItem()).equals("Open Reward Chest")) {
            for (Chest c : chests(s)) {
                dev.cleansky.features.RunStats.onChest(screen, c.profit());
                dev.cleansky.features.DropTracker.onChest(screen, c.name, c.profit());
                dev.cleansky.features.prices.SessionTracker.onChest(screen, c.profit());
                dev.cleansky.features.tracker.Achievements.add("bigchest", c.profit() >= 10_000_000 ? 1 : 0);
            }
        }
    }

    /** Price from the bundled snapshot, or null. */
    public static Double snapshot(String id) {
        load();
        return prices.get(id);
    }

    /** Item name in lower case to SkyBlock ID, only items with a price. */
    public static Map<String, String> ids() {
        load();
        return ids;
    }

    public static String coins(double v) {
        double a = Math.abs(v);
        String s = a >= 1e6 ? String.format(Locale.ROOT, "%.2fM", a / 1e6) : a >= 1e3 ? String.format(Locale.ROOT, "%.0fk", a / 1e3)
                : String.format(Locale.ROOT, "%.0f", a);
        return (v < 0 ? "-" : "") + s;
    }

    // ---- drawing ----

    private static void drawPanel(GuiGraphicsExtractor g, AbstractContainerScreen<?> s) {
        if (!Config.get().croesusProfit) {
            return;
        }
        List<Chest> list = chests(s);
        int left = (s.width - 176) / 2;
        int w = Math.min(PANEL_W, left - 12);
        if (list.isEmpty() || w < 90) {
            return;
        }
        boolean live = Config.get().croesusLivePrices;
        if (live) {
            LivePrices.refreshBazaar();
        }
        Font font = Minecraft.getInstance().font;
        int budget = (s.height - 20 - 30) / 10;
        int full = list.stream().mapToInt(c -> c.items.size() + 1).sum();
        boolean details = full <= budget;
        List<String[]> rows = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Chest c = list.get(i);
            boolean unknown = c.items.stream().anyMatch(x -> x.price == null);
            rows.add(new String[] {(i == 0 && c.profit() > 0 ? "\u00a7a\u00a7l" : "\u00a7f\u00a7l") + c.name,
                    (c.profit() >= 0 ? "\u00a7a+" : "\u00a7c") + coins(c.profit()) + (unknown ? " \u00a77+ ?" : "")});
            // no room for everything: item lists only for the best chests
            if (details || rows.size() + c.items.size() + (list.size() - i - 1) <= budget) {
                for (Item item : c.items) {
                    rows.add(new String[] {" \u00a77" + item.name, item.price == null ? "\u00a78?" : (item.price.old ? "\u00a76~" : "\u00a7e") + coins(item.price.value)});
                }
                if (c.cost > 0) {
                    rows.add(new String[] {" \u00a78Cost", "\u00a7c-" + coins(c.cost)});
                }
            }
        }
        int h = 16 + rows.size() * 10 + 14;
        int x = left - 8 - w;
        int y = Math.max(4, (s.height - h) / 2);
        g.nextStratum();
        g.fill(x, y, x + w, y + h, Theme.PANEL_BG);
        g.outline(x, y, w, h, Theme.PANEL_BORDER);
        g.fill(x, y, x + w, y + 2, Theme.ACCENT);
        g.text(font, "\u00a7a\u00a7lChest profit", x + 6, y + 5, 0xFFFFFFFF);
        int ry = y + 17;
        for (String[] r : rows) {
            int vw = font.width(r[1]);
            String name = r[0];
            while (font.width(name) > w - 16 - vw && name.length() > 4) {
                name = name.substring(0, name.length() - 1);
            }
            g.text(font, name, x + 6, ry, 0xFFFFFFFF);
            g.text(font, r[1], x + w - 6 - vw, ry, 0xFFFFFFFF);
            ry += 10;
        }
        g.text(font, live && LivePrices.bazaarLoaded() ? "\u00a78" + LivePrices.status() : "\u00a78Prices: " + date, x + 6, ry + 2, 0xFFFFFFFF);
    }
}
