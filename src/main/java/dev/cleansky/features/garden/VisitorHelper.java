package dev.cleansky.features.garden;

import dev.cleansky.Config;
import dev.cleansky.features.prices.ItemPrices;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.gui.Theme;
import dev.cleansky.util.Island;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Garden visitors (user request, <b>not in the original</b>): next to a visitor's menu what the wanted items cost, what you get for it
 * and the price per copper; plus a shopping list of all visitors you talked to, as long as the tab list still names them.
 * Only shows something, accepts and buys nothing.
 */
public final class VisitorHelper {
    private static final int INFO = 13;
    private static final int OFFER = 29;
    private static final Pattern WANTED = Pattern.compile("^(.+?)(?: x([\\d,]+))?$");
    private static final Pattern REWARD = Pattern.compile("^\\+([\\d,.]+)([kKmM]?) (.+)$");
    private static final Pattern VISITORS = Pattern.compile("^Visitors: \\((\\d+)\\)");

    /** @param items name -> amount @param rewards lines as shown */
    record Offer(Map<String, Integer> items, List<String> rewards, double copper) {}

    private static final Map<String, Offer> open = new LinkedHashMap<>();
    private static final Map<String, Integer> missingFor = new LinkedHashMap<>();
    private static int ticks;

    private VisitorHelper() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> s) {
                ScreenEvents.afterExtract(screen).register((x, g, mx, my, delta) -> {
                    if (Config.get().visitorHelper && Island.is("Garden")) {
                        draw(g, s);
                    }
                });
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++ticks % 20 == 0 && Island.is("Garden")) {
                forget(TabList.lines());
            }
        });
        MovableHud.register("visitors", "Visitor shopping list", (gw, gh) -> new int[] {gw - 164, 60, 160, 60}, (ctx, delta) -> {
            if (!Config.get().visitorList || open.isEmpty() || !Island.is("Garden") && !Island.is("Hub")) {
                return;
            }
            int x = ctx.guiWidth() - 164;
            int y = 60;
            var font = Minecraft.getInstance().font;
            ctx.text(font, "\u00a7a\u00a7lVisitors want", x, y, 0xFFFFFFFF);
            for (var e : total().entrySet()) {
                y += 10;
                int have = have(e.getKey());
                ctx.text(font, (have >= e.getValue() ? "\u00a7a\u2714 " : "\u00a7f") + e.getKey() + " \u00a77"
                        + (have > 0 && have < e.getValue() ? have + "/" : "x") + e.getValue(), x, y, 0xFFFFFFFF);
            }
        });
    }

    /** Visitors that left or were served drop out. The tab list shows all of them, but may be missing for a moment. */
    static void forget(List<String> tab) {
        if (tab.stream().noneMatch(l -> VISITORS.matcher(l.trim()).find())) {
            return;
        }
        open.keySet().removeIf(name -> {
            boolean there = tab.stream().anyMatch(l -> l.trim().startsWith(name));
            return !there && missingFor.merge(name, 1, Integer::sum) >= 3;
        });
        missingFor.keySet().removeIf(name -> !open.containsKey(name) || tab.stream().anyMatch(l -> l.trim().startsWith(name)));
    }

    private static Map<String, Integer> total() {
        Map<String, Integer> out = new LinkedHashMap<>();
        open.values().forEach(o -> o.items.forEach((name, n) -> out.merge(name, n, Integer::sum)));
        return out;
    }

    /** How many of it are in your inventory (sacks can't be seen). */
    private static int have(String name) {
        var p = Minecraft.getInstance().player;
        int n = 0;
        for (int i = 0; p != null && i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!s.isEmpty() && plain(s.getHoverName()).equals(name)) {
                n += s.getCount();
            }
        }
        return n;
    }

    private static String plain(Component c) {
        return c.getString().replaceAll("\u00a7.", "").trim();
    }

    private static List<String> lore(ItemStack stack) {
        var lore = stack.get(DataComponents.LORE);
        return lore == null ? List.of() : lore.lines().stream().map(VisitorHelper::plain).toList();
    }

    /** "Items Required:", the items, an empty line, "Rewards:", the rewards. Null if this isn't an offer. */
    static Offer parse(List<String> lore) {
        Map<String, Integer> items = new LinkedHashMap<>();
        List<String> rewards = new ArrayList<>();
        double copper = 0;
        int part = 0;
        for (String l : lore) {
            if (l.startsWith("Items Required")) {
                part = 1;
            } else if (l.startsWith("Rewards")) {
                part = 2;
            } else if (l.isEmpty()) {
                part = part == 2 && !rewards.isEmpty() ? 3 : part == 1 ? 0 : part;
            } else if (part == 1) {
                Matcher m = WANTED.matcher(l);
                if (m.matches()) {
                    items.merge(m.group(1), m.group(2) == null ? 1 : Integer.parseInt(m.group(2).replace(",", "")), Integer::sum);
                }
            } else if (part == 2) {
                rewards.add(l);
                Matcher m = REWARD.matcher(l);
                if (m.matches() && m.group(3).equals("Copper")) {
                    copper = number(m);
                }
            }
        }
        return items.isEmpty() ? null : new Offer(items, rewards, copper);
    }

    private static double number(Matcher m) {
        double v = Double.parseDouble(m.group(1).replace(",", ""));
        return switch (m.group(2).toLowerCase(Locale.ROOT)) {
            case "k" -> v * 1000;
            case "m" -> v * 1_000_000;
            default -> v;
        };
    }

    private static void draw(GuiGraphicsExtractor g, AbstractContainerScreen<?> s) {
        var slots = s.getMenu().slots;
        if (slots.size() <= OFFER || lore(slots.get(INFO).getItem()).stream().noneMatch(l -> l.startsWith("Times Visited"))) {
            return;
        }
        Offer offer = parse(lore(slots.get(OFFER).getItem()));
        if (offer == null) {
            return;
        }
        open.put(plain(slots.get(INFO).getItem().getHoverName()), offer);
        ItemPrices.refreshPrices();

        List<String> out = new ArrayList<>();
        double cost = 0;
        boolean complete = true;
        out.add("\u00a7a\u00a7lVisitor");
        for (var e : offer.items.entrySet()) {
            double one = ItemPrices.buyPrice(e.getKey());
            complete &= one > 0;
            cost += one * e.getValue();
            out.add("\u00a7f" + e.getKey() + " \u00a77x" + e.getValue() + " \u00a7e" + (one > 0 ? ItemPrices.coins(one * e.getValue()) : "?"));
        }
        double gain = 0;
        for (String r : offer.rewards) {
            Matcher m = REWARD.matcher(r);
            Matcher item = WANTED.matcher(r);
            if (!m.matches() && item.matches()) {
                double one = ItemPrices.sellPriceByName(item.group(1));
                if (one > 0) {
                    double v = one * (item.group(2) == null ? 1 : Integer.parseInt(item.group(2).replace(",", "")));
                    gain += v;
                    out.add("\u00a7b" + r + " \u00a7a+" + ItemPrices.coins(v));
                } else {
                    out.add("\u00a7b" + r + " \u00a78(no price)");
                }
            }
        }
        out.add("\u00a77Cost: \u00a7e" + ItemPrices.coins(cost) + (complete ? "" : " \u00a77+ ?"));
        if (offer.copper > 0 && complete) {
            double net = cost - gain;
            out.add("\u00a77Copper: \u00a7c" + Math.round(offer.copper) + " \u00a77(" + (net > 0 ? "\u00a7e" + ItemPrices.coins(net / offer.copper) + " \u00a77each)" : "\u00a7afree\u00a77)"));
        }
        if (gain > 0 && complete) {
            out.add(gain >= cost ? "\u00a7aProfit: " + ItemPrices.coins(gain - cost) : "\u00a7cItems don't cover " + ItemPrices.coins(cost - gain));
        }

        var font = Minecraft.getInstance().font;
        int w = out.stream().mapToInt(font::width).max().orElse(0) + 12;
        int x = Math.max(2, (s.width - 176) / 2 - 8 - w);
        int y = Math.max(4, (s.height - 166) / 2);
        g.nextStratum();
        g.fill(x, y, x + w, y + 10 + out.size() * 10, Theme.PANEL_BG);
        g.outline(x, y, w, 10 + out.size() * 10, Theme.PANEL_BORDER);
        for (int i = 0; i < out.size(); i++) {
            g.text(font, out.get(i), x + 6, y + 6 + i * 10, 0xFFFFFFFF);
        }
    }
}
