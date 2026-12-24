package dev.cleansky.features.prices;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.Extras;
import dev.cleansky.features.inventory.ItemList;
import dev.cleansky.gui.ListScreen;
import dev.cleansky.gui.ListScreen.Row;
import dev.cleansky.gui.MovableHud;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Craft planner (user request, <b>not in the original</b>): {@code /cs plan [amount] <item>} shows the recipe tree, what you already
 * have ({@link Stock}) and what is missing with its price; the missing list can stay on screen as a HUD. It buys and crafts nothing.
 * Simplified: with several recipes the first one is used; things on the bazaar can be bought or broken down (switch in the list).
 */
public final class Planner {
    private static final int DEPTH = 12;
    private static boolean raw;
    private static List<String> hud = List.of();
    private static int ticks;

    private Planner() {}

    public static void init() {
        Stock.init();
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++ticks % 40 != 0) {
                return;
            }
            Extras x = Extras.get();
            if (mc.player == null || !Config.get().planHud || x.plan.isEmpty()) {
                hud = List.of();
                return;
            }
            ItemPrices.refresh();
            Map<String, Double> missing = new LinkedHashMap<>();
            need(x.plan, x.planAmount, 0, Stock.all(), new HashSet<>(), missing, null);
            List<String> out = new ArrayList<>();
            out.add("\u00a7b\u00a7l" + name(x.plan));
            sorted(missing).stream().limit(8).forEach(e -> out.add("\u00a7f" + name(e.getKey()) + " \u00a77x" + number(e.getValue())));
            if (missing.isEmpty()) {
                out.add("\u00a7aYou have everything");
            } else if (missing.size() > 8) {
                out.add("\u00a78+" + (missing.size() - 8) + " more");
            }
            hud = out;
        });
        MovableHud.register("plan", "Craft plan", (gw, gh) -> new int[] {gw - 164, 76, 160, 100}, (ctx, delta) -> {
            for (int i = 0; i < hud.size(); i++) {
                ctx.text(Minecraft.getInstance().font, hud.get(i), ctx.guiWidth() - 164, 76 + i * 10, 0xFFFFFFFF);
            }
        });
    }

    static String name(String id) {
        var n = ItemList.displayName(id);
        String text = n == null ? id.replace('_', ' ').toLowerCase(Locale.ROOT) : n.getString();
        return text.replaceAll("\u00a7.", "");
    }

    private static String number(double n) {
        return String.format(Locale.ROOT, "%,.0f", Math.ceil(n));
    }

    private static double price(String id, double n) {
        ItemPrices.Cost c = ItemPrices.buy(id);
        return c == null ? 0 : c.value() * n;
    }

    private static List<Map.Entry<String, Double>> sorted(Map<String, Double> missing) {
        return missing.entrySet().stream().sorted((a, b) -> Double.compare(price(b.getKey(), b.getValue()), price(a.getKey(), a.getValue()))).toList();
    }

    /** Takes what is in stock, breaks the rest down. {@code rows} (may be null) gets the tree. */
    static void need(String id, double n, int depth, Map<String, Double> stock, Set<String> path, Map<String, Double> missing, List<Row> rows) {
        double have = depth == 0 ? 0 : Math.min(n, stock.getOrDefault(id, 0.0));
        if (have > 0) {
            stock.merge(id, -have, Double::sum);
        }
        double rest = n - have;
        List<ItemPrices.Recipe> recipes = ItemPrices.recipes().getOrDefault(id, List.of());
        boolean stop = depth > 0 && !raw && LivePrices.bazaar(id) != null;
        boolean craft = rest > 0 && depth < DEPTH && !recipes.isEmpty() && !stop && !path.contains(id);
        if (rows != null) {
            String color = rest <= 0 ? "\u00a7a\u2714 " : craft ? "\u00a7f" : "\u00a7c";
            rows.add(new Row(ItemList.stackFor(id), "  ".repeat(depth) + color + name(id) + " \u00a77x" + number(n), "",
                    have > 0 && rest > 0 ? "\u00a77have " + number(have) : rest > 0 && !craft && price(id, rest) > 0 ? "\u00a7e" + ItemPrices.coins(price(id, rest)) : "", null));
        }
        if (rest <= 0) {
            return;
        }
        if (!craft) {
            missing.merge(id, rest, Double::sum);
            return;
        }
        ItemPrices.Recipe r = recipes.getFirst();
        double times = Math.ceil(rest / r.count());
        path.add(id);
        r.in().forEach((part, amount) -> {
            if (!part.equals("COIN")) {
                need(part, amount * times, depth + 1, stock, path, missing, rows);
            }
        });
        path.remove(id);
    }

    public static void command(String input) {
        String text = input.trim();
        int amount = 1;
        String[] p = text.split(" ", 2);
        if (p.length == 2 && p[0].matches("\\d{1,6}")) {
            amount = Math.max(1, Integer.parseInt(p[0]));
            text = p[1].trim();
        }
        if (text.equalsIgnoreCase("clear")) {
            Extras.get().plan = "";
            Extras.changed();
            Chat.info("\u00a77Craft plan cleared.");
            return;
        }
        String id = find(text);
        if (id == null) {
            Chat.info("\u00a7cNo craftable item found for \"" + text + "\".");
            return;
        }
        Extras.get().plan = id;
        Extras.get().planAmount = amount;
        Extras.changed();
        open();
    }

    /** Exact name first, else the shortest craftable name that contains the text. */
    static String find(String text) {
        String q = text.toLowerCase(Locale.ROOT);
        String exact = ItemPrices.names().get(q);
        if (exact != null && ItemPrices.recipes().containsKey(exact)) {
            return exact;
        }
        return ItemPrices.names().entrySet().stream().filter(e -> e.getKey().contains(q) && ItemPrices.recipes().containsKey(e.getValue()))
                .min(java.util.Comparator.comparingInt((Map.Entry<String, String> e) -> e.getKey().length()).thenComparing(Map.Entry::getKey))
                .map(Map.Entry::getValue).orElse(null);
    }

    public static void open() {
        if (Extras.get().plan.isEmpty()) {
            Chat.info("\u00a77No plan yet. \u00a7f/cs plan [amount] <item>");
            return;
        }
        ListScreen.open("Craft plan", "Known stock: inventory, sacks and storage you have opened (needs \"Storage search\").", Planner::rows);
    }

    private static List<Row> rows() {
        ItemPrices.refresh();
        Extras x = Extras.get();
        Map<String, Double> missing = new LinkedHashMap<>();
        List<Row> tree = new ArrayList<>();
        need(x.plan, x.planAmount, 0, Stock.all(), new HashSet<>(), missing, tree);
        List<Row> out = new ArrayList<>();
        out.add(new Row(null, raw ? "\u00a7e\u25b6 Down to raw materials" : "\u00a7e\u25b6 Buy bazaar items", "\u00a78Click to switch", "", () -> raw = !raw));
        double sum = 0;
        for (var e : missing.entrySet()) {
            sum += price(e.getKey(), e.getValue());
        }
        out.add(new Row(null, missing.isEmpty() ? "\u00a7aYou have everything" : "\u00a7c\u00a7lMissing", "", sum > 0 ? "\u00a7e" + ItemPrices.coins(sum) : "", null));
        for (var e : sorted(missing)) {
            double v = price(e.getKey(), e.getValue());
            out.add(new Row(ItemList.stackFor(e.getKey()), "\u00a7f" + name(e.getKey()) + " \u00a77x" + number(e.getValue()), "", v > 0 ? "\u00a7e" + ItemPrices.coins(v) : "\u00a78no price", null));
        }
        out.add(new Row(null, "\u00a7a\u00a7lRecipe", "", "", null));
        out.addAll(tree);
        return out;
    }
}
