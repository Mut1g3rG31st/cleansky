package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.prices.ItemPrices;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Drop tracker (user request, <b>not in the original</b>): counts the rare-drop chat lines of this session
 * ("RARE DROP!", "VERY RARE DROP!", "CRAZY RARE DROP!", "INSANE DROP!", "PRAY TO RNGESUS DROP!",
 * "PET DROP!") per item, and shows them in a movable HUD. "Drop tracker: coins" adds each drop's value, the total and
 * coins per hour (only time on SkyBlock counts), and the profit of dungeon chests you open. Prices are the ones of
 * {@link ItemPrices}, loaded when something drops. Costs like slayer quests aren't subtracted. Reset with /cs drops reset; resets on game start. Message format checked against the SkyHanni and
 * Skyblocker repos (only the texts, no code). Read-only, sends nothing.
 */
public final class DropTracker {
    private static final Pattern DROP = Pattern.compile(
            "^(RARE DROP!|VERY RARE DROP!|CRAZY RARE DROP!|INSANE DROP!|PRAY TO RNGESUS DROP!|PET DROP!)\\s+(.+?)"
                    + "(?:\\s+\\(\\+[\\d,.]+%?[^)]*\\))?$");
    private static final Pattern AMOUNT_PREFIX = Pattern.compile("^(\\d+)x\\s+(.+)$");
    private static final Pattern AMOUNT_SUFFIX = Pattern.compile("^(.+?)\\s+x(\\d+)$");

    /** Item → {count, best tier index}. Tier index into TIERS for the colour. */
    private static final Map<String, int[]> drops = new LinkedHashMap<>();
    private static final String[] TIERS = {"RARE DROP!", "VERY RARE DROP!", "CRAZY RARE DROP!", "INSANE DROP!",
            "PRAY TO RNGESUS DROP!", "PET DROP!"};
    private static final String[] COLOURS = {"\u00a79", "\u00a75", "\u00a7d", "\u00a7c", "\u00a76", "\u00a76"};
    /** Item -> its chat text, for pets' rarity. */
    private static final Map<String, Component> texts = new java.util.HashMap<>();
    private static long ticks;
    private static double chestProfit;
    private static int chestCount;
    private static net.minecraft.client.gui.screens.Screen openedChest;

    private DropTracker() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && Config.get().achievements) {
                Drop d = parse(message.getString().replaceAll("\u00a7.", "").trim());
                dev.cleansky.features.tracker.Achievements.add("drops", d == null ? 0 : 1);
                dev.cleansky.features.tracker.Achievements.add("insane", d != null && (d.tier == 3 || d.tier == 4) ? 1 : 0);
            }
            if (!overlay && Config.get().dropTracker) {
                onMessage(message.getString().replaceAll("\u00a7.", "").trim(), message);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (Config.get().dropTracker && mc.player != null && ScoreboardUtil.inSkyblock()) {
                ticks++;
            }
        });
        MovableHud.register("drop_tracker", "Drop Tracker", (gw, gh) -> new int[] {gw - 214, gh / 2 - 60, 210, 120}, (ctx, delta) -> {
            if (!Config.get().dropTracker || drops.isEmpty() && chestCount == 0) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int x = ctx.guiWidth() - 214;
            int y = ctx.guiHeight() / 2 - 60;
            long minutes = Math.max(1, ticks / 1200);
            ctx.text(font, "\u00a76\u00a7lDrops \u00a77(" + minutes + " min)", x, y, 0xFFFFFFFF);
            y += 11;
            boolean coins = Config.get().dropTrackerCoins;
            if (coins) {
                double total = chestProfit;
                for (var e : drops.entrySet()) {
                    total += value(e.getKey()) * e.getValue()[0];
                }
                ctx.text(font, "\u00a7e" + signed(total) + " \u00a77(" + signed(total * 60 / minutes) + "/h)", x, y, 0xFFFFFFFF);
                y += 10;
                if (chestCount > 0) {
                    ctx.text(font, "\u00a7f" + chestCount + "x \u00a7bDungeon chests \u00a7e" + signed(chestProfit), x, y, 0xFFFFFFFF);
                    y += 10;
                }
            }
            List<Map.Entry<String, int[]>> list = new ArrayList<>(drops.entrySet());
            if (coins) {
                list.sort((a, b) -> Double.compare(value(b.getKey()) * b.getValue()[0], value(a.getKey()) * a.getValue()[0]));
            } else {
                list.sort((a, b) -> b.getValue()[0] - a.getValue()[0]);
            }
            int shown = 0;
            for (Map.Entry<String, int[]> e : list) {
                if (shown++ >= 12) {
                    ctx.text(font, "\u00a78+" + (list.size() - 12) + " more", x, y, 0xFFFFFFFF);
                    break;
                }
                ctx.text(font, "\u00a7f" + e.getValue()[0] + "x " + COLOURS[e.getValue()[1]] + e.getKey()
                        + (coins ? " \u00a7e" + (value(e.getKey()) > 0 ? ItemPrices.coins(value(e.getKey()) * e.getValue()[0]) : "?") : ""), x, y, 0xFFFFFFFF);
                y += 10;
            }
        });
    }

    private static String signed(double v) {
        return v < 0 ? "-" + ItemPrices.coins(-v) : v == 0 ? "0" : ItemPrices.coins(v);
    }

    private static double value(String item) {
        return ItemPrices.byName(item, texts.getOrDefault(item, Component.literal(item)));
    }

    /** A dungeon reward chest was opened (once per menu). */
    public static void onChest(net.minecraft.client.gui.screens.Screen screen, String name, double profit) {
        if (Config.get().dropTracker && Config.get().dropTrackerCoins && screen != openedChest) {
            openedChest = screen;
            chestCount++;
            chestProfit += profit;
        }
    }

    /** A rare-drop chat line. @param tier 0 rare, 1 very rare, 2 crazy rare, 3 insane, 4 RNGesus, 5 pet */
    public record Drop(String title, int tier, String item, int amount) {}

    /** The drop in this plain chat line, or null. */
    public static Drop parse(String text) {
        Matcher m = DROP.matcher(text);
        if (!m.matches()) {
            return null;
        }
        int tier = java.util.Arrays.asList(TIERS).indexOf(m.group(1));
        String item = m.group(2).trim();
        if (item.startsWith("(") && item.endsWith(")")) {
            item = item.substring(1, item.length() - 1).trim();
        }
        int amount = 1;
        Matcher a = AMOUNT_PREFIX.matcher(item);
        if (a.matches()) {
            amount = Integer.parseInt(a.group(1));
            item = a.group(2);
        } else if ((a = AMOUNT_SUFFIX.matcher(item)).matches()) {
            amount = Integer.parseInt(a.group(2));
            item = a.group(1);
        }
        return new Drop(m.group(1), tier, item, amount);
    }

    static void onMessage(String text, Component message) {
        Drop d = parse(text);
        if (d == null) {
            return;
        }
        String item = d.item;
        texts.put(item, message);
        if (Config.get().dropTrackerCoins) {
            ItemPrices.refreshFor(item);
        }
        int[] entry = drops.computeIfAbsent(item, k -> new int[] {0, 0});
        entry[0] += d.amount;
        entry[1] = Math.max(entry[1], d.tier);
    }

    public static void reset() {
        drops.clear();
        texts.clear();
        ticks = 0;
        chestProfit = 0;
        chestCount = 0;
        Chat.info("Drop tracker reset.");
    }

    /** Only for the unit tests. */
    static Map<String, int[]> drops() {
        return drops;
    }
}
