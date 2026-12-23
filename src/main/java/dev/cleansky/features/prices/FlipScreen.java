package dev.cleansky.features.prices;

import dev.cleansky.features.inventory.ItemList;
import dev.cleansky.gui.Theme;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Craft flips ({@code /cs flips}; user request, <b>not in the original</b>): items whose raw craft cost
 * ({@link ItemPrices#craft}) is below what they sell for, after taxes. Sale price: bazaar instant sell, else the lowest BIN.
 * Only shown if at least three are on sale (or the bazaar moves 500 a week), and only with live prices for every material.
 * A list to look at: it buys, crafts and sells nothing. Clicking a row sends {@code /viewrecipe}, like the item list.
 * Not checked: recipe requirements, forge time, and how fast something really sells.
 */
public final class FlipScreen extends Screen {
    private static final int ROW = 20;
    private static final double MIN_PROFIT = 10_000;
    private static boolean pending;

    private record Flip(String id, Component name, ItemStack icon, double cost, double sell, double profit, String market) {}

    private List<Flip> flips = List.of();
    private long version = -1;
    private int scroll;

    private FlipScreen() {
        super(Component.literal("Craft flips"));
    }

    public static void request() {
        pending = true;
    }

    public static void init0() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (pending) {
                pending = false;
                if (mc.player != null) {
                    mc.gui.setScreen(new FlipScreen());
                }
            }
        });
    }

    @Override
    public void tick() {
        ItemPrices.refresh();
        if (LivePrices.bazaarLoaded()) {
            LivePrices.refreshAuctions();
        }
        if (LivePrices.auctionsLoaded() && version != LivePrices.version()) {
            version = LivePrices.version();
            flips = compute();
        }
    }

    /** Listing fee and tax of the auction house (1 / 2 / 2.5 % listing, 1 % when claiming more than 1M). */
    private static double afterTax(double bin) {
        return bin * (1 - (bin < 10e6 ? 0.01 : bin < 100e6 ? 0.02 : 0.025) - (bin > 1e6 ? 0.01 : 0));
    }

    static List<String> top(int n) {
        return compute().stream().limit(n).map(f -> f.id + " cost " + ItemPrices.coins(f.cost) + " sell " + ItemPrices.coins(f.sell)
                + " profit " + ItemPrices.coins(f.profit) + " " + f.market).toList();
    }

    private static List<Flip> compute() {
        List<Flip> out = new ArrayList<>();
        for (var e : ItemPrices.recipes().entrySet()) {
            String id = e.getKey();
            ItemPrices.Cost craft = ItemPrices.craft(id);
            Component name = ItemList.displayName(id);
            if (craft == null || !craft.complete() || craft.old() || name == null) {
                continue;
            }
            double[] bz = LivePrices.bazaar(id);
            double sell;
            double net;
            String market;
            if (bz != null) {
                if (bz[2] < 500) {
                    continue;
                }
                sell = bz[0];
                net = sell * 0.9875;
                market = "BZ";
            } else {
                Double bin = LivePrices.lowestBin(id);
                int offers = LivePrices.offers(id);
                if (bin == null || offers < 3) {
                    continue;
                }
                sell = bin;
                net = afterTax(bin);
                market = "AH, " + offers + " on sale";
            }
            if (net - craft.value() < MIN_PROFIT) {
                continue;
            }
            if (e.getValue().stream().allMatch(ItemPrices.Recipe::forge)) {
                market += ", forge";
            }
            out.add(new Flip(id, name, ItemList.stackFor(id), craft.value(), sell, net - craft.value(), market));
        }
        out.sort(Comparator.comparingDouble(Flip::profit).reversed());
        return out;
    }

    private int panelWidth() {
        return Math.min(460, this.width - 20);
    }

    private int rows() {
        return Math.max(1, (this.height - 70) / ROW);
    }

    private int rowAt(double x, double y) {
        int left = (this.width - panelWidth()) / 2;
        int i = (int) Math.floor((y - 46) / ROW);
        return x >= left && x < left + panelWidth() && i >= 0 && i < rows() && scroll + i < flips.size() ? scroll + i : -1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        int w = panelWidth();
        int x = (this.width - w) / 2;
        g.fill(x - 4, 10, x + w + 4, this.height - 10, Theme.PANEL_BG);
        g.outline(x - 4, 10, w + 8, this.height - 20, Theme.PANEL_BORDER);
        g.text(this.font, "\u00a7a\u00a7lCraft flips \u00a78" + LivePrices.status(), x + 4, 17, 0xFFFFFFFF);
        int costX = x + w - 190;
        int sellX = x + w - 125;
        int profitX = x + w - 60;
        g.text(this.font, "\u00a77Craft", costX, 32, 0xFFFFFFFF);
        g.text(this.font, "\u00a77Sells for", sellX, 32, 0xFFFFFFFF);
        g.text(this.font, "\u00a77Profit", profitX, 32, 0xFFFFFFFF);
        if (flips.isEmpty()) {
            g.text(this.font, LivePrices.auctionsLoaded() ? "\u00a77Nothing found right now." : "\u00a77Loading prices (about 50 MB)...", x + 4, 50, 0xFFFFFFFF);
        }
        scroll = Math.max(0, Math.min(scroll, flips.size() - rows()));
        int hovered = rowAt(mx, my);
        for (int i = scroll; i < Math.min(flips.size(), scroll + rows()); i++) {
            Flip f = flips.get(i);
            int y = 46 + (i - scroll) * ROW;
            if (i == hovered) {
                g.fill(x, y, x + w, y + ROW, 0x40FFFFFF);
            }
            if (f.icon != null) {
                g.item(f.icon, x + 2, y + 2);
            }
            g.enableScissor(x, y, costX - 4, y + ROW);
            g.text(this.font, f.name, x + 22, y + 2, 0xFFFFFFFF);
            g.text(this.font, "\u00a78" + f.market, x + 22, y + 11, 0xFFFFFFFF);
            g.disableScissor();
            g.text(this.font, "\u00a7e" + ItemPrices.coins(f.cost), costX, y + 6, 0xFFFFFFFF);
            g.text(this.font, "\u00a7e" + ItemPrices.coins(f.sell), sellX, y + 6, 0xFFFFFFFF);
            g.text(this.font, "\u00a7a" + ItemPrices.coins(f.profit), profitX, y + 6, 0xFFFFFFFF);
        }
        g.text(this.font, "\u00a78Click: recipe. Check requirements and how often it sells first.", x + 4, this.height - 21, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        scroll -= (int) Math.signum(sy) * 3;
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean handled) {
        int i = rowAt(event.x(), event.y());
        Minecraft mc = Minecraft.getInstance();
        if (i >= 0 && event.button() == 0 && mc.getConnection() != null) {
            mc.getConnection().sendCommand("viewrecipe " + flips.get(i).id);
            return true;
        }
        return super.mouseClicked(event, handled);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
