package dev.cleansky.features.jerry;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Perkpocalypse Mayor display: while Jerry is mayor, the "Perkpocalypse" mayor rotates every 6 hours.
 * Open the Calendar once; this reads "Mayor Jerry"'s lore ("Perkpocalypse Perks:" and the first perk
 * under it), works out which mayor that perk belongs to, and shows "Current Perkpocalypse Mayor:
 * <name>" in the top-left until the next rotation. Same perk table, calendar title rule and rotation
 * maths (epoch, 6 h rotation, 124 h Skyblock year) as the reference mod's MayorDisplay /
 * PerkpocalypseRules. The result is saved in the config so it survives a restart.
 */
public final class MayorDisplay {
    private static final Pattern COLOR = Pattern.compile("(?i)\u00a7[0-9A-FK-OR]");
    private static final Pattern CALENDAR_MONTH = Pattern.compile("(?:Early |Late )?(?:Spring|Summer|Autumn|Winter), Year \\d+");
    private static final long YEAR = 446_400_000L;
    private static final long ROTATION = 21_600_000L;
    private static final long ELECTION_ORIGIN = 1_559_934_900_000L;

    private static final Map<String, String> MAYOR_COLORS = new LinkedHashMap<>();
    private static final Map<String, List<String>> PERKS = new LinkedHashMap<>();

    static {
        put("Aatrox", "\u00a7c", "SLASHED Pricing", "Slayer XP Buff", "Pathfinder");
        put("Cole", "\u00a79", "Prospection", "Mining XP Buff", "Mining Fiesta", "Molten Forge");
        put("Diana", "\u00a7d", "Huntress' Intuition", "Mythological Ritual", "Pet XP Buff", "Sharing is Caring", "Lucky!");
        put("Diaz", "\u00a76", "Volume Trading", "Shopping Spree", "Stock Exchange", "Long Term Investment");
        put("Finnegan", "\u00a7e", "Grand Feast", "GOATed", "Blooming Business", "Pest Eradicator", "Pelt-pocalypse");
        put("Foxy", "\u00a75", "Sweet Benevolence", "A Time for Giving", "Chivalrous Carnival", "Extra Event",
                "Extra Event (Mining)", "Extra Event (Fishing)", "Extra Event (Spooky)");
        put("Marina", "\u00a7b", "Fishing XP Buff", "Luck of the Sea 2.0", "Fishing Festival", "Double Trouble");
        put("Paul", "\u00a7c", "Marauder", "EZPZ", "Benediction");
    }

    private MayorDisplay() {}

    private static void put(String mayor, String color, String... perks) {
        MAYOR_COLORS.put(mayor, color);
        PERKS.put(mayor, List.of(perks));
    }

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> container && isCalendar(container.getTitle().getString())) {
                ScreenEvents.afterTick(screen).register(s -> readCalendar(container));
            }
        });
        dev.cleansky.gui.MovableHud.register("mayor_display", "Perkpocalypse Mayor", (gw, gh) -> new int[] {gw - 204, 3, 200, 11}, MayorDisplay::render);
    }

    private static String plain(String text) {
        return COLOR.matcher(text).replaceAll("").trim();
    }

    private static boolean isCalendar(String title) {
        String t = plain(title);
        return t.equals("Calendar and Events") || CALENDAR_MONTH.matcher(t).matches();
    }

    static long nextExpiry(long now) {
        long termStart = ELECTION_ORIGIN + Math.floorDiv(now - ELECTION_ORIGIN, YEAR) * YEAR;
        long nextRotation = termStart + ((now - termStart) / ROTATION + 1) * ROTATION;
        return Math.min(nextRotation, termStart + YEAR);
    }

    private static void readCalendar(AbstractContainerScreen<?> screen) {
        if (!Config.get().mayorDisplayEnabled) {
            return;
        }
        for (Slot slot : screen.getMenu().slots) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || !plain(stack.getHoverName().getString()).equals("Mayor Jerry")) {
                continue;
            }
            ItemLore lore = stack.get(DataComponents.LORE);
            if (lore == null) {
                return;
            }
            List<String> lines = new ArrayList<>();
            for (Component line : lore.lines()) {
                lines.add(plain(line.getString()));
            }
            int section = lines.indexOf("Perkpocalypse Perks:");
            if (section < 0) {
                return;
            }
            String firstPerk = null;
            for (int i = section + 1; i < lines.size(); i++) {
                if (!lines.get(i).isEmpty()) {
                    firstPerk = lines.get(i);
                    break;
                }
            }
            if (firstPerk == null) {
                return;
            }
            for (Map.Entry<String, List<String>> e : PERKS.entrySet()) {
                if (e.getValue().contains(firstPerk)) {
                    long now = System.currentTimeMillis();
                    Config.get().perkpocalypseMayor = e.getKey();
                    Config.get().perkpocalypseExpiresAt = nextExpiry(now);
                    Config.save();
                    return;
                }
            }
            return;
        }
    }

    private static void render(GuiGraphicsExtractor context, DeltaTracker deltaTracker) {
        Config cfg = Config.get();
        if (!cfg.mayorDisplayEnabled) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        long now = System.currentTimeMillis();
        String text;
        String mayor = cfg.perkpocalypseMayor;
        if (mayor != null && !mayor.isEmpty() && cfg.perkpocalypseExpiresAt > now
                && cfg.perkpocalypseExpiresAt == nextExpiry(now)) {
            long mins = (cfg.perkpocalypseExpiresAt - now) / 60_000L;
            text = "\u00a7eCurrent Perkpocalypse Mayor: " + MAYOR_COLORS.getOrDefault(mayor, "\u00a7f") + mayor
                    + " \u00a77(" + (mins / 60) + "h " + (mins % 60) + "m)";
        } else {
            text = "\u00a7eCurrent Perkpocalypse Mayor: \u00a77unknown (open the Calendar)";
        }
        int width = mc.getWindow().getGuiScaledWidth();
        context.text(mc.font, text, width - mc.font.width(text) - 4, 4, 0xFFFFFFFF);
    }
}
