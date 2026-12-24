package dev.cleansky.features.prices;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Config;
import dev.cleansky.Settings;
import dev.cleansky.features.dungeons.CroesusHelper;
import dev.cleansky.features.inventory.ItemInfo;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Item prices (user request, <b>not in the original</b>), as tooltip lines on SkyBlock:
 * <ul>
 *   <li><b>Bazaar</b> instant buy / instant sell, or the <b>lowest BIN</b> if the bazaar doesn't have the item.</li>
 *   <li><b>Raw craft:</b> what the recipe's materials cost now. Each material counts with its cheapest way: instant buy /
 *       lowest BIN, or crafting it as well. Materials nobody sells count with their NPC price; if there's none either, the
 *       line ends with "+ ?".</li>
 *   <li><b>Enchants</b> (bazaar books) and <b>upgrades</b> (recombobulator, potato books, stars, reforge stone, gems and
 *       gem slots, scrolls, drill parts, dye, skin ...), then the total.</li>
 * </ul>
 * Prices: {@link LivePrices}; until they're loaded the bundled snapshot, marked "~". Recipes and upgrade costs:
 * {@code assets/cleansky/item-prices.json} ({@code tools/build-item-prices.py}). Enchanting table levels nobody trades count
 * as 0. Not counted: coins for applying a reforge,
 * Kat upgrades and pet XP. The lowest BIN is matched by name, so it's the price of the cheapest, usually bare, item.
 */
public final class ItemPrices {
    /** @param old at least one price from the bundled snapshot  @param complete false = something has no price */
    record Cost(double value, boolean old, boolean complete) {
        Cost plus(Cost c, double n) {
            return c == null ? new Cost(value, old, false) : new Cost(value + c.value * n, old || c.old, complete && c.complete);
        }
    }

    record Recipe(int count, Map<String, Double> in, boolean forge) {}

    /** What was put into an item. */
    record Extras(Cost enchants, Cost upgrades) {}

    private static final Cost ZERO = new Cost(0, false, true);
    private static final Pattern PET = Pattern.compile("^\\[Lvl (\\d+)] (.+)$");
    private static final Pattern GEM_SLOT = Pattern.compile("^[A-Z]+_\\d+$");
    private static final Set<String> STACKING = Set.of("EXPERTISE", "COMPACT", "CULTIVATING", "CHAMPION", "HECATOMB", "TOXOPHILITE", "ABSORB");
    private static final String[] MASTER_STARS = {"FIRST", "SECOND", "THIRD", "FOURTH", "FIFTH"};
    /** Item data key with a count or flag to the item used for it. */
    private static final Map<String, String> COUNTED = Map.ofEntries(
            Map.entry("rarity_upgrades", "RECOMBOBULATOR_3000"), Map.entry("art_of_war_count", "THE_ART_OF_WAR"),
            Map.entry("artOfPeaceApplied", "THE_ART_OF_PEACE"), Map.entry("wood_singularity_count", "WOOD_SINGULARITY"),
            Map.entry("farming_for_dummies_count", "FARMING_FOR_DUMMIES"), Map.entry("jalapeno_count", "JALAPENO_BOOK"),
            Map.entry("polarvoid", "POLARVOID_BOOK"), Map.entry("mana_disintegrator_count", "MANA_DISINTEGRATOR"),
            Map.entry("tuned_transmission", "TRANSMISSION_TUNER"), Map.entry("ethermerge", "ETHERWARP_CONDUIT"),
            Map.entry("bookworm_books", "BOOKWORM_BOOK"));
    /** Item data keys whose value is the ID of the item used. */
    private static final List<String> NAMED = List.of("drill_part_engine", "drill_part_fuel_tank", "drill_part_upgrade_module",
            "power_ability_scroll", "dye_item", "skin");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(ZoneId.systemDefault());

    private static Map<String, String> names;
    private static final Map<String, Double> NPC = new HashMap<>();
    private static final Map<String, List<Recipe>> RECIPES = new HashMap<>();
    private static final Map<String, List<Map<String, Double>>> STARS = new HashMap<>();
    private static final Map<String, Map<String, Map<String, Double>>> GEM_SLOTS = new HashMap<>();
    private static final Map<String, String> STONES = new HashMap<>();
    /** Item type (SWORD, HELMET ...) to the enchants it can have; enchants that exclude each other; highest levels. */
    static final Map<String, List<String>> ENCHANTS = new HashMap<>();
    static final List<List<String>> POOLS = new ArrayList<>();
    static final Map<String, Integer> LEVELS = new HashMap<>();

    /** Results for the current prices only (game thread). */
    private static final Map<String, Cost> CHEAPEST = new HashMap<>();
    private static final Map<String, Cost> CRAFT = new HashMap<>();
    private static long costVersion;

    private static CustomData lastData;
    private static String lastName;
    private static int lastCount;
    private static long lastKey;
    private static List<Component> lastLines = List.of();

    private ItemPrices() {}

    public static void init() {
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            Config c = Config.get();
            CustomData data = stack.get(DataComponents.CUSTOM_DATA);
            if (!c.itemPrices && !c.itemObtained || data == null || !ScoreboardUtil.inSkyblock()) {
                return;
            }
            if (c.itemPrices) {
                refresh();
            }
            // the tooltip is built every frame; only work it out again for another item or new prices
            long key = LivePrices.version() * 64 + (c.itemPrices ? 1 : 0) + (c.itemPricesAuctions ? 2 : 0) + (c.itemPricesCraft ? 4 : 0)
                    + (c.itemPricesExtras ? 8 : 0) + (c.itemObtained ? 16 : 0) + (LivePrices.auctionsLoading() ? 32 : 0);
            String name = ItemInfo.name(stack);
            if (key != lastKey || stack.getCount() != lastCount || !name.equals(lastName) || !data.equals(lastData)) {
                lastLines = build(stack, data);
                lastKey = key;
                lastCount = stack.getCount();
                lastName = name;
                lastData = data;
            }
            lines.addAll(lastLines);
        });
    }

    // ---- bundled data ----

    /** Item name in lower case to SkyBlock ID. */
    static synchronized Map<String, String> names() {
        load();
        return names;
    }

    private static synchronized void load() {
        if (names != null) {
            return;
        }
        Map<String, String> n = new HashMap<>();
        try (InputStream in = ItemPrices.class.getResourceAsStream("/assets/cleansky/item-prices.json")) {
            if (in != null) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                o.getAsJsonObject("names").entrySet().forEach(e -> n.put(e.getKey(), e.getValue().getAsString()));
                NPC.putAll(numbers(o.get("npc")));
                o.getAsJsonObject("stones").entrySet().forEach(e -> STONES.put(e.getKey(), e.getValue().getAsString()));
                for (var e : o.getAsJsonObject("enchants").entrySet()) {
                    ENCHANTS.put(e.getKey(), strings(e.getValue()));
                }
                o.getAsJsonArray("pools").forEach(p -> POOLS.add(strings(p)));
                o.getAsJsonObject("levels").entrySet().forEach(e -> LEVELS.put(e.getKey(), e.getValue().getAsInt()));
                for (var e : o.getAsJsonObject("recipes").entrySet()) {
                    List<Recipe> list = new ArrayList<>();
                    for (JsonElement r : e.getValue().getAsJsonArray()) {
                        list.add(new Recipe(Math.max(1, r.getAsJsonArray().get(0).getAsInt()), numbers(r.getAsJsonArray().get(1)),
                                r.getAsJsonArray().size() > 2));
                    }
                    RECIPES.put(e.getKey(), list);
                }
                for (var e : o.getAsJsonObject("stars").entrySet()) {
                    List<Map<String, Double>> list = new ArrayList<>();
                    e.getValue().getAsJsonArray().forEach(s -> list.add(numbers(s)));
                    STARS.put(e.getKey(), list);
                }
                for (var e : o.getAsJsonObject("slots").entrySet()) {
                    Map<String, Map<String, Double>> slots = new HashMap<>();
                    e.getValue().getAsJsonObject().entrySet().forEach(s -> slots.put(s.getKey(), numbers(s.getValue())));
                    GEM_SLOTS.put(e.getKey(), slots);
                }
            }
        } catch (Exception e) {
            // broken resource: no recipes, only market prices
        }
        n.putAll(CroesusHelper.ids()); // where a name exists twice, the item that's really traded
        names = Map.copyOf(n);
    }

    private static List<String> strings(JsonElement a) {
        List<String> l = new ArrayList<>();
        a.getAsJsonArray().forEach(e -> l.add(e.getAsString()));
        return l;
    }

    static Map<String, List<Recipe>> recipes() {
        load();
        return RECIPES;
    }

    private static Map<String, Double> numbers(JsonElement o) {
        Map<String, Double> m = new HashMap<>();
        o.getAsJsonObject().entrySet().forEach(e -> m.put(e.getKey(), e.getValue().getAsDouble()));
        return m;
    }

    // ---- prices ----

    /** Loads new prices if they're due (rate limits in {@link LivePrices}) and drops results of old ones. */
    static void refresh() {
        load();
        LivePrices.refreshBazaar();
        if (costVersion != LivePrices.version()) {
            costVersion = LivePrices.version();
            CHEAPEST.clear();
            CRAFT.clear();
        }
    }

    private static Cost auction(String id) {
        if (id.startsWith("ENCHANTMENT_") || id.startsWith("ESSENCE_") || id.startsWith("SHARD_")) {
            return null; // bazaar only
        }
        if (Config.get().itemPricesAuctions && LivePrices.bazaarLoaded()) {
            LivePrices.refreshAuctions();
        }
        Double live = LivePrices.lowestBin(id);
        if (live != null) {
            return new Cost(live, false, true);
        }
        Double old = CroesusHelper.snapshot(id);
        return old == null || old <= 0 ? null : new Cost(old, true, true);
    }

    /** Buying one right now: bazaar instant buy or lowest BIN; null if nobody sells it. */
    static Cost buy(String id) {
        if (id.equals("COIN")) {
            return new Cost(1, false, true);
        }
        double[] bz = LivePrices.bazaar(id);
        if (bz != null) {
            double v = bz[1] > 0 ? bz[1] : bz[0];
            return v > 0 ? new Cost(v, false, true) : null;
        }
        if (!LivePrices.bazaarLoaded()) {
            Double old = CroesusHelper.snapshot(id);
            return old == null || old <= 0 ? null : new Cost(old, true, true);
        }
        return auction(id);
    }

    private static Cost cheapest(String id, Set<String> path) {
        if (CHEAPEST.containsKey(id)) {
            return CHEAPEST.get(id);
        }
        Cost best = buy(id);
        Cost made = craft(id, path);
        if (made != null && made.complete && (best == null || made.value < best.value)) {
            best = made;
        }
        if (best == null && NPC.containsKey(id)) {
            best = new Cost(NPC.get(id), false, true);
        }
        CHEAPEST.put(id, best);
        return best;
    }

    /** Raw craft cost of one, or null without a recipe. */
    static Cost craft(String id) {
        if (!CRAFT.containsKey(id)) {
            CRAFT.put(id, craft(id, new HashSet<>()));
        }
        return CRAFT.get(id);
    }

    /** @param path items being worked out right now, against circles like ingot - block - ingot */
    private static Cost craft(String id, Set<String> path) {
        List<Recipe> list = RECIPES.get(id);
        if (list == null || !path.add(id)) {
            return null;
        }
        Cost best = null;
        for (Recipe r : list) {
            Cost sum = ZERO;
            for (var e : r.in.entrySet()) {
                sum = sum.plus(cheapest(e.getKey(), path), e.getValue());
            }
            Cost one = new Cost(sum.value / r.count, sum.old, sum.complete);
            if (sum.value > 0 && (best == null || one.complete && !best.complete || one.complete == best.complete && one.value < best.value)) {
                best = one;
            }
        }
        path.remove(id);
        return best;
    }

    private static Cost sum(Cost start, Map<String, Double> items) {
        Cost c = start;
        for (var e : items.entrySet()) {
            c = c.plus(buy(e.getKey()), e.getValue());
        }
        return c;
    }

    /** Price of an enchant on an item. */
    private static Cost enchant(String key, int level) {
        String id = "ENCHANTMENT_" + key + "_";
        if (STACKING.contains(key)) {
            return buy(id + 1); // levels up by use
        }
        if (key.equals("EFFICIENCY") && level > 5) {
            return ZERO.plus(buy("SIL_EX"), level - 5);
        }
        Cost direct = buy(id + level);
        if (direct == null && key.equals("LOOTING")) {
            direct = buy("ENCHANTMENT_LOOTING_NEW_" + level);
        }
        // two books make the next level; ultimate books all the way, others only as a stand-in for a missing one
        if (direct == null || key.startsWith("ULTIMATE_")) {
            for (int l = level - 1; l > 0; l--) {
                Cost low = buy(id + l);
                if (low != null) {
                    Cost made = ZERO.plus(low, 1 << (level - l));
                    if (direct == null || made.value < direct.value) {
                        direct = made;
                    }
                }
            }
        }
        // up to V everyone makes them at the enchanting table: nobody trades the book, worth nothing extra
        return direct == null && level <= 5 && LivePrices.inBazaar(id + level) ? ZERO : direct;
    }

    // ---- reading items ----

    static CompoundTag attributes(CustomData data) {
        CompoundTag root = data.copyTag();
        CompoundTag extra = root.getCompoundOrEmpty("ExtraAttributes");
        return extra.isEmpty() ? root : extra;
    }

    private static JsonObject petInfo(CompoundTag tag) {
        try {
            return JsonParser.parseString(tag.getStringOr("petInfo", "{}")).getAsJsonObject();
        } catch (RuntimeException e) {
            return new JsonObject();
        }
    }

    private static String text(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    /** ID as used for prices, or "" (menu buttons, books with several enchants). */
    static String priceId(CompoundTag tag, String name) {
        String id = tag.getStringOr("id", "");
        switch (id) {
            case "PET" -> {
                Matcher m = PET.matcher(name);
                return m.matches() ? LivePrices.petId(m.group(2), text(petInfo(tag), "tier")) : "";
            }
            case "ENCHANTED_BOOK" -> {
                CompoundTag ench = tag.getCompoundOrEmpty("enchantments");
                if (ench.size() != 1) {
                    return "";
                }
                String k = ench.keySet().iterator().next();
                return "ENCHANTMENT_" + k.toUpperCase(Locale.ROOT) + "_" + ench.getIntOr(k, 1);
            }
            case "ATTRIBUTE_SHARD" -> {
                return "SHARD_" + name.replaceAll(" Shard$", "").toUpperCase(Locale.ROOT).replace("'", "").replace(' ', '_');
            }
            default -> {
                return id;
            }
        }
    }

    static Extras extras(CompoundTag tag) {
        String id = tag.getStringOr("id", "");
        Cost enchants = ZERO;
        CompoundTag ench = tag.getCompoundOrEmpty("enchantments");
        if (!id.equals("ENCHANTED_BOOK") || ench.size() > 1) {
            for (String k : ench.keySet()) {
                enchants = enchants.plus(enchant(k.toUpperCase(Locale.ROOT), ench.getIntOr(k, 1)), 1);
            }
        }
        Cost up = ZERO;
        for (var e : COUNTED.entrySet()) {
            int n = tag.getIntOr(e.getKey(), 0);
            if (n > 0) {
                up = up.plus(buy(e.getValue()), n);
            }
        }
        int potato = tag.getIntOr("hot_potato_count", 0);
        if (potato > 0) {
            up = up.plus(buy("HOT_POTATO_BOOK"), Math.min(10, potato));
        }
        if (potato > 10) {
            up = up.plus(buy("FUMING_POTATO_BOOK"), potato - 10);
        }
        if (tag.contains("stats_book")) {
            up = up.plus(buy("BOOK_OF_STATS"), 1);
        }
        for (String k : NAMED) {
            String part = tag.getStringOr(k, "");
            if (!part.isEmpty()) {
                up = up.plus(buy(part.toUpperCase(Locale.ROOT)), 1);
            }
        }
        String enrichment = tag.getStringOr("talisman_enrichment", "");
        if (!enrichment.isEmpty()) {
            up = up.plus(buy("TALISMAN_ENRICHMENT_" + enrichment.toUpperCase(Locale.ROOT)), 1);
        }
        ListTag scrolls = tag.getListOrEmpty("ability_scroll");
        for (int i = 0; i < scrolls.size(); i++) {
            up = up.plus(buy(scrolls.getStringOr(i, "")), 1);
        }
        String stone = STONES.get(tag.getStringOr("modifier", "").toLowerCase(Locale.ROOT));
        if (stone != null) {
            up = up.plus(buy(stone), 1);
        }
        up = stars(up, id, Math.max(tag.getIntOr("upgrade_level", 0), tag.getIntOr("dungeon_item_level", 0)));
        up = gems(up, id, tag.getCompoundOrEmpty("gems"));
        if (id.equals("PET")) {
            JsonObject pet = petInfo(tag);
            String held = text(pet, "heldItem");
            if (!held.isEmpty()) {
                up = up.plus(buy(held), 1);
            }
            String skin = text(pet, "skin");
            if (!skin.isEmpty()) {
                up = up.plus(buy("PET_SKIN_" + skin), 1);
            }
        }
        return new Extras(enchants, up);
    }

    /** Essence (and items) per star; stars above the item's own ones on dungeon items are master stars. */
    private static Cost stars(Cost up, String id, int level) {
        List<Map<String, Double>> costs = STARS.get(id);
        if (costs == null) {
            return up;
        }
        for (int i = 0; i < Math.min(level, costs.size()); i++) {
            up = sum(up, costs.get(i));
        }
        if (costs.size() == 5) {
            for (int i = 5; i < Math.min(level, 10); i++) {
                up = up.plus(buy(MASTER_STARS[i - 5] + "_MASTER_STAR"), 1);
            }
        }
        return up;
    }

    /** {unlocked_slots: [COMBAT_0], COMBAT_0: "FLAWLESS" or {quality}, COMBAT_0_gem: "JASPER"}. */
    private static Cost gems(Cost up, String id, CompoundTag gems) {
        for (String slot : gems.keySet()) {
            if (!GEM_SLOT.matcher(slot).matches()) {
                continue;
            }
            String quality = gems.getStringOr(slot, gems.getCompoundOrEmpty(slot).getStringOr("quality", ""));
            if (!quality.isEmpty()) {
                String type = gems.getStringOr(slot + "_gem", slot.substring(0, slot.lastIndexOf('_')));
                up = up.plus(buy(quality + "_" + type + "_GEM"), 1);
            }
        }
        ListTag open = gems.getListOrEmpty("unlocked_slots");
        for (int i = 0; i < open.size(); i++) {
            Map<String, Double> cost = GEM_SLOTS.getOrDefault(id, Map.of()).get(open.getStringOr(i, ""));
            if (cost != null) {
                up = sum(up, cost);
            }
        }
        return up;
    }

    /** What a stack is worth: bazaar instant sell, else lowest BIN, else craft cost, plus enchants and upgrades. Null = unknown. */
    static Cost worth(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        CompoundTag tag = attributes(data);
        String id = priceId(tag, ItemInfo.name(stack));
        if (tag.getStringOr("id", "").isEmpty()) {
            return null;
        }
        double[] bz = LivePrices.bazaar(id);
        Cost base = bz != null ? new Cost(bz[0], false, true) : id.isEmpty() ? null : buyPet(id, ItemInfo.name(stack));
        if (base == null && !id.isEmpty()) {
            base = craft(id);
        }
        Extras x = extras(tag);
        Cost sum = (base == null ? new Cost(0, false, false) : ZERO.plus(base, stack.getCount())).plus(x.enchants, 1).plus(x.upgrades, 1);
        return sum.value > 0 ? sum : null;
    }

    private static Cost buyPet(String id, String name) {
        Matcher m = PET.matcher(name);
        if (m.matches() && Integer.parseInt(m.group(1)) >= 100) {
            Double p = LivePrices.lowestBin(id + "+100");
            if (p != null) {
                return new Cost(p, false, true);
            }
        }
        return buy(id);
    }

    /** Coins of one piece by its chat name ("Judgement Core", "Enchanted Book (Smite VII)"), without loading anything; 0 = unknown. */
    public static double byName(String name, Component line) {
        Double v = CroesusHelper.worth(name, line);
        return v == null ? 0 : v;
    }

    /** Loads prices because {@code name} just dropped (at most once a minute / every ten minutes). */
    public static void refreshFor(String name) {
        refresh();
        String id = names().get(name.toLowerCase(Locale.ROOT));
        if (Config.get().itemPricesAuctions && LivePrices.bazaarLoaded() && (id == null ? name.startsWith("[Lvl ") : !LivePrices.inBazaar(id))) {
            LivePrices.refreshAuctions();
        }
    }

    /** Estimated value of a stack for other features, 0 = unknown. */
    public static double value(ItemStack stack) {
        load();
        Cost c = worth(stack);
        return c == null ? 0 : c.value;
    }

    /** Bazaar or lowest BIN price of the bare item for the whole stack, 0 = unknown. */
    static double marketValue(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        String id = data == null ? "" : priceId(attributes(data), ItemInfo.name(stack));
        Cost c = id.isEmpty() ? null : buyPet(id, ItemInfo.name(stack));
        return c == null ? 0 : c.value * stack.getCount();
    }

    /** Loads bazaar prices for a price that is on screen now (at most once a minute). */
    public static void refreshPrices() {
        refresh();
    }

    /** Coins for selling one: bazaar instant sell or NPC, whichever is higher; 0 = unknown. */
    public static double sellPrice(String id) {
        load();
        double[] bz = LivePrices.bazaar(id);
        return Math.max(bz == null ? 0 : bz[0], NPC.getOrDefault(id, 0.0));
    }

    /** The bazaar still lists the old hay bale ID, but trades only the new one. */
    static String tradedId(String name) {
        String id = names().get(name.toLowerCase(Locale.ROOT));
        return "ENCHANTED_HAY_BLOCK".equals(id) ? "ENCHANTED_HAY_BALE" : id;
    }

    /** {@link #sellPrice} by item name; without a bazaar or NPC price the lowest BIN, if already loaded. */
    public static double sellPriceByName(String name) {
        String id = tradedId(name);
        if (id == null) {
            return 0;
        }
        double v = sellPrice(id);
        Double bin = v > 0 ? null : LivePrices.lowestBin(id);
        return bin == null ? v : bin;
    }

    /** Coins for buying one by item name; 0 = unknown. */
    public static double buyPrice(String name) {
        String id = tradedId(name);
        Cost c = id == null ? null : buy(id);
        return c == null ? 0 : c.value;
    }

    /** A number stored on the item, e.g. farmed_cultivating; 0 = not there. */
    public static long counter(ItemStack stack, String key) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? 0 : attributes(data).getLongOr(key, 0);
    }

    /** SkyBlock item ID of a stack (raw, e.g. PET), or "". */
    public static String rawId(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? "" : attributes(data).getStringOr("id", "");
    }

    /** An enchant that's missing or not at its highest level. */
    public record Missing(String text, double price) {}

    /** Enchants the item type can have that aren't on it or not maxed, cheapest first. */
    public static List<Missing> missing(ItemStack stack, String type) {
        load();
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        List<String> fits = ENCHANTS.get(type);
        if (data == null || fits == null) {
            return List.of();
        }
        CompoundTag ench = attributes(data).getCompoundOrEmpty("enchantments");
        Map<String, Integer> has = new HashMap<>();
        ench.keySet().forEach(k -> has.put(k.toUpperCase(Locale.ROOT), ench.getIntOr(k, 1)));
        List<Missing> out = new ArrayList<>();
        Set<String> done = new HashSet<>();
        if (has.keySet().stream().noneMatch(k -> k.startsWith("ULTIMATE_")) && fits.stream().anyMatch(k -> k.startsWith("ULTIMATE_"))) {
            out.add(new Missing("an ultimate enchant", 0));
        }
        for (String e : fits) {
            int max = LEVELS.getOrDefault(e, 0);
            Integer level = has.get(e);
            if (max == 0 || !done.add(e) || STACKING.contains(e) && level != null || level == null && e.startsWith("ULTIMATE_")) {
                continue;
            }
            StringBuilder text = new StringBuilder(pretty(e)).append(' ');
            if (level != null) {
                if (level >= max) {
                    continue;
                }
                text.append(level).append(" -> ").append(max);
            } else {
                boolean excluded = false;
                List<String> or = new ArrayList<>();
                for (List<String> pool : POOLS) {
                    if (pool.contains(e)) {
                        excluded |= pool.stream().anyMatch(has::containsKey);
                        pool.stream().filter(p -> !p.startsWith("ULTIMATE_") && !p.equals(e) && fits.contains(p)).forEach(or::add);
                    }
                }
                if (excluded) {
                    continue;
                }
                done.addAll(or); // one line for enchants that exclude each other
                text.append(STACKING.contains(e) ? 1 : max);
                if (!or.isEmpty()) {
                    text.append(" (or ").append(String.join(", ", or.stream().map(ItemPrices::pretty).toList())).append(")");
                }
            }
            Cost c = enchant(e, max);
            out.add(new Missing(text.toString(), c == null ? 0 : c.value));
        }
        out.sort(java.util.Comparator.comparingDouble(Missing::price));
        return out;
    }

    private static String pretty(String id) {
        StringBuilder sb = new StringBuilder();
        for (String w : id.split("_")) {
            sb.append(sb.isEmpty() ? "" : " ").append(w.charAt(0)).append(w.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    // ---- tooltip ----

    private static List<Component> build(ItemStack stack, CustomData data) {
        Config c = Config.get();
        List<Component> out = new ArrayList<>();
        CompoundTag tag = attributes(data);
        String rawId = tag.getStringOr("id", "");
        if (rawId.isEmpty()) {
            return out;
        }
        String name = ItemInfo.name(stack);
        if (c.itemPrices) {
            String id = priceId(tag, name);
            Cost base = id.isEmpty() ? null : market(out, id, name, stack.getCount());
            if (c.itemPricesExtras) {
                Extras x = extras(tag);
                if (x.enchants.value > 0) {
                    out.add(line("Enchants", x.enchants));
                }
                if (x.upgrades.value > 0) {
                    out.add(line("Upgrades", x.upgrades));
                }
                double extra = x.enchants.value + x.upgrades.value;
                Cost craft = c.itemPricesCraft && !id.isEmpty() ? craft(id) : null;
                Cost start = craft != null ? craft : base;
                if (extra > 0 && start != null) {
                    out.add(line(craft != null ? "Craft + extras" : "Price + extras", start.plus(x.enchants, 1).plus(x.upgrades, 1)));
                }
            }
        }
        long time = tag.getLongOr("timestamp", 0);
        if (c.itemObtained && time > 1_500_000_000_000L) {
            out.add(Component.literal("\u00a78Obtained: \u00a77" + DATE.format(Instant.ofEpochMilli(time))));
        }
        return out;
    }

    /** Price lines for an ID (item list). */
    public static List<Component> lines(String id) {
        List<Component> out = new ArrayList<>();
        if (Config.get().itemPrices && ScoreboardUtil.inSkyblock()) {
            refresh();
            market(out, id, "", 1);
        }
        return out;
    }

    /** Bazaar / lowest BIN, raw craft and NPC lines; returns the price of one. */
    private static Cost market(List<Component> out, String id, String name, int count) {
        double[] bz = LivePrices.bazaar(id);
        Cost base;
        if (bz != null) {
            base = buy(id);
            out.add(Component.literal("\u00a76Bazaar: \u00a77buy \u00a7e" + coins(bz[1]) + " \u00a77sell \u00a7e" + coins(bz[0])));
            if (count > 1) {
                out.add(Component.literal("  \u00a78x" + count + ": \u00a77buy \u00a7e" + coins(bz[1] * count) + " \u00a77sell \u00a7e" + coins(bz[0] * count)));
            }
        } else {
            base = buyPet(id, name);
            if (base != null) {
                out.add(line(LivePrices.bazaarLoaded() ? "Lowest BIN" : "Price", base));
            } else if (LivePrices.auctionsLoading()) {
                out.add(Component.literal("\u00a76Lowest BIN: \u00a78loading..."));
            }
        }
        if (Config.get().itemPricesCraft) {
            Cost craft = craft(id);
            if (craft != null) {
                out.add(line("Raw craft", craft));
            }
        }
        Double npc = NPC.get(id);
        if (npc != null) {
            out.add(Component.literal("\u00a76NPC: \u00a7e" + coins(npc * count) + (count > 1 ? " \u00a78(x" + count + ")" : "")));
        }
        return base;
    }

    private static Component line(String label, Cost c) {
        return Component.literal("\u00a76" + label + ": \u00a7e" + show(c));
    }

    static String show(Cost c) {
        return (c.old ? "\u00a76~\u00a7e" : "") + coins(c.value) + (c.complete ? "" : " \u00a77+ ?");
    }

    /** Small prices exactly, big ones like "12.34M" / "1.05B". */
    public static String coins(double v) {
        if (v <= 0) {
            return "-";
        }
        if (v < 100) {
            return String.format(Locale.ROOT, "%.1f", v);
        }
        if (v < 100_000) {
            return String.format(Locale.ROOT, "%,.0f", v);
        }
        return v >= 1e9 ? String.format(Locale.ROOT, "%.2fB", v / 1e9) : CroesusHelper.coins(v);
    }

    // ---- "Look up price" key ----

    /** Sends /bz or /ahs with the hovered item's name, the same as typing it. */
    public static boolean lookup(Slot slot) {
        Minecraft mc = Minecraft.getInstance();
        CustomData data = slot == null ? null : slot.getItem().get(DataComponents.CUSTOM_DATA);
        if (data == null || Settings.uiOnly() || mc.getConnection() == null || !ScoreboardUtil.inSkyblock()) {
            return false;
        }
        CompoundTag tag = attributes(data);
        String name = ItemInfo.name(slot.getItem());
        String id = priceId(tag, name);
        if (id.isEmpty()) {
            return false;
        }
        refresh();
        if (id.startsWith("ENCHANTMENT_")) {
            // "ENCHANTMENT_ULTIMATE_WISE_5" -> "ultimate wise"
            name = id.substring(12, id.lastIndexOf('_')).toLowerCase(Locale.ROOT).replace('_', ' ');
            mc.getConnection().sendCommand("bz " + name);
            return true;
        }
        boolean bazaar = LivePrices.bazaarLoaded() ? LivePrices.inBazaar(id) : slot.getItem().getMaxStackSize() > 1;
        Matcher pet = PET.matcher(name);
        if (pet.matches()) {
            name = pet.group(2);
        } else if (!bazaar) {
            // without reforge and stars: the item's plain name
            for (var e : names().entrySet()) {
                if (e.getValue().equals(id) && name.toLowerCase(Locale.ROOT).contains(e.getKey())) {
                    name = e.getKey();
                    break;
                }
            }
        }
        name = name.replaceAll("[^A-Za-z0-9'\\- ]", "").trim();
        mc.getConnection().sendCommand((bazaar ? "bz " : "ahs ") + name);
        return true;
    }
}
