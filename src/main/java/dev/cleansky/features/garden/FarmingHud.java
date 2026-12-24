package dev.cleansky.features.garden;

import dev.cleansky.Config;
import dev.cleansky.features.prices.ItemPrices;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.Island;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Farming HUD (user request, <b>not in the original</b>): crops and coins per hour, blocks per second, crop milestone with the
 * time left, yaw and pitch. Crops come from the tool's Cultivating counter, so a tool without that enchant only shows blocks and
 * milestone. Coins = bazaar instant sell or NPC price, whichever is higher. Read-only.
 */
public final class FarmingHud {
    private static final long WINDOW = 30_000;
    private static final long IDLE = 8_000;
    /** More crops than this at once mean another tool. */
    private static final int MAX_STEP = 10_000;
    private static final Pattern MILESTONE = Pattern.compile("^([A-Z][A-Za-z ]+) (\\d+): (?:([\\d.]+)%|MAX)$");
    /** Start of the tool's ID -> crop ID. */
    private static final Map<String, String> TOOLS = Map.ofEntries(Map.entry("THEORETICAL_HOE_WHEAT", "WHEAT"), Map.entry("THEORETICAL_HOE_CARROT", "CARROT_ITEM"),
            Map.entry("THEORETICAL_HOE_POTATO", "POTATO_ITEM"), Map.entry("THEORETICAL_HOE_CANE", "SUGAR_CANE"), Map.entry("THEORETICAL_HOE_WARTS", "NETHER_STALK"),
            Map.entry("THEORETICAL_HOE_SUNFLOWER", "DOUBLE_PLANT"), Map.entry("THEORETICAL_HOE_WILD_ROSE", "WILD_ROSE"), Map.entry("FUNGI_CUTTER", "RED_MUSHROOM"),
            Map.entry("CACTUS_KNIFE", "CACTUS"), Map.entry("MELON_DICER", "MELON"), Map.entry("PUMPKIN_DICER", "PUMPKIN"), Map.entry("COCO_CHOPPER", "INK_SACK:3"));

    private record Sample(long time, double value) {}

    private static final Deque<Sample> counter = new ArrayDeque<>();
    private static final Deque<Long> breaks = new ArrayDeque<>();
    private static final Deque<Sample> milestone = new ArrayDeque<>();
    private static String tool = "";
    private static String milestoneKey = "";
    private static String milestoneText = "";
    private static int ticks;

    private FarmingHud() {}

    private static boolean on() {
        return Config.get().farmingHud && Island.is("Garden");
    }

    public static void init() {
        ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> {
            if (on()) {
                breaks.add(System.currentTimeMillis());
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.player == null || !on()) {
                counter.clear();
                breaks.clear();
                milestone.clear();
                return;
            }
            long now = System.currentTimeMillis();
            ItemStack held = mc.player.getMainHandItem();
            String id = ItemPrices.rawId(held);
            if (!id.equals(tool) && !crop(id).isEmpty()) {
                tool = id;
                counter.clear();
            }
            if (id.equals(tool)) {
                sample(now, ItemPrices.counter(held, "farmed_cultivating"));
            }
            while (!breaks.isEmpty() && now - breaks.peek() > 5000) {
                breaks.poll();
            }
            if (++ticks % 10 == 0) {
                readMilestone(TabList.lines(), now);
                if (Config.get().farmingCoins) {
                    ItemPrices.refreshPrices();
                }
            }
        });
        MovableHud.register("farming", "Farming", (gw, gh) -> new int[] {4, 90, 150, 70}, (ctx, delta) -> {
            if (!on() || crop(tool).isEmpty() && milestoneText.isEmpty()) {
                return;
            }
            int y = 90;
            for (String line : lines(System.currentTimeMillis())) {
                ctx.text(Minecraft.getInstance().font, line, 4, y, 0xFFFFFFFF);
                y += 10;
            }
        });
    }

    static String crop(String id) {
        for (var e : TOOLS.entrySet()) {
            if (id.startsWith(e.getKey())) {
                return e.getValue();
            }
        }
        return "";
    }

    static void sample(long now, long count) {
        if (count > 0 && (counter.isEmpty() || counter.peekLast().value != count)) {
            if (!counter.isEmpty()) {
                double step = count - counter.peekLast().value;
                // a break must not count as slow farming, and a second tool of the same kind has its own counter
                if (now - counter.peekLast().time > IDLE || step < 0 || step > MAX_STEP) {
                    counter.clear();
                }
            }
            counter.add(new Sample(now, count));
        }
        while (counter.size() > 2 && now - counter.peek().time > WINDOW) {
            counter.poll();
        }
    }

    /** Crops per hour over the last half minute, 0 while not farming. */
    static double perHour(long now) {
        if (counter.size() < 2 || now - counter.peekLast().time > IDLE || counter.peekLast().time - counter.peek().time < 2000) {
            return 0;
        }
        return (counter.peekLast().value - counter.peek().value) * 3_600_000.0 / (counter.peekLast().time - counter.peek().time);
    }

    /** Coins for one counted crop. The counter of wheat also counts seeds, about 60 % of it. */
    private static double price(String crop) {
        return crop.equals("WHEAT") ? 0.4 * ItemPrices.sellPrice("WHEAT") + 0.6 * ItemPrices.sellPrice("SEEDS") : ItemPrices.sellPrice(crop);
    }

    static void readMilestone(List<String> tab, long now) {
        int at = -1;
        for (int i = 0; i < tab.size() && at < 0; i++) {
            if (tab.get(i).trim().equals("Crop Milestones:")) {
                at = i;
            }
        }
        Matcher m = at < 0 || at + 1 >= tab.size() ? null : MILESTONE.matcher(tab.get(at + 1).trim());
        if (m == null || !m.matches()) {
            milestoneText = "";
            return;
        }
        String key = m.group(1) + m.group(2);
        if (!key.equals(milestoneKey)) {
            milestoneKey = key;
            milestone.clear();
        }
        if (m.group(3) == null) {
            milestoneText = "\u00a76" + m.group(1) + " " + m.group(2) + ": \u00a7aMAX";
            return;
        }
        double percent = Double.parseDouble(m.group(3));
        if (milestone.isEmpty() || milestone.peekLast().value != percent) {
            if (!milestone.isEmpty() && now - milestone.peekLast().time > 120_000) {
                milestone.clear();
            }
            milestone.add(new Sample(now, percent));
        }
        while (milestone.size() > 2 && now - milestone.peek().time > 300_000) {
            milestone.poll();
        }
        String left = "";
        // the first value may be old already, so count from the first change
        if (milestone.size() >= 3) {
            List<Sample> all = new ArrayList<>(milestone);
            Sample first = all.get(1);
            Sample last = all.get(all.size() - 1);
            double perMs = (last.value - first.value) / Math.max(1, last.time - first.time);
            if (perMs > 0) {
                left = " \u00a77" + time((long) ((100 - percent) / perMs));
            }
        }
        milestoneText = "\u00a76" + m.group(1) + " " + m.group(2) + ": \u00a7e" + m.group(3) + "%" + left;
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? s / 3600 + "h " + s % 3600 / 60 + "m" : s >= 60 ? s / 60 + "m " + s % 60 + "s" : s + "s";
    }

    static List<String> lines(long now) {
        List<String> out = new ArrayList<>();
        out.add("\u00a7e\u00a7lFarming");
        double rate = perHour(now);
        String crop = crop(tool);
        if (!crop.isEmpty() && counter.isEmpty()) {
            out.add("\u00a78No Cultivating on this tool");
        } else if (!crop.isEmpty()) {
            out.add("\u00a77Crops/h: \u00a7f" + (rate > 0 ? String.format(Locale.ROOT, "%,.0f", rate) : "-"));
            if (Config.get().farmingCoins) {
                double price = price(crop);
                out.add("\u00a77Coins/h: \u00a76" + (rate > 0 && price > 0 ? ItemPrices.coins(rate * price) : "-"));
            }
        }
        double span = breaks.size() < 2 ? 0 : breaks.peekLast() - breaks.peek();
        out.add("\u00a77Blocks/s: \u00a7f" + (span > 0 ? String.format(Locale.ROOT, "%.1f", (breaks.size() - 1) * 1000 / span) : "-"));
        if (!milestoneText.isEmpty()) {
            out.add(milestoneText);
        }
        var p = Minecraft.getInstance().player;
        if (p != null && Config.get().farmingAngle) {
            out.add(String.format(Locale.ROOT, "\u00a77Yaw \u00a7f%.1f \u00a77Pitch \u00a7f%.1f", Mth.wrapDegrees(p.getYRot()), p.getXRot()));
        }
        return out;
    }
}
