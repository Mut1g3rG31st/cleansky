package dev.cleansky.features.prices;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Config;
import dev.cleansky.features.Extras;
import dev.cleansky.features.inventory.ItemInfo;
import dev.cleansky.features.inventory.ItemList;
import dev.cleansky.gui.ListScreen;
import dev.cleansky.gui.ListScreen.Row;
import dev.cleansky.util.Island;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lists about money (user requests, <b>not in the original</b>), all only to look at:
 * {@code /cs forge} profit per hour of forge recipes, {@code /cs minions} what your minions really earned between two visits,
 * {@code /cs accessories} missing accessories by coins per Magical Power, and the frames in the "Your Bazaar Orders" menu
 * (green = best price, red = someone is ahead). Bazaar prices are up to a minute old.
 */
public final class MoneyLists {
    private static final Pattern MINION = Pattern.compile("^(.+ Minion) ([IVXL]+)$");
    private static final Pattern ORDERS = Pattern.compile("^(?:Your|Co-op) Bazaar Orders$");
    private static final Pattern ORDER = Pattern.compile("^(BUY|SELL) (.+)$");
    private static final Pattern UNIT_PRICE = Pattern.compile("^Price per unit: ([\\d,.]+) coins");
    private static final Pattern HELD = Pattern.compile("^Held Coins: ([\\d,.]+)");
    private static final int HOPPER = 28;
    /** Hours; forge recipes below this are listed last. */
    private static final double SHORT = 0.1;
    /** Magical Power by rarity. */
    private static final Map<String, Integer> POWER = Map.of("COMMON", 3, "UNCOMMON", 5, "RARE", 8, "EPIC", 12, "LEGENDARY", 16, "MYTHIC", 22, "SPECIAL", 3, "VERY_SPECIAL", 5);

    private static String clicked = "";
    private static long clickedAt;
    private static JsonObject forgeTimes;
    private static JsonObject accessories;
    private static Screen orderScreen;
    private static long orderTime;
    private static final Map<Integer, Integer> orderColors = new HashMap<>();

    private MoneyLists() {}

    public static void init() {
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide()) {
                clicked = entity.blockPosition().toShortString();
                clickedAt = System.currentTimeMillis();
            }
            return InteractionResult.PASS;
        });
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> s) || !Config.get().minionIncome || !Island.current().contains("Private Island")) {
                return;
            }
            Matcher m = MINION.matcher(ItemInfo.name(s.getTitle()));
            if (!m.matches() || System.currentTimeMillis() - clickedAt > 3000) {
                return;
            }
            String key = Extras.profile() + clicked;
            int[] ticks = {0};
            ScreenEvents.afterTick(screen).register(x -> {
                if (++ticks[0] == 10) {
                    opened(key, m.group(1) + " " + m.group(2), s);
                }
            });
            ScreenEvents.remove(screen).register(x -> {
                if (ticks[0] >= 10) {
                    Extras.Minion minion = Extras.get().minions.get(key);
                    if (minion != null) {
                        minion.left = content(s);
                        minion.at = System.currentTimeMillis();
                        Extras.changed();
                    }
                }
            });
        });
    }

    private static JsonObject data(String file) {
        try (var in = new InputStreamReader(MoneyLists.class.getResourceAsStream("/assets/cleansky/" + file), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (Exception e) {
            throw new IllegalStateException("Broken built-in " + file, e);
        }
    }

    private static void recipe(String id) {
        var c = Minecraft.getInstance().getConnection();
        if (c != null) {
            c.sendCommand("viewrecipe " + id);
        }
    }

    // ---- forge ----

    public static void openForge() {
        ListScreen.open("Forge", "Profit per hour and slot. Click: recipe. Check requirements and how often it sells.", () -> {
            loadAll();
            if (forgeTimes == null) {
                forgeTimes = data("forge-times.json");
            }
            record Forge(String id, double profit, double hours) {}
            List<Forge> all = new ArrayList<>();
            for (String id : forgeTimes.keySet()) {
                ItemPrices.Cost craft = ItemPrices.craft(id);
                double sell = sell(id);
                double hours = forgeTimes.get(id).getAsDouble() / 3600;
                if (craft != null && craft.complete() && !craft.old() && sell > craft.value() && hours > 0) {
                    all.add(new Forge(id, sell - craft.value(), hours));
                }
            }
            // what is done in seconds isn't limited by the forge, coins per hour would be a dream number
            all.sort((a, b) -> a.hours < SHORT != b.hours < SHORT ? Boolean.compare(a.hours < SHORT, b.hours < SHORT)
                    : a.hours < SHORT ? Double.compare(b.profit, a.profit) : Double.compare(b.profit / b.hours, a.profit / a.hours));
            return all.stream().map(f -> new Row(ItemList.stackFor(f.id), "\u00a7f" + Planner.name(f.id), "\u00a77" + time(f.hours) + ", profit \u00a7e" + ItemPrices.coins(f.profit),
                    f.hours < SHORT ? "\u00a7a" + ItemPrices.coins(f.profit) + " each" : "\u00a7a" + ItemPrices.coins(f.profit / f.hours) + "/h", () -> recipe(f.id))).toList();
        });
    }

    private static String time(double hours) {
        return hours >= 48 ? Math.round(hours / 24) + " days" : hours >= 1 ? Math.round(hours) + " h" : hours < 1 / 60.0 ? Math.round(hours * 3600) + " s" : Math.round(hours * 60) + " min";
    }

    /** After tax: bazaar instant sell, else the lowest BIN with at least three on sale. */
    private static double sell(String id) {
        double[] bz = LivePrices.bazaar(id);
        if (bz != null && bz[0] > 0) {
            return bz[0] * 0.9875;
        }
        Double bin = LivePrices.lowestBin(id);
        return bin == null || LivePrices.offers(id) < 3 ? 0 : bin * 0.97;
    }

    private static void loadAll() {
        ItemPrices.refresh();
        if (LivePrices.bazaarLoaded()) {
            LivePrices.refreshAuctions();
        }
    }

    // ---- minions ----

    /** Bazaar or NPC value of the stored items plus the coins in the hopper. */
    private static double content(AbstractContainerScreen<?> s) {
        List<Slot> slots = s.getMenu().slots;
        double sum = 0;
        for (int row = 2; row < 5; row++) {
            for (int i = row * 9 + 3; i < row * 9 + 8 && i < slots.size(); i++) {
                ItemStack stack = slots.get(i).getItem();
                if (!(slots.get(i).container instanceof Inventory) && !stack.isEmpty()) {
                    sum += ItemPrices.sellPrice(ItemPrices.rawId(stack)) * stack.getCount();
                }
            }
        }
        for (Component line : slots.size() > HOPPER ? ItemInfo.lore(slots.get(HOPPER).getItem()) : List.<Component>of()) {
            Matcher m = HELD.matcher(line.getString().replaceAll("\u00a7.", "").trim());
            if (m.find()) {
                sum += Double.parseDouble(m.group(1).replace(",", ""));
            }
        }
        return sum;
    }

    private static void opened(String key, String name, AbstractContainerScreen<?> s) {
        ItemPrices.refresh();
        long now = System.currentTimeMillis();
        Extras.Minion m = Extras.get().minions.computeIfAbsent(key, k -> new Extras.Minion());
        double value = content(s);
        double days = (now - m.at) / 86_400_000.0;
        if (m.at != 0 && days > 0.02 && value >= m.left && name.equals(m.name)) {
            m.perDay = (value - m.left) / days;
        }
        m.name = name;
        m.where = clicked;
        m.at = now;
        m.left = value;
        Extras.changed();
    }

    public static void openMinions() {
        ListScreen.open("Minions", "Measured between two visits. A full minion counts as too little, so visit often.", () -> {
            String profile = Extras.profile();
            List<Extras.Minion> all = Extras.get().minions.entrySet().stream().filter(e -> e.getKey().startsWith(profile)).map(Map.Entry::getValue)
                    .sorted((a, b) -> Double.compare(b.perDay, a.perDay)).toList();
            List<Row> out = new ArrayList<>();
            double sum = all.stream().mapToDouble(m -> m.perDay).sum();
            out.add(new Row(null, "\u00a7a\u00a7lAll together", all.isEmpty() ? "\u00a77Turn on \"Minion income\" and open your minions twice, at least half an hour apart" : "", sum > 0 ? "\u00a7e" + ItemPrices.coins(sum) + "/day" : "", null));
            for (Extras.Minion m : all) {
                out.add(new Row(null, "\u00a7f" + m.name, "\u00a78" + m.where, m.perDay > 0 ? "\u00a7e" + ItemPrices.coins(m.perDay) + "/day" : "\u00a78open again later", null));
            }
            return out;
        });
    }

    // ---- accessories ----

    public static void openAccessories() {
        ListScreen.open("Missing accessories", "Cheapest Magical Power first. Open your accessory bag pages once, so the mod knows them.", () -> {
            loadAll();
            return accessories(Stock.all().keySet());
        });
    }

    static List<Row> accessories(Set<String> owned) {
        if (accessories == null) {
            accessories = data("accessories.json");
        }
        // what a better version replaces counts as owned; its Magical Power is lost when you upgrade
        Set<String> covered = new HashSet<>();
        Map<String, Integer> replaced = new HashMap<>();
        for (String id : accessories.keySet()) {
            for (var up : accessories.getAsJsonArray(id).get(1).getAsJsonArray()) {
                if (owned.contains(up.getAsString())) {
                    covered.add(id);
                }
                if (owned.contains(id)) {
                    replaced.merge(up.getAsString(), power(id), Math::max);
                }
            }
        }
        record Missing(String id, int power, double price) {}
        List<Missing> all = new ArrayList<>();
        for (String id : accessories.keySet()) {
            int gain = power(id) - replaced.getOrDefault(id, 0);
            if (!owned.contains(id) && !covered.contains(id) && gain > 0) {
                Double bin = LivePrices.lowestBin(id);
                ItemPrices.Cost craft = ItemPrices.craft(id);
                double price = bin == null ? 0 : bin;
                if (craft != null && craft.complete() && !craft.old() && craft.value() > 0 && (price == 0 || craft.value() < price)) {
                    price = craft.value();
                }
                all.add(new Missing(id, gain, price));
            }
        }
        all.sort((a, b) -> Double.compare(a.price == 0 ? Double.MAX_VALUE : a.price / a.power, b.price == 0 ? Double.MAX_VALUE : b.price / b.power));
        return all.stream().map(m -> new Row(ItemList.stackFor(m.id), "\u00a7f" + Planner.name(m.id), "\u00a7b+" + m.power + " MP"
                + (m.price > 0 ? " \u00a77" + ItemPrices.coins(m.price / m.power) + " per MP" : ""),
                m.price > 0 ? "\u00a7e" + ItemPrices.coins(m.price) : "\u00a78no price", () -> recipe(m.id))).toList();
    }

    private static int power(String id) {
        return POWER.getOrDefault(accessories.getAsJsonArray(id).get(0).getAsString(), 0);
    }

    // ---- bazaar orders ----

    /** Colour behind an order, 0 = none. */
    public static int orderColor(Screen screen, Slot slot) {
        if (!Config.get().orderWatch || slot.container instanceof Inventory || !(screen instanceof AbstractContainerScreen<?> s)
                || !ORDERS.matcher(ItemInfo.name(screen.getTitle())).matches()) {
            return 0;
        }
        long now = System.currentTimeMillis();
        if (screen != orderScreen || now - orderTime > 500) {
            orderScreen = screen;
            orderTime = now;
            ItemPrices.refresh();
            orderColors.clear();
            for (Slot x : s.getMenu().slots) {
                int c = x.container instanceof Inventory ? 0 : order(x.getItem());
                if (c != 0) {
                    orderColors.put(x.index, c);
                }
            }
        }
        return orderColors.getOrDefault(slot.index, 0);
    }

    private static int order(ItemStack stack) {
        Matcher name = ORDER.matcher(ItemInfo.name(stack));
        if (stack.isEmpty() || !name.matches()) {
            return 0;
        }
        double[] best = LivePrices.bestOrders(ItemPrices.tradedId(name.group(2)));
        for (Component line : best == null ? List.<Component>of() : ItemInfo.lore(stack)) {
            Matcher m = UNIT_PRICE.matcher(line.getString().replaceAll("\u00a7.", "").trim());
            if (m.find()) {
                double mine = Double.parseDouble(m.group(1).replace(",", ""));
                boolean buy = name.group(1).equals("BUY");
                double top = buy ? best[0] : best[1];
                return top == 0 ? 0 : (buy ? mine < top - 0.05 : mine > top + 0.05) ? 0xA0C03030 : 0xA030A030;
            }
        }
        return 0;
    }
}
