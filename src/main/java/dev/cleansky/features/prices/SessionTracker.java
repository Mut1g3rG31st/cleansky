package dev.cleansky.features.prices;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.Island;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Coins per hour, whatever you do (user request, <b>not in the original</b>): purse, items picked up, items that went into sacks and
 * dungeon chest profit, per island. Items count with the bazaar instant sell or NPC price, else the lowest BIN if it is loaded.
 *
 * <p>What changes while a menu is open or shortly after (shops, bazaar, storage) doesn't count. Limits: sacks need Hypixel's sack messages
 * in chat, and only the time in which something came in (up to 2 minutes break) counts.
 */
public final class SessionTracker {
    private static final Pattern PURSE = Pattern.compile("^(?:Purse|Piggy): ([\\d,.]+)");
    private static final Pattern SACK = Pattern.compile("([+-][\\d,]+) (.+?) \\([^)]*Sack[^)]*\\)");
    private static final int SETTLE = 40;
    private static final int BREAK = 2400;

    private static final Map<String, Double> income = new LinkedHashMap<>();
    private static Map<String, Integer> items;
    private static double purse = -1;
    private static long ticks;
    private static int idle = BREAK;
    private static int settle = SETTLE;
    private static Object world;
    private static Object chest;

    private SessionTracker() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(SessionTracker::tick);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && Config.get().sessionHud && message.getString().startsWith("[Sacks]")) {
                sacks(message);
            }
        });
        MovableHud.register("session", "Coins per hour", (gw, gh) -> new int[] {gw - 134, gh - 54, 130, 50}, (ctx, delta) -> {
            if (!Config.get().sessionHud || !ScoreboardUtil.inSkyblock() || income.isEmpty()) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int x = ctx.guiWidth() - 134;
            int y = ctx.guiHeight() - 54;
            double sum = income.values().stream().mapToDouble(v -> v).sum();
            ctx.text(font, "\u00a76\u00a7lSession \u00a77" + ticks / 1200 + " min", x, y, 0xFFFFFFFF);
            ctx.text(font, "\u00a7e" + coins(sum) + (ticks > 1200 ? " \u00a77(" + coins(sum * 72_000 / ticks) + "/h)" : ""), x, y + 10, 0xFFFFFFFF);
            for (var e : income.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue())).limit(3).toList()) {
                y += 10;
                ctx.text(font, "\u00a77" + e.getKey() + ": \u00a7f" + coins(e.getValue()), x, y + 10, 0xFFFFFFFF);
            }
        });
    }

    private static String coins(double v) {
        return v < 0 ? "-" + ItemPrices.coins(-v) : v == 0 ? "0" : ItemPrices.coins(v);
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || !Config.get().sessionHud || !ScoreboardUtil.inSkyblock()) {
            items = null;
            purse = -1;
            return;
        }
        if (idle++ < BREAK) {
            ticks++;
        }
        if (mc.level != world || mc.gui.screen() != null || !mc.player.isAlive()) {
            world = mc.level;
            settle = SETTLE;
            items = null;
            purse = -1;
            return;
        }
        if (settle > 0) {
            settle--;
            return;
        }
        if (mc.player.tickCount % 5 != 0) {
            return;
        }
        ItemPrices.refresh();
        Map<String, Integer> now = new HashMap<>();
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            String id = s.isEmpty() ? "" : ItemPrices.rawId(s);
            if (!id.isEmpty()) {
                now.merge(id, s.getCount(), Integer::sum);
            }
        }
        double coins = purse();
        if (items != null) {
            double gain = purse >= 0 && coins >= 0 ? coins - purse : 0;
            for (String id : now.keySet()) {
                gain += (now.get(id) - items.getOrDefault(id, 0)) * price(id);
            }
            for (String id : items.keySet()) {
                gain -= now.containsKey(id) ? 0 : items.get(id) * price(id);
            }
            add(gain);
        }
        items = now;
        purse = coins;
    }

    private static double price(String id) {
        double v = ItemPrices.sellPrice(id);
        Double bin = v > 0 ? null : LivePrices.lowestBin(id);
        return bin == null ? v : bin;
    }

    private static double purse() {
        for (String line : ScoreboardUtil.getSidebarLines()) {
            Matcher m = PURSE.matcher(line.trim());
            if (m.find()) {
                return Double.parseDouble(m.group(1).replace(",", ""));
            }
        }
        return -1;
    }

    private static void add(double gain) {
        if (gain == 0) {
            return;
        }
        if (gain > 0) {
            idle = 0;
        }
        String island = Island.current();
        income.merge(island.isEmpty() ? "Elsewhere" : island, gain, Double::sum);
    }

    /** "[Sacks] +45 items." has the items in its hover text: "+45 Wheat (Agronomy Sack)". */
    static void sacks(Component message) {
        java.util.Set<String> seen = new java.util.HashSet<>();
        message.visit((style, text) -> {
            if (style.getHoverEvent() instanceof HoverEvent.ShowText(Component value) && seen.add(value.getString())) {
                Matcher m = SACK.matcher(value.getString().replaceAll("\u00a7.", ""));
                while (m.find()) {
                    add(Integer.parseInt(m.group(1).replace(",", "").replace("+", "")) * ItemPrices.sellPriceByName(m.group(2).trim()));
                }
            }
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
    }

    /** A dungeon or Kuudra reward chest was opened; every menu counts once. */
    public static void onChest(Object screen, double profit) {
        if (Config.get().sessionHud && screen != chest) {
            chest = screen;
            add(profit);
        }
    }

    /** /cs session reset */
    public static void reset() {
        income.clear();
        ticks = 0;
        idle = BREAK;
        Chat.info("\u00a7aSession reset.");
    }
}
