package dev.cleansky.features.prices;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.inventory.ItemInfo;
import dev.cleansky.gui.Theme;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Two safety nets (user request, <b>not in the original</b>). They only hold back your own click once; the same click again
 * within three seconds goes through.
 * <ul>
 *   <li><b>Protect valuable items:</b> dropping (Q, or out of a menu) and selling to an NPC (shops, /trades, Booster
 *       Cookie) or salvaging. In dungeons Q in the world is your class ability, so it's never held back there.</li>
 *   <li><b>Auction price warning:</b> while you create a BIN auction, the price next to the lowest BIN; far below it the
 *       create button needs a second click.</li>
 * </ul>
 * Items without a known price aren't protected. For those there's the slot lock.
 */
public final class ItemProtection {
    private static final long AGAIN_MS = 3_000;
    private static final Pattern AUCTION = Pattern.compile("^Create (?:BIN )?Auction$");
    private static final Pattern PRICE = Pattern.compile("^(?:Item price|Starting bid): ([\\d,]+) coins?$", Pattern.CASE_INSENSITIVE);

    private static String pending = "";
    private static long pendingAt;

    private ItemProtection() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> s && AUCTION.matcher(title(screen)).matches()) {
                ScreenEvents.afterExtract(screen).register((x, g, mx, my, delta) -> drawAuction(g, s));
            }
        });
    }

    private static String title(Screen s) {
        return s.getTitle().getString().replaceAll("\u00a7.", "").trim();
    }

    /** True the first time, false for the same thing again within three seconds. */
    private static boolean holdBack(String what, String message) {
        long now = System.currentTimeMillis();
        if (what.equals(pending) && now - pendingAt < AGAIN_MS) {
            pending = "";
            return false;
        }
        pending = what;
        pendingAt = now;
        Chat.info(message);
        return true;
    }

    private static boolean protect(ItemStack stack, String action) {
        if (stack.isEmpty() || ItemPrices.rawId(stack).isEmpty()) {
            return false;
        }
        double value = ItemPrices.value(stack);
        return value >= Config.get().protectItemsFrom * 1e6 && holdBack(action + ItemInfo.name(stack), "\u00a7c" + ItemInfo.name(stack)
                + " \u00a77is worth about \u00a7e" + ItemPrices.coins(value) + "\u00a77. Do it again within 3 s to " + action + " it.");
    }

    /** Q in the world. */
    public static boolean blockDrop() {
        Minecraft mc = Minecraft.getInstance();
        return Config.get().protectItems && mc.player != null && ScoreboardUtil.inSkyblock() && !ScoreboardUtil.inDungeon()
                && protect(mc.player.getMainHandItem(), "drop");
    }

    public static boolean blockClick(AbstractContainerScreen<?> screen, Slot slot, int slotId, ContainerInput input) {
        Config c = Config.get();
        if (!c.protectItems && !c.auctionWarning || !ScoreboardUtil.inSkyblock()) {
            return false;
        }
        if (c.auctionWarning && slot != null && !(slot.container instanceof Inventory) && AUCTION.matcher(title(screen)).matches()
                && AUCTION.matcher(ItemInfo.name(slot.getItem())).matches()) {
            Offer o = offer(screen);
            if (o != null && o.low()) {
                return holdBack("auction" + o.price, "\u00a7cYour price \u00a7e" + ItemPrices.coins(o.price) + " \u00a7cis far below the lowest BIN \u00a7e"
                        + ItemPrices.coins(o.market) + "\u00a7c. \u00a77Click again within 3 s to create it anyway.");
            }
        }
        if (!c.protectItems) {
            return false;
        }
        if (slotId == -999 && input == ContainerInput.PICKUP) {
            return protect(screen.getMenu().getCarried(), "drop");
        }
        if (slot == null || !(slot.container instanceof Inventory)) {
            return false;
        }
        if (input == ContainerInput.THROW) {
            return protect(slot.getItem(), "drop");
        }
        return (input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE) && sells(screen) && protect(slot.getItem(), "sell");
    }

    /** A menu where clicking an item of your inventory sells or salvages it. */
    private static boolean sells(AbstractContainerScreen<?> screen) {
        String t = title(screen);
        if (t.equals("Trades") || t.equals("Booster Cookie") || t.startsWith("Salvage")) {
            return true;
        }
        for (Slot s : screen.getMenu().slots) {
            if (s.container instanceof Inventory || s.getItem().isEmpty()) {
                continue;
            }
            // NPC shops have a "Sell Item" button in the last row, or the last sold item to buy back
            if (ItemInfo.name(s.getItem()).equals("Sell Item") || ItemInfo.lore(s.getItem()).stream()
                    .anyMatch(l -> l.getString().replaceAll("\u00a7.", "").trim().equals("Click to buyback!"))) {
                return true;
            }
        }
        return false;
    }

    // ---- auctions ----

    /** @param worth lowest BIN plus enchants and upgrades */
    private record Offer(double price, double market, double worth) {
        boolean low() {
            return price < market * Config.get().auctionWarningBelow / 100.0;
        }
    }

    /** The auction being set up, or null while item, price or market price are unknown. */
    private static Offer offer(AbstractContainerScreen<?> screen) {
        double price = 0;
        ItemStack item = ItemStack.EMPTY;
        for (Slot s : screen.getMenu().slots) {
            if (s.container instanceof Inventory || s.getItem().isEmpty()) {
                continue;
            }
            Matcher m = PRICE.matcher(ItemInfo.name(s.getItem()));
            if (m.matches()) {
                price = Double.parseDouble(m.group(1).replace(",", ""));
            } else if (item.isEmpty() && !ItemPrices.rawId(s.getItem()).isEmpty()) {
                item = s.getItem();
            }
        }
        if (price <= 0 || item.isEmpty()) {
            return null;
        }
        if (Config.get().itemPrices) {
            ItemPrices.refresh();
        }
        double market = ItemPrices.marketValue(item);
        return market <= 0 ? null : new Offer(price, market, ItemPrices.value(item));
    }

    private static void drawAuction(GuiGraphicsExtractor g, AbstractContainerScreen<?> s) {
        Offer o = Config.get().auctionWarning && ScoreboardUtil.inSkyblock() ? offer(s) : null;
        if (o == null) {
            return;
        }
        var font = Minecraft.getInstance().font;
        List<String> lines = new ArrayList<>();
        lines.add((o.low() ? "\u00a7c\u00a7l" : "\u00a7a") + "Your price: " + ItemPrices.coins(o.price) + " (" + Math.round(o.price / o.market * 100) + "%)");
        lines.add("\u00a77Lowest BIN: \u00a7e" + ItemPrices.coins(o.market));
        if (o.worth > o.market * 1.01) {
            lines.add("\u00a77With enchants/upgrades: \u00a7e" + ItemPrices.coins(o.worth));
        }
        int w = lines.stream().mapToInt(font::width).max().orElse(0) + 12;
        int x = Math.max(4, (s.width - 176) / 2 - 8 - w);
        int y = s.height / 2 - 60;
        g.nextStratum();
        g.fill(x, y, x + w, y + 8 + lines.size() * 11, Theme.PANEL_BG);
        g.outline(x, y, w, 8 + lines.size() * 11, o.low() ? 0xFFFF5555 : Theme.PANEL_BORDER);
        for (int i = 0; i < lines.size(); i++) {
            g.text(font, lines.get(i), x + 6, y + 5 + i * 11, 0xFFFFFFFF);
        }
    }
}
