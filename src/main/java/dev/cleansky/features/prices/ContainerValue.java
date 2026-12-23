package dev.cleansky.features.prices;

import dev.cleansky.Config;
import dev.cleansky.features.inventory.ItemInfo;
import dev.cleansky.gui.Theme;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Container value (user request, <b>not in the original</b>): left of storage menus (chests, backpacks, ender chest,
 * accessory bag, wardrobe ...) the total value of their items and the most valuable ones. Value = bazaar instant sell or
 * lowest BIN, plus enchants and upgrades ({@link ItemPrices}); an estimate, not what a buyer pays. Reads item stacks only.
 */
public final class ContainerValue {
    public static final Pattern STORAGE = Pattern.compile("^(?:Chest|Large Chest|.*Backpack.*|Ender Chest.*|Personal Vault"
            + "|(?:\\(\\d+/\\d+\\) )?(?:Accessory Bag|Wardrobe|Fishing Bag|Quiver|Potion Bag)(?: \\(\\d+/\\d+\\))?)$");
    private static final long UPDATE_MS = 500;
    private static final int ROWS = 12;

    private record Row(String name, ItemPrices.Cost cost) {}

    private static Screen readScreen;
    private static long readTime;
    private static List<Row> rows = List.of();
    private static ItemPrices.Cost total;

    private ContainerValue() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> s
                    && STORAGE.matcher(screen.getTitle().getString().replaceAll("\u00a7.", "").trim()).matches()) {
                ScreenEvents.afterExtract(screen).register((x, g, mx, my, delta) -> draw(g, s));
            }
        });
    }

    private static void read(AbstractContainerScreen<?> s) {
        long now = System.currentTimeMillis();
        if (s == readScreen && now - readTime < UPDATE_MS) {
            return;
        }
        readScreen = s;
        readTime = now;
        ItemPrices.refresh();
        Map<String, ItemPrices.Cost> byName = new HashMap<>();
        ItemPrices.Cost sum = new ItemPrices.Cost(0, false, true);
        for (Slot slot : s.getMenu().slots) {
            ItemStack stack = slot.getItem();
            if (slot.container instanceof Inventory || stack.isEmpty()) {
                continue;
            }
            ItemPrices.Cost c = ItemPrices.worth(stack);
            if (c != null) {
                sum = sum.plus(c, 1);
                byName.merge(ItemInfo.name(stack), c, (a, b) -> a.plus(b, 1));
            }
        }
        total = sum;
        List<Row> list = new ArrayList<>();
        byName.forEach((n, c) -> list.add(new Row(n, c)));
        list.sort(Comparator.comparingDouble((Row r) -> r.cost.value()).reversed());
        rows = list;
    }

    private static void draw(GuiGraphicsExtractor g, AbstractContainerScreen<?> s) {
        int left = (s.width - 176) / 2;
        int w = Math.min(170, left - 12);
        if (!Config.get().containerValue || w < 90 || !ScoreboardUtil.inSkyblock()) {
            return;
        }
        read(s);
        if (rows.isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int n = Math.min(Math.min(ROWS, rows.size()), Math.max(1, (s.height - 50) / 10));
        int h = 34 + n * 10;
        int x = left - 8 - w;
        int y = Math.max(4, (s.height - h) / 2);
        g.nextStratum();
        g.fill(x, y, x + w, y + h, Theme.PANEL_BG);
        g.outline(x, y, w, h, Theme.PANEL_BORDER);
        g.fill(x, y, x + w, y + 2, Theme.ACCENT);
        row(g, font, x, y + 6, w, "\u00a7a\u00a7lValue", "\u00a7e" + ItemPrices.show(total));
        for (int i = 0; i < n; i++) {
            row(g, font, x, y + 19 + i * 10, w, "\u00a77" + rows.get(i).name, "\u00a7e" + ItemPrices.show(rows.get(i).cost));
        }
        g.text(font, LivePrices.bazaarLoaded() ? "\u00a78" + LivePrices.status() : "\u00a78loading prices...", x + 6, y + h - 12, 0xFFFFFFFF);
    }

    private static void row(GuiGraphicsExtractor g, Font font, int x, int y, int w, String name, String value) {
        int vw = font.width(value);
        while (font.width(name) > w - 16 - vw && name.length() > 4) {
            name = name.substring(0, name.length() - 1);
        }
        g.text(font, name, x + 6, y, 0xFFFFFFFF);
        g.text(font, value, x + w - 6 - vw, y, 0xFFFFFFFF);
    }
}
