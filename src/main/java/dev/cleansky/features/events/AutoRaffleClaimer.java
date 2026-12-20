package dev.cleansky.features.events;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.gui.Jooon26Outline;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Auto Claim Raffles (Year 500 event): opens /sbmenu, goes to "Year 500 Raffle of the Century" ->
 * "All Raffles" -> "Previous Raffles", opens every raffle with "Click to reveal your prize!" (also
 * on further pages), reveals and claims the prize, until none are left. Counts raffles opened and
 * items won ("RAFFLE! you won X in ...") in a HUD. Port of the reference mod's AutoRaffleClaimer:
 * same states, menu names, lore texts, delays, retry timeouts, regexes and HUD texts/colors.
 * Toggle with its key (unbound by default) or in the GUI; after "done" or "interrupted" the key
 * restarts it. If you close or change a menu yourself it stops ("Interrupted").
 *
 * <p>Simplification: fixed HUD position (the original's default: top right), not draggable.
 */
public final class AutoRaffleClaimer {
    private enum State { IDLE, FIND_MENU, WAIT_SBMENU, WAIT_RAFFLE_BOX, PREVIOUS_RAFFLES, REVEAL, WAIT_CLAIM, REOPEN_MENU, DONE, INTERRUPTED }

    private static final Pattern COLOR = Pattern.compile("(?i)\u00a7[0-9A-FK-OR]");
    private static final Pattern RAFFLE_WIN = Pattern.compile("^RAFFLE!\\s+(.+?)\\s+won\\s+(.+?)\\s+in\\s+.+!$", Pattern.CASE_INSENSITIVE);
    private static final Pattern COMPENSATION = Pattern.compile("You claimed your compensation prize\\(s\\) from the .+!", Pattern.CASE_INSENSITIVE);

    private static State state = State.IDLE;
    private static String status = "Idle";
    private static boolean wasEnabled;
    private static long nextActionAt;
    private static long lastCommandAt;
    private static long lastClickAt;
    private static long screenOpenedAt;
    private static long stateEnteredAt;
    private static String lastScreenTitle = "";
    private static int rafflesOpened;
    private static int compensationPrizeCount;
    private static final List<String> itemsWon = new ArrayList<>();

    private AutoRaffleClaimer() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(AutoRaffleClaimer::onTick);
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> parseRaffleWin(message));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> parseRaffleWin(message));
        dev.cleansky.gui.MovableHud.register("auto_raffle_claimer", "Auto Claim Raffles", (gw, gh) -> new int[] {Math.max(gw - 230, 10), 10, 220, 80}, AutoRaffleClaimer::renderHud);
    }

    private static void setEnabled(boolean on) {
        if (on && dev.cleansky.Settings.uiOnly()) {
            Chat.info("\u00a7c\"UI Features Only\" is on (/cs gui > Settings).");
            return;
        }
        Config.get().autoClaimRafflesEnabled = on;
        Config.save();
    }

    private static void resetCounters() {
        rafflesOpened = 0;
        compensationPrizeCount = 0;
        itemsWon.clear();
    }

    private static void onTick(Minecraft mc) {
        while (KeyBinds.AUTO_RAFFLE_CLAIMER.consumeClick()) {
            boolean on = Config.get().autoClaimRafflesEnabled;
            if (on && (state == State.INTERRUPTED || state == State.DONE)) {
                resetCounters();
                transition(State.FIND_MENU, 250, "Opening raffle menu...", null);
                Chat.info("\u00a7aAuto Claim Raffles restarted.");
            } else {
                setEnabled(!on);
            }
        }
        boolean enabled = Config.get().autoClaimRafflesEnabled;
        if (enabled && !wasEnabled) {
            resetCounters();
            transition(State.FIND_MENU, 250, "Opening raffle menu...", null);
            Chat.info("\u00a7aAuto Claim Raffles enabled.");
        } else if (!enabled && wasEnabled) {
            transition(State.IDLE, 0, "Idle", null);
            Chat.info("\u00a7cAuto Claim Raffles disabled.");
        }
        wasEnabled = enabled;
        if (!enabled) {
            return;
        }
        if (!ScoreboardUtil.inSkyblock()) {
            status = "Waiting for SkyBlock...";
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        String title = screenTitle(containerScreen());
        if (!title.equals(lastScreenTitle)) {
            lastScreenTitle = title;
            screenOpenedAt = System.currentTimeMillis();
        }
        if (System.currentTimeMillis() < nextActionAt) {
            return;
        }
        switch (state) {
            case IDLE -> transition(State.FIND_MENU, 150, "Opening raffle menu...", null);
            case FIND_MENU -> handleFindMenu();
            case WAIT_SBMENU -> handleSbMenu();
            case WAIT_RAFFLE_BOX -> handleRaffleBox();
            case PREVIOUS_RAFFLES -> handlePreviousRaffles();
            case REVEAL -> handleRevealMenu();
            case WAIT_CLAIM -> handleClaimWait();
            case REOPEN_MENU -> handleReopenMenu();
            case DONE -> status = "All Raffles Claimed!";
            case INTERRUPTED -> status = "Interrupted.. Use Keybind to Restart!";
        }
        if (player.isRemoved()) {
            transition(State.FIND_MENU, 1000, "Waiting for player...", null);
        }
    }

    // ------------------------------------------------------------------ states

    private static void handleFindMenu() {
        AbstractContainerScreen<?> screen = containerScreen();
        String title = screenTitle(screen);
        if (title.equalsIgnoreCase("Previous Raffles")) {
            transition(State.PREVIOUS_RAFFLES, 0, "Scanning previous raffles...", screenOpenedAt + 400);
        } else if (startsWithIgnoreCase(title, "Reveal:")) {
            transition(State.REVEAL, 0, "Revealing prize...", screenOpenedAt + 300);
        } else if (screen != null && findSlotByName(screen, "Year 500 Raffle of the Century") != null) {
            transition(State.WAIT_SBMENU, 100, "Opening Year 500 raffle box...", null);
        } else if (screen != null && findSlotByName(screen, "All Raffles") != null) {
            transition(State.WAIT_RAFFLE_BOX, 100, "Opening previous raffles...", null);
        } else {
            sendSbMenu();
            transition(State.WAIT_SBMENU, 700, "Opening SkyBlock menu...", null);
        }
    }

    private static void handleSbMenu() {
        AbstractContainerScreen<?> screen = containerScreen();
        if (screen == null) {
            if (System.currentTimeMillis() - lastCommandAt > 1500) {
                sendSbMenu();
            }
            nextActionAt = System.currentTimeMillis() + 500;
        } else if (screenTitle(screen).equalsIgnoreCase("Previous Raffles")) {
            transition(State.PREVIOUS_RAFFLES, 0, "Scanning previous raffles...", screenOpenedAt + 400);
        } else {
            Slot slot = findSlotByName(screen, "Year 500 Raffle of the Century");
            if (slot != null && clickSlot(screen, slot)) {
                transition(State.WAIT_RAFFLE_BOX, 650, "Opening raffle box...", null);
            } else if (System.currentTimeMillis() - stateEnteredAt > 5000) {
                sendSbMenu();
                transition(State.WAIT_SBMENU, 800, "Retrying SkyBlock menu...", null);
            } else {
                nextActionAt = System.currentTimeMillis() + 300;
            }
        }
    }

    private static void handleRaffleBox() {
        AbstractContainerScreen<?> screen = containerScreen();
        if (screen == null) {
            transition(State.REOPEN_MENU, 400, "Reopening raffle menu...", null);
        } else if (screenTitle(screen).equalsIgnoreCase("Previous Raffles")) {
            transition(State.PREVIOUS_RAFFLES, 0, "Scanning previous raffles...", screenOpenedAt + 400);
        } else {
            Slot slot = findSlotByName(screen, "All Raffles");
            if (slot != null && clickSlot(screen, slot)) {
                transition(State.PREVIOUS_RAFFLES, 700, "Opening previous raffles...", null);
            } else if (System.currentTimeMillis() - stateEnteredAt > 5000) {
                transition(State.FIND_MENU, 500, "Retrying raffle menu...", null);
            } else {
                nextActionAt = System.currentTimeMillis() + 300;
            }
        }
    }

    private static void handlePreviousRaffles() {
        AbstractContainerScreen<?> screen = containerScreen();
        if (screen == null || !screenTitle(screen).equals("Previous Raffles")) {
            interrupt();
        } else if (System.currentTimeMillis() < screenOpenedAt + 400) {
            nextActionAt = screenOpenedAt + 400;
        } else {
            Slot reveal = findRevealPrizeSlot(screen);
            if (reveal != null && clickSlot(screen, reveal)) {
                transition(State.REVEAL, 650, "Opening reveal menu...", null);
            } else if (shouldWaitForLore(screen)) {
                status = "Waiting for raffle lore...";
                nextActionAt = System.currentTimeMillis() + 250;
            } else {
                Slot next = findSlotByName(screen, "Next Page");
                if (next != null && clickSlot(screen, next)) {
                    transition(State.PREVIOUS_RAFFLES, 650, "Checking next page...", null);
                } else {
                    transition(State.DONE, 0, "All Raffles Claimed!", null);
                }
            }
        }
    }

    private static void handleRevealMenu() {
        AbstractContainerScreen<?> screen = containerScreen();
        if (screen == null || !startsWithIgnoreCase(screenTitle(screen), "Reveal:")) {
            interrupt();
        } else if (System.currentTimeMillis() < screenOpenedAt + 300) {
            nextActionAt = screenOpenedAt + 300;
        } else {
            Slot reveal = findClickableRevealSlot(screen);
            if (reveal != null && clickSlot(screen, reveal)) {
                transition(State.WAIT_CLAIM, 700, "Waiting for prize...", null);
            } else {
                Slot claim = findClickablePrizeSlot(screen);
                if (claim == null || !clickClaim(screen, claim)) {
                    nextActionAt = System.currentTimeMillis() + 300;
                }
            }
        }
    }

    private static void handleClaimWait() {
        AbstractContainerScreen<?> screen = containerScreen();
        if (screen == null || !startsWithIgnoreCase(screenTitle(screen), "Reveal:")) {
            interrupt();
            return;
        }
        Slot claim = findClickablePrizeSlot(screen);
        if (claim != null && clickClaim(screen, claim)) {
            return;
        }
        long now = System.currentTimeMillis();
        Slot reveal = findClickableRevealSlot(screen);
        if (reveal != null && now - lastClickAt > 3000 && clickSlot(screen, reveal)) {
            transition(State.WAIT_CLAIM, 900, "Retrying reveal click...", null);
        } else if (now - stateEnteredAt > 14000) {
            transition(State.FIND_MENU, 800, "Reveal timed out, retrying...", null);
        } else {
            status = "Waiting for prize...";
            nextActionAt = now + 350;
        }
    }

    private static boolean clickClaim(AbstractContainerScreen<?> screen, Slot slot) {
        if (!clickSlot(screen, slot)) {
            return false;
        }
        rafflesOpened++;
        transition(State.REOPEN_MENU, 900, "Claimed raffle, reopening...", null);
        return true;
    }

    private static void handleReopenMenu() {
        String title = screenTitle(containerScreen());
        if (title.equalsIgnoreCase("Previous Raffles")) {
            transition(State.PREVIOUS_RAFFLES, 0, "Scanning previous raffles...", screenOpenedAt + 400);
        } else if (startsWithIgnoreCase(title, "Reveal:")) {
            transition(State.WAIT_CLAIM, 500, "Waiting for prize claim...", null);
        } else {
            sendSbMenu();
            transition(State.WAIT_SBMENU, 800, "Reopening SkyBlock menu...", null);
        }
    }

    private static void transition(State newState, long delayMs, String newStatus, Long delayUntil) {
        state = newState;
        status = newStatus;
        stateEnteredAt = System.currentTimeMillis();
        nextActionAt = delayUntil != null ? delayUntil : stateEnteredAt + delayMs;
    }

    private static void interrupt() {
        transition(State.INTERRUPTED, 0, "Interrupted.. Use Keybind to Restart!", null);
    }

    private static void sendSbMenu() {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (mc.player != null && mc.getConnection() != null && now - lastCommandAt >= 1000) {
            mc.getConnection().sendCommand("sbmenu");
            lastCommandAt = now;
        }
    }

    // ------------------------------------------------------------------ menu helpers

    private static AbstractContainerScreen<?> containerScreen() {
        return Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> s ? s : null;
    }

    private static String screenTitle(AbstractContainerScreen<?> screen) {
        return screen == null ? "" : clean(screen.getTitle().getString());
    }

    private static List<Slot> topSlots(AbstractContainerScreen<?> screen) {
        LocalPlayer player = Minecraft.getInstance().player;
        List<Slot> out = new ArrayList<>();
        for (Slot s : screen.getMenu().slots) {
            if (player == null || s.container != player.getInventory()) {
                out.add(s);
            }
        }
        return out;
    }

    private static Slot findSlotByName(AbstractContainerScreen<?> screen, String name) {
        for (Slot s : topSlots(screen)) {
            if (!s.getItem().isEmpty() && containsIgnoreCase(clean(s.getItem().getHoverName().getString()), name)) {
                return s;
            }
        }
        return null;
    }

    /** Top-most, then right-most slot whose lore says "Click to reveal your prize!" (original order). */
    private static Slot findRevealPrizeSlot(AbstractContainerScreen<?> screen) {
        return topSlots(screen).stream()
                .filter(s -> !s.getItem().isEmpty() && loreContains(s.getItem(), "Click to reveal your prize!"))
                .min(Comparator.<Slot>comparingInt(s -> s.y).thenComparing(Comparator.<Slot>comparingInt(s -> s.x).reversed()))
                .orElse(null);
    }

    private static Slot findClickableRevealSlot(AbstractContainerScreen<?> screen) {
        for (Slot s : topSlots(screen)) {
            ItemStack st = s.getItem();
            if (!st.isEmpty() && containsIgnoreCase(clean(st.getHoverName().getString()), "Raffle") && loreContains(st, "Click to")) {
                return s;
            }
        }
        return null;
    }

    private static Slot findClickablePrizeSlot(AbstractContainerScreen<?> screen) {
        for (Slot s : topSlots(screen)) {
            ItemStack st = s.getItem();
            if (!st.isEmpty() && !containsIgnoreCase(clean(st.getHoverName().getString()), "Raffle") && loreContains(st, "Click to")) {
                return s;
            }
        }
        return null;
    }

    private static boolean shouldWaitForLore(AbstractContainerScreen<?> screen) {
        long now = System.currentTimeMillis();
        if (now - screenOpenedAt < 900) {
            return true;
        }
        List<Slot> raffles = new ArrayList<>();
        for (Slot s : topSlots(screen)) {
            if (!s.getItem().isEmpty() && containsIgnoreCase(clean(s.getItem().getHoverName().getString()), "Raffle")) {
                raffles.add(s);
            }
        }
        if (raffles.isEmpty()) {
            return false;
        }
        for (Slot s : raffles) {
            if (!loreLines(s.getItem()).isEmpty()) {
                return false;
            }
        }
        return now - screenOpenedAt < 2500;
    }

    private static boolean clickSlot(AbstractContainerScreen<?> screen, Slot slot) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (mc.player == null || mc.gameMode == null || now - lastClickAt < 250) {
            return false;
        }
        mc.gameMode.handleContainerInput(screen.getMenu().containerId, slot.index, 0, ContainerInput.PICKUP, mc.player);
        lastClickAt = now;
        return true;
    }

    private static List<String> loreLines(ItemStack stack) {
        List<String> out = new ArrayList<>();
        ItemLore lore = stack.isEmpty() ? null : stack.get(DataComponents.LORE);
        if (lore != null) {
            for (Component line : lore.lines()) {
                out.add(clean(line.getString()));
            }
        }
        return out;
    }

    private static boolean loreContains(ItemStack stack, String text) {
        for (String line : loreLines(stack)) {
            if (containsIgnoreCase(line, text)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ chat + text

    private static void parseRaffleWin(Component message) {
        if (!Config.get().autoClaimRafflesEnabled) {
            return;
        }
        String clean = clean(message.getString());
        if (COMPENSATION.matcher(clean).find()) {
            compensationPrizeCount++;
            return;
        }
        Matcher m = RAFFLE_WIN.matcher(clean);
        LocalPlayer player = Minecraft.getInstance().player;
        if (m.find() && player != null && containsIgnoreCase(m.group(1), player.getName().getString())) {
            String item = m.group(2).trim();
            if (!item.isBlank()) {
                itemsWon.add(item);
            }
        }
    }

    private static String clean(String text) {
        return COLOR.matcher(text).replaceAll("").replace("\ufffd", "").trim();
    }

    private static boolean containsIgnoreCase(String haystack, String needle) {
        return haystack.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT));
    }

    private static boolean startsWithIgnoreCase(String s, String prefix) {
        return s.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    // ------------------------------------------------------------------ HUD

    private static void renderHud(GuiGraphicsExtractor context, DeltaTracker delta) {
        if (!Config.get().autoClaimRafflesEnabled) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        var font = mc.font;
        String title = "CleanSky Raffle Opener [500]";
        List<String> lines = new ArrayList<>();
        lines.add("Raffles opened: " + String.format(Locale.US, "%,d", rafflesOpened));
        lines.add("Items won:");
        List<String> items = new ArrayList<>();
        if (compensationPrizeCount > 0) {
            items.add("Compensation Prizes (" + compensationPrizeCount + ")");
        }
        items.addAll(itemsWon);
        if (items.isEmpty()) {
            lines.add("None yet");
        } else {
            lines.addAll(items.subList(0, Math.min(10, items.size())));
            if (items.size() > 10) {
                lines.add("..and " + (items.size() - 10) + " more!");
            }
        }
        lines.add(state == State.DONE ? "All Raffles Claimed!" : status);

        int body = 0;
        for (String l : lines) {
            body = Math.max(body, font.width(l));
        }
        int w = Math.max(font.width(title) + 24, body + 18);
        int h = 14 + font.lineHeight + 10 + lines.size() * (font.lineHeight + 3) + 8;
        int x = Math.max(mc.getWindow().getGuiScaledWidth() - 230, 10);
        int y = 10;
        context.fill(x, y, x + w, y + h, 0xCC0D1018);
        context.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xD8161B26);
        context.fill(x + 3, y + 3, x + w - 3, y + 18, 0xAA332B13);
        Jooon26Outline.draw(context, x, y, w, h, 0xFFFFD257);
        Jooon26Outline.draw(context, x + 1, y + 1, w - 2, h - 2, 0xFF8F7425);
        text(context, title, x + (w - font.width(title)) / 2, y + 5, 0xFFFFE184);
        int ly = y + 24;
        for (int i = 0; i < lines.size(); i++) {
            int color = i == lines.size() - 1 ? (state == State.DONE ? 0xFF83FF93 : 0xFFFFD257) : 0xFFEDE8D0;
            text(context, lines.get(i), x + 8, ly, color);
            ly += font.lineHeight + 3;
        }
    }

    private static void text(GuiGraphicsExtractor context, String s, int x, int y, int color) {
        var font = Minecraft.getInstance().font;
        context.text(font, s, x + 1, y + 1, 0xFF18130A);
        context.text(font, s, x, y, color);
    }
}
