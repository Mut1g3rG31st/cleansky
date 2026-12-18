package dev.cleansky;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Registry of everything that shows up in the GUI. A new feature only has to call
 * {@link #register(String, Setting)} once; the screen builds itself from this list.
 *
 * Every setting carries a {@code risky} flag. Risky means: this automates clicking menus on the
 * player's behalf in a way that goes beyond a single 1:1 keypress-to-click substitute, i.e. it is the
 * kind of thing Hypixel's rules may call automation. Risky settings get a small warning badge in the
 * GUI ("UAYOR" = Use At Your Own Risk) so the player always sees it, not just once in a chat message.
 */
public final class Settings {
    public interface Setting {
        String name();

        String description();

        boolean risky();
    }

    public record Toggle(String name, String description, boolean risky, BooleanSupplier get, Consumer<Boolean> set)
            implements Setting {}

    public record IntValue(String name, String description, boolean risky, IntSupplier get, IntConsumer set,
                           int min, int max, int step, String unit) implements Setting {}

    /** A one-shot button: pressing it runs an action immediately, it has no ON/OFF state. */
    public record Action(String name, String description, boolean risky, Runnable run) implements Setting {}

    private static final Map<String, List<Setting>> CATEGORIES = new LinkedHashMap<>();

    private Settings() {}

    public static void register(String category, Setting setting) {
        CATEGORIES.computeIfAbsent(category, k -> new ArrayList<>()).add(setting);
    }

    public static Map<String, List<Setting>> categories() {
        return Collections.unmodifiableMap(CATEGORIES);
    }

    public static void init() {
        Config cfg = Config.get();

        register("General", new Toggle("Fullbright",
                "Permanent night vision without particles or HUD icon.", false,
                () -> cfg.fullbright, v -> cfg.fullbright = v));

        register("Menus", new Toggle("Pet keybinds",
                "Keys 1-9 click pet slots while the Pets menu is open. A direct 1:1 substitute "
                        + "for clicking the slot yourself.", false,
                () -> cfg.petKeybinds, v -> cfg.petKeybinds = v));
        register("Menus", new Toggle("Wardrobe keybinds",
                "Bound keys send /wardrobe, click the slot and close the menu automatically.", true,
                () -> cfg.wardrobeKeybinds, v -> cfg.wardrobeKeybinds = v));
        register("Menus", new IntValue("Wardrobe click delay",
                "Ticks to wait after the menu has loaded (20 ticks = 1 second).", false,
                () -> cfg.wardrobeClickDelayTicks, v -> cfg.wardrobeClickDelayTicks = v,
                0, 40, 1, "ticks"));

        register("Bazaar", new Toggle("Bazaar quick trade",
                "/cs bz <item> buy|sell <amount>: opens the item's page and tries to pick that amount "
                        + "for you. Falls back to leaving the menu open for you to finish by hand "
                        + "if it can't find a matching preset.", true,
                () -> cfg.bazaarQuickTrade, v -> cfg.bazaarQuickTrade = v));
        register("Bazaar", new Toggle("Bazaar auto-sell",
                "/cs bz sell (or /cs bz sell sacks): opens the Bazaar, clicks \"Sell Inventory/Sacks "
                        + "Now\" and confirms it for you.", true,
                () -> cfg.bazaarAutoSell, v -> cfg.bazaarAutoSell = v));

        register("Menus", new Toggle("Auto Fusion button",
                "Adds an \"Auto Fusion\" button to any Rune/Attribute Fusion menu. While toggled on in "
                        + "that menu, it repeatedly clicks Fusion/Repeat Previous Fusion for you.", true,
                () -> cfg.autoFusion, v -> cfg.autoFusion = v));
        register("Menus", new IntValue("Auto Fusion click delay",
                "Minimum time between automatic fusion clicks.", false,
                () -> cfg.autoFusionDelayMs, v -> cfg.autoFusionDelayMs = v,
                50, 500, 25, "ms"));

        register("Menus", new Toggle("Loadout keybinds",
                "Keys 1-9 equip loadout slots 1-9 while the Loadouts menu is open. A direct 1:1 "
                        + "substitute for clicking the slot yourself.", false,
                () -> cfg.loadoutKeybinds, v -> cfg.loadoutKeybinds = v));
        register("Menus", new Toggle("Close loadout menu after equip",
                "Closes the Loadouts menu 3 seconds after you equip one.", false,
                () -> cfg.loadoutCloseAfterUse, v -> cfg.loadoutCloseAfterUse = v));

        register("Menus", new Toggle("Auto Rune Combine button",
                "Adds an \"Auto Rune Combine\" button to the Runic Pedestal menu. While on, it "
                        + "repeatedly combines duplicate runes for you.", true,
                () -> cfg.autoRuneCombine, v -> cfg.autoRuneCombine = v));
        register("Menus", new IntValue("Auto Rune Combine extra delay",
                "Extra pause added to each step, on top of the built-in timing.", false,
                () -> cfg.autoRuneCombineExtraDelayMs, v -> cfg.autoRuneCombineExtraDelayMs = v,
                0, 200, 25, "ms"));

        register("Menus", new Toggle("Chocolate Factory auto-upgrade button",
                "Adds an \"Auto Upgrade\" button to the Chocolate Factory menu. While on, it reads "
                        + "the prices and buys the cheapest cost-per-CPS upgrade you can afford, "
                        + "repeating until you turn it off.", true,
                () -> cfg.factoryHelper, v -> cfg.factoryHelper = v));

        register("Menus", new Toggle("Auto Book Combine button",
                "Adds an \"Auto Combine\" button to the book-combining menu. While on, it repeatedly "
                        + "combines matching enchanted books for you.", true,
                () -> cfg.autoBookCombine, v -> cfg.autoBookCombine = v));
        register("Menus", new Toggle("Auto Book Combine chat messages",
                "Shows start/stop/finished messages in chat for Auto Book Combine.", false,
                () -> cfg.autoBookCombineMessages, v -> cfg.autoBookCombineMessages = v));
        register("Menus", new IntValue("Auto Book Combine extra delay",
                "Extra pause added to each step, on top of the built-in timing.", false,
                () -> cfg.autoBookCombineDelayMs, v -> cfg.autoBookCombineDelayMs = v,
                0, 200, 25, "ms"));

        register("General", new Toggle("Wither Shield timer",
                "Shows a 5s countdown at the top of the screen after you use a Wither Shield. "
                        + "Uses two small mixins to notice the sound; they only read which vanilla "
                        + "sound/volume/pitch just played, nothing about your account or files.", false,
                () -> cfg.witherShieldOverlay, v -> cfg.witherShieldOverlay = v));

        register("Dojo", new Toggle("Dojo challenge tracking",
                "Shows a HUD with elapsed time, points, and (in Control) time bank while doing a "
                        + "Dojo challenge. Detection only for now, no discipline plays itself yet.", false,
                () -> cfg.dojoChallengeTracking, v -> cfg.dojoChallengeTracking = v));
        register("Dojo", new Toggle("Fully automatic Mastery",
                "Aims at and shoots the Mastery targets for you: full auto-combat, not a 1:1 click "
                        + "substitute. Sneak to pause/resume once it's running.", true,
                () -> cfg.fullyAutomaticMastery, v -> cfg.fullyAutomaticMastery = v));

        register("Dojo", new Toggle("Discipline sword assist",
                "In the Discipline challenge, cancels your swing and switches to the correct sword "
                        + "material if you attack a zombie with the wrong one, instead of wasting the "
                        + "hit. You still attack yourself; this only fixes the weapon.", false,
                () -> cfg.disciplineSwordAssist, v -> cfg.disciplineSwordAssist = v));
        register("Dojo", new Toggle("Fully automatic Discipline",
                "Finds, walks to, and fights Discipline zombies for you: full auto-combat with "
                        + "movement, not a 1:1 click substitute. Turns off the sword assist above "
                        + "while it's on. Sneak to pause/resume.", true,
                () -> cfg.fullyAutomaticDiscipline, v -> cfg.fullyAutomaticDiscipline = v));
        register("Menus", new Toggle("Auto Experiments",
                "Solves Chronomatron and Ultrasequencer at the Experimentation Table by remembering "
                        + "the shown sequence and clicking it back. Also toggleable on the Stakes screen.", true,
                () -> cfg.autoExperiments, v -> cfg.autoExperiments = v));
        register("Menus", new IntValue("Auto Experiments tick delay",
                "Ticks between Ultrasequencer clicks (original default: 2).", false,
                () -> cfg.autoExperimentsTickDelay, v -> cfg.autoExperimentsTickDelay = v, 1, 10, 1, "ticks"));
        register("Menus", new Toggle("Minion coin claimer",
                "Claims the coins from a minion's hopper when you open its menu.", true,
                () -> cfg.minionAutoClaim, v -> cfg.minionAutoClaim = v));

        register("Healing", new Toggle("Healing wands",
                "Uses your best Wand of Healing/Mending/Restoration/Atonement below the health threshold.", true,
                () -> cfg.healingWandEnabled, v -> cfg.healingWandEnabled = v));
        register("Healing", new IntValue("Wand health threshold", "Use below this % of max health (max 90).", false,
                () -> cfg.healingWandHealth, v -> cfg.healingWandHealth = v, 0, 90, 5, "%"));
        register("Healing", new IntValue("Wand cooldown", "Seconds between wand uses.", false,
                () -> cfg.healingWandCooldown, v -> cfg.healingWandCooldown = v, 1, 10, 1, "s"));
        register("Healing", new Toggle("Zombie swords",
                "Uses your best Zombie/Ornate/Florid Zombie Sword below the health threshold.", true,
                () -> cfg.healingSwordEnabled, v -> cfg.healingSwordEnabled = v));
        register("Healing", new IntValue("Sword health threshold", "Use below this % of max health (max 90).", false,
                () -> cfg.healingSwordHealth, v -> cfg.healingSwordHealth = v, 0, 90, 5, "%"));
        register("Healing", new IntValue("Sword cooldown", "Seconds between sword uses.", false,
                () -> cfg.healingSwordCooldown, v -> cfg.healingSwordCooldown = v, 1, 10, 1, "s"));
        register("Healing", new Toggle("Gloomlock Grimoire",
                "Uses the Gloomlock Grimoire below the health threshold.", true,
                () -> cfg.healingGloomlockEnabled, v -> cfg.healingGloomlockEnabled = v));
        register("Healing", new IntValue("Gloomlock health threshold", "Use below this % of max health (max 80).", false,
                () -> cfg.healingGloomlockHealth, v -> cfg.healingGloomlockHealth = v, 0, 80, 5, "%"));
        register("Healing", new IntValue("Gloomlock cooldown", "Seconds between Gloomlock uses.", false,
                () -> cfg.healingGloomlockCooldown, v -> cfg.healingGloomlockCooldown = v, 0, 10, 1, "s"));

        register("Jerry", new Toggle("Jerry alert",
                "Shows \"JERRY!\" above the hotbar when a Jerry spawns.", false,
                () -> cfg.jerryAlertEnabled, v -> cfg.jerryAlertEnabled = v));
        register("Jerry", new Toggle("Jerry alert sound", "Plays a ping with the Jerry alert.", false,
                () -> cfg.jerryAlertSoundEnabled, v -> cfg.jerryAlertSoundEnabled = v));
        register("Jerry", new Toggle("Jerry Box Opener",
                "Lets the J key (rebindable) toggle automatic opening of the Jerry Box in your hand.", true,
                () -> cfg.jerryBoxOpenerEnabled, v -> cfg.jerryBoxOpenerEnabled = v));
        register("Jerry", new Toggle("Perkpocalypse mayor display",
                "Shows the current Perkpocalypse mayor in the top-right. Open the Calendar once to read it.", false,
                () -> cfg.mayorDisplayEnabled, v -> cfg.mayorDisplayEnabled = v));

        register("Dojo", new Toggle("Fully automatic Force",
                "Walks to and hits the highest-value zombies, never the negative ones, and won't step "
                        + "off the platform edge. Full auto-combat. Sneak to pause/resume.", true,
                () -> cfg.fullyAutomaticForce, v -> cfg.fullyAutomaticForce = v));
    }
}
