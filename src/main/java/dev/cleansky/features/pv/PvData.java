package dev.cleansky.features.pv;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The detail tabs of the Profile Viewer, read lazily from one profile member of the API answer: item containers,
 * pets, dungeon floors, mining. Not in the original. Pet levels use the NEU repo's pet XP tables (MIT, bundled).
 */
final class PvData {
    /** A container to show as a 9-wide grid. */
    record Container(String name, ItemStack icon, List<ItemData.PvItem> items) {}

    record Pet(String name, String tier, int level, double exp, double toNext, double progress, boolean active, String held, ItemStack icon) {}

    /** Floor 0..7: completions, best score, fastest S+ (ms, 0 = none). */
    record Floor(String name, int runs, int best, long sPlus, long s) {}

    private static JsonObject pets;

    private final JsonObject m;
    private List<Container> containers;
    private List<Pet> petList;
    private ItemData.PvItem[] gear;
    private double[] miningCache;

    PvData(JsonObject member) {
        this.m = member;
    }

    static JsonObject obj(JsonObject o, String... path) {
        JsonObject cur = o;
        for (String p : path) {
            if (cur == null || !cur.has(p) || !cur.get(p).isJsonObject()) {
                return null;
            }
            cur = cur.getAsJsonObject(p);
        }
        return cur;
    }

    static double num(JsonObject o, String key) {
        if (o == null || !o.has(key) || !o.get(key).isJsonPrimitive()) {
            return 0;
        }
        try {
            return o.get(key).getAsDouble();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static String str(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    boolean inventoryApi() {
        return obj(m, "inventory") != null;
    }

    // ---------------------------------------------------------------- containers

    List<Container> containers() {
        if (containers != null) {
            return containers;
        }
        List<Container> out = new ArrayList<>();
        JsonObject inv = obj(m, "inventory");
        if (inv != null) {
            List<ItemData.PvItem> main = data(inv, "inv_contents");
            if (!main.isEmpty()) {
                // like the real inventory: rows 1-3 first, the hotbar below
                List<ItemData.PvItem> ordered = new ArrayList<>();
                for (int i = 9; i < main.size(); i++) {
                    ordered.add(main.get(i));
                }
                for (int i = 0; i < Math.min(9, main.size()); i++) {
                    ordered.add(main.get(i));
                }
                out.add(new Container("Inventory", new ItemStack(Items.CHEST), ordered));
            }
            List<ItemData.PvItem> gear = new ArrayList<>(data(inv, "inv_armor"));
            java.util.Collections.reverse(gear); // API: boots first
            List<ItemData.PvItem> equip = data(inv, "equipment_contents");
            if (!gear.isEmpty() || !equip.isEmpty()) {
                List<ItemData.PvItem> both = new ArrayList<>(gear);
                while (both.size() < 9) {
                    both.add(null);
                }
                both.addAll(equip);
                out.add(new Container("Armor & Equipment", new ItemStack(Items.DIAMOND_CHESTPLATE), both));
            }
            add(out, "Ender Chest", new ItemStack(Items.ENDER_CHEST), data(inv, "ender_chest_contents"));
            JsonObject bps = obj(inv, "backpack_contents");
            JsonObject bpIcons = obj(inv, "backpack_icons");
            if (bps != null) {
                List<String> keys = new ArrayList<>(bps.keySet());
                keys.sort((a, b) -> Integer.compare(parse(a), parse(b)));
                for (String k : keys) {
                    List<ItemData.PvItem> icon = data(bpIcons, k);
                    ItemStack st = !icon.isEmpty() && icon.get(0) != null ? icon.get(0).stack().copy() : new ItemStack(Items.BUNDLE);
                    st.setCount(Math.min(99, parse(k) + 1));
                    add(out, "Backpack " + (parse(k) + 1), st, data(bps, k));
                }
            }
            add(out, "Wardrobe", new ItemStack(Items.ARMOR_STAND), data(inv, "wardrobe_contents"));
            JsonObject bags = obj(inv, "bag_contents");
            add(out, "Accessory Bag", new ItemStack(Items.GOLD_NUGGET), data(bags, "talisman_bag"));
            add(out, "Personal Vault", new ItemStack(Items.IRON_BLOCK), data(inv, "personal_vault_contents"));
            add(out, "Quiver", new ItemStack(Items.ARROW), data(bags, "quiver"));
            add(out, "Potion Bag", new ItemStack(Items.GLASS_BOTTLE), data(bags, "potion_bag"));
            add(out, "Fishing Bag", new ItemStack(Items.FISHING_ROD), data(bags, "fishing_bag"));
            add(out, "Sacks", new ItemStack(Items.HOPPER), data(bags, "sacks_bag"));
        }
        containers = out;
        return out;
    }

    /** Helmet, chestplate, leggings, boots, then the four equipment pieces; null = empty slot. */
    ItemData.PvItem[] gear() {
        if (gear == null) {
            ItemData.PvItem[] out = new ItemData.PvItem[8];
            JsonObject inv = obj(m, "inventory");
            List<ItemData.PvItem> armor = data(inv, "inv_armor"); // boots first
            List<ItemData.PvItem> equip = data(inv, "equipment_contents");
            for (int i = 0; i < 4; i++) {
                out[i] = 3 - i < armor.size() ? armor.get(3 - i) : null;
                out[4 + i] = i < equip.size() ? equip.get(i) : null;
            }
            gear = out;
        }
        return gear;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 99;
        }
    }

    private static void add(List<Container> out, String name, ItemStack icon, List<ItemData.PvItem> items) {
        if (items.stream().anyMatch(java.util.Objects::nonNull)) {
            out.add(new Container(name, icon, items));
        }
    }

    private static List<ItemData.PvItem> data(JsonObject parent, String key) {
        JsonObject o = obj(parent, key);
        return o == null ? List.of() : ItemData.decode(str(o, "data"));
    }

    // ---------------------------------------------------------------- pets

    private static JsonObject petTables() {
        if (pets == null) {
            try (InputStream in = PvData.class.getResourceAsStream("/assets/cleansky/pets.json")) {
                pets = in == null ? new JsonObject() : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (Exception e) {
                pets = new JsonObject();
            }
        }
        return pets;
    }

    private static final String[] TIERS = {"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC"};

    List<Pet> pets() {
        if (petList != null) {
            return petList;
        }
        List<Pet> out = new ArrayList<>();
        JsonObject pd = obj(m, "pets_data");
        JsonArray arr = pd != null && pd.has("pets") && pd.get("pets").isJsonArray() ? pd.getAsJsonArray("pets") : new JsonArray();
        JsonObject t = petTables();
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject p = el.getAsJsonObject();
            String type = str(p, "type");
            String tier = str(p, "tier");
            String held = str(p, "heldItem");
            if (held.equals("PET_ITEM_TIER_BOOST") && !tier.equals("MYTHIC")) {
                int i = java.util.Arrays.asList(TIERS).indexOf(tier);
                if (i >= 0 && i + 1 < TIERS.length) {
                    tier = TIERS[i + 1];
                }
            }
            double exp = num(p, "exp");
            double[] lvl = level(t, type, tier, exp);
            String name = t.has("names") && t.getAsJsonObject("names").has(type)
                    ? t.getAsJsonObject("names").get(type).getAsString() : title(type);
            String skin = t.has("skins") && t.getAsJsonObject("skins").has(type) ? t.getAsJsonObject("skins").get(type).getAsString() : null;
            String colored = color(tier) + name;
            ItemStack icon = skin != null ? ItemData.head(skin, colored) : new ItemStack(net.minecraft.world.item.Items.BONE);
            out.add(new Pet(name, tier, (int) lvl[0], exp, lvl[1], lvl[2], p.has("active") && p.get("active").getAsBoolean(),
                    held.isEmpty() ? "" : title(held.replace("PET_ITEM_", "")), icon));
        }
        out.sort((a, b) -> {
            if (a.active() != b.active()) {
                return a.active() ? -1 : 1;
            }
            int ta = java.util.Arrays.asList(TIERS).indexOf(a.tier());
            int tb = java.util.Arrays.asList(TIERS).indexOf(b.tier());
            return ta != tb ? Integer.compare(tb, ta) : Integer.compare(b.level(), a.level());
        });
        petList = out;
        return out;
    }

    /** {level, xp still needed for the next level (0 at max), progress to it 0-1} */
    private static double[] level(JsonObject t, String type, String tier, double exp) {
        if (!t.has("pet_levels")) {
            return new double[] {1, 0, 0};
        }
        int offset = t.has("pet_rarity_offset") && t.getAsJsonObject("pet_rarity_offset").has(tier)
                ? t.getAsJsonObject("pet_rarity_offset").get(tier).getAsInt() : 0;
        JsonArray base = t.getAsJsonArray("pet_levels");
        List<Double> steps = new ArrayList<>();
        for (int i = offset; i < Math.min(base.size(), offset + 99); i++) {
            steps.add(base.get(i).getAsDouble());
        }
        int max = 100;
        JsonObject custom = obj(t, "custom_pet_leveling", type);
        if (custom != null) {
            if (custom.has("pet_levels")) {
                List<Double> extra = new ArrayList<>();
                for (JsonElement e : custom.getAsJsonArray("pet_levels")) {
                    extra.add(e.getAsDouble());
                }
                if ((int) num(custom, "type") == 1) {
                    steps.addAll(extra);
                } else {
                    steps = extra;
                }
            }
            if (custom.has("max_level")) {
                max = custom.get("max_level").getAsInt();
            }
        }
        int level = 1;
        for (double need : steps) {
            if (level >= max || exp < need) {
                return new double[] {level, level >= max ? 0 : need - exp, level >= max ? 1 : exp / need};
            }
            exp -= need;
            level++;
        }
        return new double[] {Math.min(level, max), 0, 1};
    }

    static String title(String id) {
        StringBuilder b = new StringBuilder();
        for (String w : id.toLowerCase(Locale.ROOT).split("_")) {
            if (!w.isEmpty()) {
                b.append(b.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
        }
        return b.toString();
    }

    static String color(String tier) {
        return switch (tier) {
            case "UNCOMMON" -> "\u00a7a";
            case "RARE" -> "\u00a79";
            case "EPIC" -> "\u00a75";
            case "LEGENDARY" -> "\u00a76";
            case "MYTHIC" -> "\u00a7d";
            default -> "\u00a7f";
        };
    }

    // ---------------------------------------------------------------- dungeons, mining, misc

    List<Floor> floors(boolean master) {
        List<Floor> out = new ArrayList<>();
        JsonObject d = obj(m, "dungeons", "dungeon_types", master ? "master_catacombs" : "catacombs");
        for (int f = master ? 1 : 0; f <= 7; f++) {
            String k = String.valueOf(f);
            out.add(new Floor(f == 0 ? "Entrance" : (master ? "M" : "F") + f,
                    (int) num(obj(d, "tier_completions"), k), (int) num(obj(d, "best_score"), k),
                    (long) num(obj(d, "fastest_time_s_plus"), k), (long) num(obj(d, "fastest_time_s"), k)));
        }
        return out;
    }

    int secrets() {
        return (int) num(obj(m, "dungeons"), "secrets");
    }

    /** {hotm level, mithril, gemstone, glacite} (powder = current + spent). */
    double[] mining() {
        if (miningCache == null) {
            miningCache = readMining();
        }
        return miningCache;
    }

    private double[] readMining() {
        JsonObject c = obj(m, "mining_core");
        double xp = num(c, "experience");
        int lvl = 1;
        JsonObject lv = Leveling.table();
        if (lv.has("HOTM")) {
            JsonArray a = lv.getAsJsonArray("HOTM");
            lvl = 0;
            for (JsonElement e : a) {
                if (xp >= e.getAsDouble()) {
                    lvl++;
                }
            }
        }
        return new double[] {Math.max(1, lvl),
                num(c, "powder_mithril") + num(c, "powder_spent_mithril"),
                num(c, "powder_gemstone") + num(c, "powder_spent_gemstone"),
                num(c, "powder_glacite") + num(c, "powder_spent_glacite")};
    }

    int magicalPower() {
        return (int) num(obj(m, "accessory_bag_storage"), "highest_magical_power");
    }

    /** Kills per tier (T1..T5) of one slayer. */
    int[] slayerKills(String boss) {
        JsonObject b = obj(m, "slayer", "slayer_bosses", boss);
        int[] k = new int[5];
        for (int i = 0; i < 5; i++) {
            k[i] = (int) num(b, "boss_kills_tier_" + i);
        }
        return k;
    }
}
