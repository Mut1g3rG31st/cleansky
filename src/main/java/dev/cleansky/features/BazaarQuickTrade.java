package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.util.MenuText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

/**
 * /cs bz buy <amount> <item> and /cs bz sell <amount> <item>.
 *
 * Confirmed flow (from in-game screenshots, 2026-12-14): /bz <item> opens a search/category page,
 * clicking the item (possibly through more than one such page) reaches "<Item> -> Instant Buy/Sell",
 * which has a "Custom Amount" item. Clicking it opens a real sign-edit screen ("Enter amount to
 * order"); after the player types the number and hits Done, the game returns to a "Confirm Instant
 * Buy/Sell" page showing the SAME "Custom Amount" item, now filled in - clicking it again finalizes
 * the trade.
 *
 * This mod clicks through every page, types the amount YOU gave in the command into the sign (character by
 * character, like typing it yourself, then Done) and clicks the final confirm (user request 20.12.2026: the
 * amount used to be left to the player).
 *
 * <p>Item choice (user report: "it always takes the first item, e.g. Red Sand"): on a search page an item whose
 * name is exactly the searched name wins; if there's none and several items contain the text, nothing is
 * clicked and the candidates are listed in chat – click one to run the trade for exactly that item.
 */
public final class BazaarQuickTrade {
    private static final int LOADING_TIMEOUT_TICKS = 140;
    /** Generous grace period while we wait for the player to type on the sign and hit Done. */
    private static final int SIGN_TIMEOUT_TICKS = 1200;
    private static final int CLICK_COOLDOWN_TICKS = 6;

    private static boolean active;
    private static boolean selling;
    private static int amount;
    private static String item;
    private static String itemNormalized;
    private static int ticksWaiting;
    private static int cooldown;
    private static int customAmountClicks;
    private static boolean signFilled;
    private static int signTicks;

    private BazaarQuickTrade() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(BazaarQuickTrade::tick);
    }

    public static boolean isBusy() {
        return active;
    }

    public static void start(boolean sell, int howMany, String itemName) {
        if (active || !Config.get().bazaarQuickTrade || howMany <= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) {
            return;
        }
        active = true;
        selling = sell;
        amount = howMany;
        item = itemName;
        itemNormalized = MenuText.normalize(itemName);
        ticksWaiting = 0;
        cooldown = 0;
        customAmountClicks = 0;
        signFilled = false;
        signTicks = 0;
        mc.getConnection().sendCommand("bz " + itemName);
    }

    private static void stop() {
        active = false;
    }

    private static void tick(Minecraft mc) {
        if (!active) {
            return;
        }
        if (mc.player == null || mc.getConnection() == null) {
            stop();
            return;
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }

        int timeout = customAmountClicks >= 1 ? SIGN_TIMEOUT_TICKS : LOADING_TIMEOUT_TICKS;
        if (++ticksWaiting > timeout) {
            Chat.warn(customAmountClicks >= 1
                    ? "Gave up waiting for the sign to be confirmed."
                    : "Timed out waiting for the Bazaar menu.");
            stop();
            return;
        }

        Screen screen = mc.gui.screen();
        if (screen instanceof net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen sign
                && customAmountClicks == 1 && !signFilled) {
            if (++signTicks < 3) {
                return; // let the sign screen finish opening
            }
            for (char c : String.valueOf(amount).toCharArray()) {
                sign.charTyped(new net.minecraft.client.input.CharacterEvent(c));
            }
            signFilled = true;
            sign.onClose(); // = Done: the sign text goes to the server, Hypixel opens the confirm page
            Chat.info("\u00a77Entered amount \u00a7f" + amount + "\u00a77.");
            cooldown = CLICK_COOLDOWN_TICKS;
            ticksWaiting = 0;
            return;
        }
        if (!(screen instanceof AbstractContainerScreen<?> container)) {
            // still loading
            return;
        }
        AbstractContainerMenu menu = container.getMenu();

        // 1) "Custom Amount" exists on this page: first time opens the sign, second time confirms.
        Integer customAmountSlot = findSlot(menu, name -> name.equals("custom amount"));
        if (customAmountSlot != null) {
            click(mc, menu, customAmountSlot);
            customAmountClicks++;
            if (customAmountClicks == 1) {
                // the sign opens next tick; it's filled in above
            } else {
                Chat.info("\u00a7aConfirmed! " + (selling ? "Sold " : "Bought ") + amount + "x " + item + ".");
                stop();
                return;
            }
            cooldown = CLICK_COOLDOWN_TICKS;
            return;
        }

        // 2) Not on the product page yet: look for the Buy/Sell Instantly entry point.
        if (customAmountClicks == 0) {
            String wantedButton = selling ? "sell instantly" : "buy instantly";
            Integer button = findSlot(menu, name -> name.equals(wantedButton));
            if (button != null) {
                click(mc, menu, button);
                cooldown = CLICK_COOLDOWN_TICKS;
                ticksWaiting = 0;
                return;
            }

            // 3) Still on a search/category page: exact name first; several partial matches -> ask in chat.
            Integer itemSlot = findSlot(menu, name -> name.equals(itemNormalized));
            if (itemSlot == null) {
                java.util.List<String> partial = new java.util.ArrayList<>();
                for (int i = 0; i < Math.min(54, menu.slots.size()); i++) {
                    Slot slot = menu.slots.get(i);
                    if (slot.container instanceof net.minecraft.world.entity.player.Inventory || slot.getItem().isEmpty()) {
                        continue;
                    }
                    String shown = MenuText.stripColor(slot.getItem().getHoverName().getString());
                    if (shown.toLowerCase().contains(itemNormalized) && !partial.contains(shown)) {
                        partial.add(shown);
                    }
                }
                if (partial.size() == 1) {
                    itemSlot = findSlot(menu, name -> name.equals(partial.get(0).toLowerCase()));
                } else if (partial.size() > 1) {
                    offerChoices(partial, selling, amount);
                    stop();
                    return;
                }
            }
            if (itemSlot != null) {
                click(mc, menu, itemSlot);
                cooldown = CLICK_COOLDOWN_TICKS;
                ticksWaiting = 0;
            }
        }
        // Otherwise: waiting on the "Confirm Instant Buy/Sell" page to finish loading.
    }

    /** Clickable chat list: each entry runs the trade for exactly that item. */
    static void offerChoices(java.util.List<String> names, boolean sell, int howMany) {
        Chat.info("\u00a7eSeveral items match \u00a7f\"" + item + "\"\u00a7e \u2013 click the one you mean:");
        for (String n : names) {
            sendChoice(n, "/cs bz " + (sell ? "sell " : "buy ") + howMany + " " + n,
                    (sell ? "Sell " : "Buy ") + howMany + "x " + n, false);
        }
    }

    /** One clickable chat line; {@code suggest} = put the command into the chat field instead of running it. */
    public static void sendChoice(String label, String command, String hover, boolean suggest) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        net.minecraft.network.chat.ClickEvent click = suggest
                ? new net.minecraft.network.chat.ClickEvent.SuggestCommand(command)
                : new net.minecraft.network.chat.ClickEvent.RunCommand(command);
        net.minecraft.network.chat.MutableComponent line = net.minecraft.network.chat.Component.literal(" \u00a78\u25b8 \u00a7b" + label)
                .withStyle(s -> s.withClickEvent(click)
                        .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(net.minecraft.network.chat.Component.literal("\u00a77" + hover))));
        mc.player.sendSystemMessage(line);
    }

    /** /cs bz <text>: matching item names in chat, each with [Buy] and [Sell] that put the command in the chat field. */
    public static void listMatches(String query) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        String q = query.trim().toLowerCase();
        java.util.List<String> exact = new java.util.ArrayList<>();
        java.util.List<String> rest = new java.util.ArrayList<>();
        for (String n : dev.cleansky.features.inventory.ItemList.itemNames()) {
            String l = n.toLowerCase();
            if (l.equals(q)) {
                exact.add(n);
            } else if (l.contains(q)) {
                rest.add(n);
            }
        }
        rest.sort(java.util.Comparator.comparingInt(String::length));
        exact.addAll(rest);
        if (exact.isEmpty()) {
            Chat.info("\u00a7cNo item matches \"" + query + "\".");
            return;
        }
        Chat.info("\u00a7eItems for \u00a7f\"" + query + "\"\u00a7e (click Buy/Sell, then type the amount):");
        for (String n : exact.subList(0, Math.min(10, exact.size()))) {
            var buy = net.minecraft.network.chat.Component.literal(" \u00a7a[Buy]").withStyle(s -> s
                    .withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/cs bz buy " + n + " "))
                    .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(net.minecraft.network.chat.Component.literal("\u00a77Puts \"/cs bz buy " + n + " \" in the chat \u2013 type the amount, Enter"))));
            var sell = net.minecraft.network.chat.Component.literal(" \u00a76[Sell]").withStyle(s -> s
                    .withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/cs bz sell " + n + " "))
                    .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(net.minecraft.network.chat.Component.literal("\u00a77Puts \"/cs bz sell " + n + " \" in the chat \u2013 type the amount, Enter"))));
            mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(" \u00a78\u25b8 \u00a7f" + n).append(buy).append(sell));
        }
        if (exact.size() > 10) {
            Chat.info("\u00a78... " + (exact.size() - 10) + " more, be more specific.");
        }
    }

    private interface NameMatch {
        boolean matches(String normalizedName);
    }

    private static Integer findSlot(AbstractContainerMenu menu, NameMatch match) {
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            if (slot.getItem().isEmpty()) {
                continue;
            }
            if (match.matches(MenuText.normalize(slot.getItem().getHoverName().getString()))) {
                return i;
            }
        }
        return null;
    }

    private static void click(Minecraft mc, AbstractContainerMenu menu, int slot) {
        if (mc.gameMode != null && mc.player != null) {
            mc.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.PICKUP, mc.player);
        }
    }
}
