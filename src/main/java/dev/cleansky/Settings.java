package dev.cleansky;

import dev.cleansky.render.EspColor;
import dev.cleansky.features.skyblockpack.SkyblockPack;
import dev.cleansky.features.custommobesp.CustomMobEspEditorScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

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

    /** A short text value edited in place (e.g. a #RRGGBB color); {@code valid} decides when it is stored. */
    public record Text(String name, String description, boolean risky, java.util.function.Supplier<String> get,
                       Consumer<String> set, int maxLength, java.util.function.Predicate<String> valid) implements Setting {}

    /** A one-shot button: pressing it runs an action immediately, it has no ON/OFF state. */
    public record Action(String name, String description, boolean risky, Runnable run) implements Setting {}

    private static final Map<String, List<Setting>> CATEGORIES = new LinkedHashMap<>();

    /**
     * Toggles without the UAYOR badge that still act for the player (click slots, close menus, swap
     * items, send commands). Together with every risky toggle they are locked by "UI Features Only".
     */
    private static final java.util.Set<String> NON_UI_TOGGLES = java.util.Set.of(
            "Pet keybinds",
            "Slot binds",
            "Loadout keybinds",
            "Close loadout menu after equip",
            "Auto-close secret chests",
            "Discipline sword assist",
            "Only boss hittable during boss",
            "Enable Fast Join: Catacombs (/f)",
            "Enable Fast Join: Master Mode (/m)",
            "Enable Fast Join: Kuudra (/t)");
    private static final String SETTINGS_CATEGORY = "Settings";

    private Settings() {}

    public static void register(String category, Setting setting) {
        CATEGORIES.computeIfAbsent(category, k -> new ArrayList<>()).add(setting);
    }

    public static Map<String, List<Setting>> categories() {
        return Collections.unmodifiableMap(CATEGORIES);
    }

    /** True while the "UI Features Only" switch is on. */
    public static boolean uiOnly() {
        return Config.get().uiOnlyMode;
    }

    /** A toggle that does something for the player instead of only showing something. */
    public static boolean isAutomation(String category, Setting setting) {
        return setting instanceof Toggle && !SETTINGS_CATEGORY.equals(category)
                && (setting.risky() || NON_UI_TOGGLES.contains(setting.name()));
    }

    /** Locked = greyed out in the GUI and forced off, because "UI Features Only" is on. */
    public static boolean locked(String category, Setting setting) {
        return uiOnly() && isAutomation(category, setting);
    }

    /**
     * Switches "UI Features Only". On: remembers every non-UI toggle that is on and turns it off.
     * Off: turns the remembered toggles back on.
     */
    public static void setUiOnly(boolean on) {
        Config cfg = Config.get();
        if (on == cfg.uiOnlyMode) {
            return;
        }
        if (on) {
            cfg.uiOnlyRestore.clear();
            forEachAutomation((key, toggle) -> {
                if (toggle.get().getAsBoolean()) {
                    cfg.uiOnlyRestore.add(key);
                    toggle.set().accept(false);
                }
            });
            cfg.uiOnlyMode = true;
        } else {
            cfg.uiOnlyMode = false;
            forEachAutomation((key, toggle) -> {
                if (cfg.uiOnlyRestore.contains(key)) {
                    toggle.set().accept(true);
                }
            });
            cfg.uiOnlyRestore.clear();
        }
        Config.save();
    }

    /**
     * Every tick: while "UI Features Only" is on, anything that switched a non-UI toggle back on
     * (keybind, command, in-menu button, edited config file) is switched off again.
     */
    private static void enforceUiOnly() {
        if (!uiOnly()) {
            return;
        }
        boolean[] changed = {false};
        forEachAutomation((key, toggle) -> {
            if (toggle.get().getAsBoolean()) {
                toggle.set().accept(false);
                changed[0] = true;
            }
        });
        if (changed[0]) {
            Config.save();
        }
    }

    private static void forEachAutomation(java.util.function.BiConsumer<String, Toggle> action) {
        for (Map.Entry<String, List<Setting>> entry : CATEGORIES.entrySet()) {
            for (Setting setting : entry.getValue()) {
                if (setting instanceof Toggle toggle && isAutomation(entry.getKey(), setting)) {
                    action.accept(entry.getKey() + "/" + toggle.name(), toggle);
                }
            }
        }
    }

    public static void init() {
        Config cfg = Config.get();

        register("General", new Toggle("No Fog",
                "Removes the fog (air, rain, water, lava, blindness). The fade at your render distance stays. Purely visual. Not in the original.", false,
                () -> cfg.noFog, v -> cfg.noFog = v));
        register("General", new Toggle("No Fire",
                "Hides the fire overlay in front of your eyes while burning. Purely visual. Not in the original.", false,
                () -> cfg.noFire, v -> cfg.noFire = v));
        register("General", new Toggle("No Hurt Cam",
                "The camera no longer shakes when you take damage. Purely visual. Not in the original.", false,
                () -> cfg.noHurtCam, v -> cfg.noHurtCam = v));
        register("General", new Toggle("No View Bobbing",
                "Camera and hand no longer sway while walking. Purely visual. Not in the original.", false,
                () -> cfg.noViewBobbing, v -> cfg.noViewBobbing = v));
        register("General", new IntValue("Zoom factor",
                "How far the Zoom key (hold, C by default; Options > Controls > CleanSky) zooms in. Not in the original.", false,
                () -> cfg.zoomFactor, v -> cfg.zoomFactor = v, 2, 10, 1, "x"));
        register("General", new Toggle("Ability cooldown HUD",
                "Countdown for item abilities after use (from the action bar and the item's \"Cooldown:\" lore). Movable in /cs huds. Not in the original.", false,
                () -> cfg.abilityCooldownHud, v -> cfg.abilityCooldownHud = v));
        register("General", new Toggle("No Weather",
                "Rain and snow are not drawn. Purely visual. Not in the original.", false,
                () -> cfg.noWeather, v -> cfg.noWeather = v));
        register("General", new Toggle("Fullbright",
                "Permanent night vision without particles or HUD icon.", false,
                () -> cfg.fullbright, v -> cfg.fullbright = v));
        register("General", new Toggle("Hyperion third person",
                "Switches to third person while a Hyperion is in your hand and back to first person when you "
                        + "put it away. F5 still works while holding it. Not in the original.", false,
                () -> cfg.hyperionThirdPerson, v -> cfg.hyperionThirdPerson = v));
        register("General", new IntValue("Render opacity",
                "How strong all ESP boxes, outlines and lines are drawn (100 % = as before). Not in the original.", false,
                () -> cfg.renderOpacity, v -> cfg.renderOpacity = v, 50, 400, 25, "%"));
        register("General", new Toggle("Hide effects in inventory",
                "Removes the potion effect list next to the inventory (effects still work). Not in the original.", false,
                () -> cfg.hideInventoryEffects, v -> cfg.hideInventoryEffects = v));
        register("General", new Toggle("Hide effect icons on HUD",
                "Removes the potion effect icons in the top right corner. Not in the original.", false,
                () -> cfg.hideHudEffects, v -> cfg.hideHudEffects = v));
        register("General", new Toggle("Disable second person",
                "F5 skips the front view: only first person and third person from behind. Not in the original.", false,
                () -> cfg.disableSecondPerson, v -> cfg.disableSecondPerson = v));
        register("Particles", new Toggle("Disable all particles", "No particles at all (only on your screen). Not in the original.", false,
                () -> cfg.particlesDisableAll, v -> cfg.particlesDisableAll = v));
        register("Particles", new Toggle("Explosions", "Hides explosion particles. Not in the original.", false,
                () -> cfg.particlesExplosion, v -> cfg.particlesExplosion = v));
        register("Particles", new Toggle("Crits & sweeps", "Hides crit, enchanted-hit and sweep particles. Not in the original.", false,
                () -> cfg.particlesCrit, v -> cfg.particlesCrit = v));
        register("Particles", new Toggle("Damage & hearts", "Hides damage indicator and heart particles. Not in the original.", false,
                () -> cfg.particlesDamage, v -> cfg.particlesDamage = v));
        register("Particles", new Toggle("Smoke & clouds", "Hides smoke, poof and cloud particles. Not in the original.", false,
                () -> cfg.particlesSmoke, v -> cfg.particlesSmoke = v));
        register("Particles", new Toggle("Portal & enchant", "Hides portal, witch and enchant particles. Not in the original.", false,
                () -> cfg.particlesPortal, v -> cfg.particlesPortal = v));
        register("Particles", new Toggle("Fireworks", "Hides firework particles. Not in the original.", false,
                () -> cfg.particlesFirework, v -> cfg.particlesFirework = v));
        register("Particles", new Toggle("Water & bubbles", "Hides splash, bubble, fishing and rain particles. Not in the original.", false,
                () -> cfg.particlesWater, v -> cfg.particlesWater = v));
        register("Particles", new Toggle("Block breaking", "Hides block break/crack particles. Not in the original.", false,
                () -> cfg.particlesBlockBreak, v -> cfg.particlesBlockBreak = v));
        register("Particles", new Text("Other particles", "Particle ids to hide, comma separated (e.g. flame, dust, note).", false,
                () -> cfg.particlesCustom, v -> cfg.particlesCustom = v, 256, v -> true));
        register("General", new Toggle("Implosion damage display",
                "Hides \"Your Implosion hit X enemies for Y damage.\" from chat and shows the damage under the "
                        + "crosshair instead (adds up quick casts). Not in the original.", false,
                () -> cfg.implosionDisplay, v -> cfg.implosionDisplay = v));

        register("Player Model", new Toggle("Spin",
                "Your model spins like crazy, only on your screen (F5). Your real view, aim and what others and the server see stay "
                        + "the same. Also /cs spin or a key (Controls > CleanSky). Not in the original.", false,
                () -> cfg.modelSpin, v -> cfg.modelSpin = v));
        register("Player Model", new IntValue("Spin speed", "Degrees per second (360 = one turn).", false,
                () -> cfg.modelSpinSpeed, v -> cfg.modelSpinSpeed = v, 90, 3600, 90, "\u00b0/s"));
        register("Player Model", new Toggle("Spin: jitter", "Jumps between directions and shakes instead of turning smoothly.", false,
                () -> cfg.modelSpinJitter, v -> cfg.modelSpinJitter = v));
        register("Player Model", new Toggle("Spin: look down", "The head of your spinning model looks at the ground.", false,
                () -> cfg.modelSpinLookDown, v -> cfg.modelSpinLookDown = v));
        register("Player Model", new Action("Choose skin",
                "Wear any skin file or 3D model (.glb, or Bedrock Geometry from Blockbench; also /cs skin). Only you see it. Not in the original.", false,
                dev.cleansky.gui.SkinScreen::request));
        register("Player Model", new IntValue("3D model detail", "Most triangles of a .glb model; bigger ones are simplified while loading. "
                + "Less = more FPS.", false, () -> cfg.customModelDetail, v -> {
                    cfg.customModelDetail = v;
                    dev.cleansky.features.CustomSkin.reload();
                }, 10, 300, 10, "k"));
        register("Player Model", new Toggle("Move 3D models without a skeleton",
                "Legs and head of an upright .glb model without bones move by body height. Off = it stands still.", false,
                () -> cfg.customModelAutoMove, v -> {
                    cfg.customModelAutoMove = v;
                    dev.cleansky.features.CustomSkin.reload();
                }));
        register("Auto Walk", new Toggle("Auto Walk",
                "/cs walk <x> <y> <z>, /cs walk npc <name>, /cs walk stop: finds a way and walks it. Any movement key stops it. "
                        + "Automation can get you banned. As a command not in the original.", true,
                () -> cfg.autoWalk, v -> cfg.autoWalk = v));
        register("Auto Walk", new Toggle("Show path", "Draws the way that is being walked.", false,
                () -> cfg.autoWalkShowPath, v -> cfg.autoWalkShowPath = v));
        register("Player Model", new Toggle("Hide own armor",
                "Your own armor (and head helmets) isn't drawn on your model; others still see it. Purely visual. Not in the original.", false,
                () -> cfg.hideOwnArmor, v -> cfg.hideOwnArmor = v));
        register("Held Item", new Toggle("Custom held item position",
                "Moves your first-person hand (also when empty) and scales the held item. Purely visual. Not in the original.", false,
                () -> cfg.heldItemCustom, v -> cfg.heldItemCustom = v));
        register("Held Item", new IntValue("X (left/right)", "Sideways offset in 1/100 block (mirrored for the left hand).", false,
                () -> cfg.heldItemX, v -> cfg.heldItemX = v, -150, 150, 5, ""));
        register("Held Item", new IntValue("Y (down/up)", "Height offset in 1/100 block.", false,
                () -> cfg.heldItemY, v -> cfg.heldItemY = v, -150, 150, 5, ""));
        register("Held Item", new IntValue("Z (forward/back)", "Depth offset in 1/100 block (negative = further away).", false,
                () -> cfg.heldItemZ, v -> cfg.heldItemZ = v, -150, 150, 5, ""));
        register("Held Item", new IntValue("Size", "Size of the held item in percent (scales around the grip; position and swing stay as set).", false,
                () -> cfg.heldItemScale, v -> cfg.heldItemScale = v, 20, 200, 5, "%"));
        register("Held Item", new IntValue("Swing speed",
                "Speed of your own arm-swing animation in percent (100 = normal). Only the animation; attacks, packets and cooldowns are unchanged. Not in the original.", false,
                () -> cfg.swingSpeed, v -> cfg.swingSpeed = v, 25, 300, 5, "%"));
        register("Held Item", new Action("Reset held item", "Sets X, Y, Z back to 0, size and swing speed to 100 %.", false,
                () -> { cfg.heldItemX = 0; cfg.heldItemY = 0; cfg.heldItemZ = 0; cfg.heldItemScale = 100; cfg.swingSpeed = 100; }));
        register("Player Model", new Toggle("Custom player model size",
                "Changes the size of your own player model, only on your screen (F5, inventory). Hitbox and what "
                        + "others see stay the same. Not in the original.", false,
                () -> cfg.playerModelEnabled, v -> cfg.playerModelEnabled = v));
        register("Player Model", new IntValue("Height", "Model height in percent (100 = normal).", false,
                () -> cfg.playerModelHeightPct, v -> cfg.playerModelHeightPct = v, 10, 300, 5, "%"));
        register("Player Model", new IntValue("Width", "Model width (shoulder to shoulder) in percent.", false,
                () -> cfg.playerModelWidthPct, v -> cfg.playerModelWidthPct = v, 10, 300, 5, "%"));
        register("Player Model", new IntValue("Length", "Model depth (front to back) in percent.", false,
                () -> cfg.playerModelLengthPct, v -> cfg.playerModelLengthPct = v, 10, 300, 5, "%"));
        register("Player Model", new Toggle("Custom size for other players",
                "Uses the sizes set with /cs model <player> <height> <width> <length> (list: /cs model list, "
                        + "remove: /cs model <player> reset). Only on your screen. Not in the original.", false,
                () -> cfg.playerModelOthersEnabled, v -> cfg.playerModelOthersEnabled = v));
        register("Player Model", new Action("Reset size", "Sets height, width and length back to 100 %.", false,
                () -> {
                    cfg.playerModelHeightPct = 100;
                    cfg.playerModelWidthPct = 100;
                    cfg.playerModelLengthPct = 100;
                    Config.save();
                    if (Minecraft.getInstance().gui.screen() instanceof dev.cleansky.gui.CleanSkyScreen s) {
                        Minecraft.getInstance().gui.setScreen(new dev.cleansky.gui.CleanSkyScreen(
                                new java.util.ArrayList<>(categories().keySet()).indexOf("Player Model")));
                    }
                }));

        register("Players", new Toggle("Hide other players",
                "Other players are not drawn (NPCs stay). Always shown: your list below, /cs show boss and carry "
                        + "customers. Only on your screen, hitboxes stay. Not in the original.", false,
                () -> cfg.hidePlayersEnabled, v -> cfg.hidePlayersEnabled = v));
        register("Players", new IntValue("Hide range", "Only hide players closer than this (0 = everyone).", false,
                () -> cfg.hidePlayersRange, v -> cfg.hidePlayersRange = v, 0, 64, 1, "blocks"));
        register("Players", new Text("Always show", "Player names that stay visible, comma separated.", false,
                () -> cfg.hidePlayersWhitelist, v -> cfg.hidePlayersWhitelist = v, 256, v -> true));

        register("Chat", new Toggle("Chat tabs",
                "All / Party / Guild / Private buttons above the chat input; a tab only shows its messages "
                        + "(nothing is deleted). A dot marks unread messages. Not in the original.", false,
                () -> cfg.chatTabs, v -> {
                    cfg.chatTabs = v;
                    dev.cleansky.features.chat.ChatTabs.settingChanged();
                }));
        register("Chat", new Toggle("Chat tabs: send in tab channel",
                "In the Party / Guild / Private tab, what you type goes to /pc, /gc or /msg <last private partner> "
                        + "instead of all chat. Commands are left alone. Not in the original.", false,
                () -> cfg.chatTabsSendInChannel, v -> cfg.chatTabsSendInChannel = v));
        register("Chat", new Toggle("Party invite alert",
                "Banner with the inviter's name and a ping when someone invites you to a party. Not in the original.", false,
                () -> cfg.partyInviteAlert, v -> cfg.partyInviteAlert = v));
        register("Chat", new Toggle("Infinite chat",
                "Keeps every chat message of the session instead of only the last 100, so you can scroll back. Not in the original.", false,
                () -> cfg.infiniteChat, v -> cfg.infiniteChat = v));
        register("Chat", new Toggle("Chat timestamps",
                "Shows [HH:mm] in dark grey before every chat message. Not in the original.", false,
                () -> cfg.chatTimestamps, v -> cfg.chatTimestamps = v));
        register("Chat", new Toggle("Compact chat",
                "The same message right after itself becomes one line with (x2), (x3) ... Not in the original.", false,
                () -> cfg.compactChat, v -> cfg.compactChat = v));
        register("Chat", new Toggle("Copy chat (right-click)",
                "Right-click a message in the open chat to copy its text. Not in the original.", false,
                () -> cfg.copyChat, v -> cfg.copyChat = v));
        register("Chat Filter", new Toggle("Kill Combo messages", "Hides \"+5 Kill Combo ...\" and \"Your Kill Combo has expired\". Not in the original.", false,
                () -> cfg.chatFilterKillCombo, v -> cfg.chatFilterKillCombo = v));
        register("Chat Filter", new Toggle("Not enough mana", "Hides \"You don't have enough mana\". Not in the original.", false,
                () -> cfg.chatFilterMana, v -> cfg.chatFilterMana = v));
        register("Chat Filter", new Toggle("Ability cooldown", "Hides \"This ability is on cooldown ...\". Not in the original.", false,
                () -> cfg.chatFilterCooldown, v -> cfg.chatFilterCooldown = v));
        register("Chat Filter", new Toggle("Other ability damage", "Hides \"Your <ability> hit X enemies for Y damage.\" (Implosion has its own display). Not in the original.", false,
                () -> cfg.chatFilterAbilityDamage, v -> cfg.chatFilterAbilityDamage = v));
        register("Chat Filter", new Toggle("Blocks in the way", "Hides \"There are blocks in the way!\". Not in the original.", false,
                () -> cfg.chatFilterBlocks, v -> cfg.chatFilterBlocks = v));
        register("Chat Filter", new Toggle("Bank interest", "Hides the bank interest message. Not in the original.", false,
                () -> cfg.chatFilterBank, v -> cfg.chatFilterBank = v));
        register("Chat Filter", new Toggle("Watchdog announcements", "Hides the [WATCHDOG ANNOUNCEMENT] block. Not in the original.", false,
                () -> cfg.chatFilterWatchdog, v -> cfg.chatFilterWatchdog = v));
        register("Chat Filter", new Toggle("Friend/Guild join & leave", "Hides \"Friend > X joined.\" / \"Guild > X left.\". Not in the original.", false,
                () -> cfg.chatFilterFriendGuild, v -> cfg.chatFilterFriendGuild = v));
        register("Chat Filter", new Toggle("Stash reminder", "Hides \"You have X materials/items stashed away!\" with its two follow-up lines. Not in the original.", false,
                () -> cfg.chatFilterStash, v -> cfg.chatFilterStash = v));
        register("Chat Filter", new Text("Own words", "Hide server messages containing one of these words (comma separated).", false,
                () -> cfg.chatFilterCustom, v -> cfg.chatFilterCustom = v, 256, v -> true));

        register("Block Highlight", new Toggle("Block Highlight",
                "Shows the blocks marked with /cs highlight (look at a block; again = remove), "
                        + "/cs highlight <x> <y> <z>, /cs highlight list|clear. Only shown on the island they were made on. Not in the original.", false,
                () -> cfg.blockHighlightEnabled, v -> cfg.blockHighlightEnabled = v));
        register("Block Highlight", new Text("Block Highlight Color", "Hex colour, e.g. #00FFFF.", false,
                () -> cfg.blockHighlightColor, v -> cfg.blockHighlightColor = v, 7,
                v -> v.trim().matches("#?[0-9A-Fa-f]{6}")));
        register("Block Highlight", new Toggle("Block Highlight Through Walls",
                "Show highlighted blocks through other blocks.", false,
                () -> cfg.blockHighlightThroughWalls, v -> cfg.blockHighlightThroughWalls = v));
        register("Block Highlight", new Action("Clear all highlights",
                "Removes every highlighted block (same as /cs highlight clear).", false,
                dev.cleansky.features.BlockHighlight::clear));

        register("Menus", new Toggle("Auto Melody",
                "Automatically completes the Harp for you! Shows the server TPS above the Harp.", true,
                () -> cfg.enableAutoMelody, v -> cfg.enableAutoMelody = v));
        register("Menus", new IntValue("Melody click delay",
                "Delay before clicking in the Harp.", true,
                () -> cfg.melodyClickDelayMs, v -> cfg.melodyClickDelayMs = v, 0, 500, 10, "ms"));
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
                "/cs bz buy|sell <amount> <item> (or <item> <amount>): opens the item, types the amount into the sign and confirms. "
                        + "Several matching items: pick one in chat. /cs bz <search> lists items with Buy/Sell buttons.", true,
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

        register("General", new Toggle("Auto Conversation",
                "Clicks the reply in NPC dialogues for you when there is only one option.", true,
                () -> cfg.autoConversationEnabled, v -> cfg.autoConversationEnabled = v));
        register("General", new Toggle("Auto Conversation: pick first option",
                "If a dialogue offers several options, picks the first one instead of waiting.", true,
                () -> cfg.autoConversationSelectFirst, v -> cfg.autoConversationSelectFirst = v));

        register("Events", new Toggle("Highlight cake players",
                "Year 500 event: while holding a cake slice, boxes players on the same cake team "
                        + "within 10 blocks, through walls.", false,
                () -> cfg.highlightCakePlayersEnabled, v -> cfg.highlightCakePlayersEnabled = v));
        register("Events", new Toggle("Auto Cake Eater",
                "Year 500 event: turns to the nearest 'CLICK TO EAT' cake within 3.5 blocks and clicks it. "
                        + "Also toggled by its key (Controls > CleanSky).", true,
                () -> cfg.autoCakeEaterEnabled, v -> cfg.autoCakeEaterEnabled = v));

        register("Events", new Toggle("Auto Claim Raffles",
                "Year 500 event: opens /sbmenu and claims every finished raffle prize under "
                        + "'Previous Raffles'. Also toggled/restarted by its key (Controls > CleanSky).", true,
                () -> cfg.autoClaimRafflesEnabled, v -> cfg.autoClaimRafflesEnabled = v));

        register("Dungeons", new Toggle("Auto-close secret chests",
                "In dungeons, closes a secret chest ('Chest' / 'Large Chest') right after it opens, like "
                        + "pressing Esc. Reward chests and other menus stay open. (Own addition, not in the original.)", false,
                () -> cfg.autoCloseSecretChests, v -> cfg.autoCloseSecretChests = v));

        register("Skyblock Pack", new Toggle("Enable Skyblock Pack Disabler",
                "Keeps the old look of SkyBlock items while Hypixel's pack is loaded. Your own resource "
                        + "packs keep priority. /cs pack vanilla|hypixel sets the held item.", false,
                () -> cfg.skyblockPackEnabled, v -> { cfg.skyblockPackEnabled = v; SkyblockPack.onConfigChanged(); }));
        register("Skyblock Pack", new Toggle("Use Minecraft Colors",
                "Disable SkyBlock's custom color shader adjustments.", false,
                () -> cfg.skyblockPackVanillaColors, v -> { cfg.skyblockPackVanillaColors = v; SkyblockPack.onConfigChanged(); }));
        register("Skyblock Pack", new Toggle("Use Minecraft Tooltip",
                "Use Minecraft's tooltip background and frame instead of the SkyBlock style.", false,
                () -> cfg.skyblockPackVanillaTooltip, v -> { cfg.skyblockPackVanillaTooltip = v; SkyblockPack.onConfigChanged(); }));
        register("Skyblock Pack", new Toggle("Use Pre-Skyblock Pack items",
                "Restore models from the bundled item list. /cs pack vanilla and /cs pack hypixel set overrides for the held item.", false,
                () -> cfg.skyblockPackPreItems, v -> cfg.skyblockPackPreItems = v));

        register("Custom Mob ESP", new Toggle("Enable Custom Mob ESP",
                "Master switch for every mob configured in Custom Mob ESP.", false,
                () -> cfg.customMobEspEnabled, v -> cfg.customMobEspEnabled = v));
        register("Custom Mob ESP", new Action("Add new mobs",
                "Open the Custom Mob ESP editor to add, recolor, or remove highlighted mobs.", false,
                () -> Minecraft.getInstance().gui.setScreen(new CustomMobEspEditorScreen())));
        register("Custom Mob ESP", new IntValue("Update Delay",
                "Customize how often CleanSky should look for mobs (ticks). Use higher values if you are experiencing poor performance!", false,
                () -> cfg.customMobEspUpdateDelay, v -> cfg.customMobEspUpdateDelay = v, 2, 20, 1, "ticks"));
        register("Custom Mob ESP", new Toggle("ESP Through Walls",
                "Render highlighted mobs through walls. Enabled by default.", false,
                () -> cfg.customMobEspThroughWalls, v -> cfg.customMobEspThroughWalls = v));

        register("Slayer", new Toggle("Enable Slayer ESP", "Highlight slayer mobs with ESP.", false,
                () -> cfg.slayerESPEnabled, v -> cfg.slayerESPEnabled = v));
        register("Slayer", new Text("Slayer ESP Color", "Color for slayer ESP highlights (#RRGGBB).", false,
                () -> cfg.slayerESPColor, v -> cfg.slayerESPColor = v, 7,
                v -> v.trim().matches("#?[0-9A-Fa-f]{6}")));
        register("Slayer", new IntValue("Slayer ESP Opacity", "Opacity percentage for slayer ESP highlights.", false,
                () -> cfg.slayerESPOpacityPct, v -> cfg.slayerESPOpacityPct = v, 1, 100, 5, "%"));
        register("Slayer", new Toggle("Slayer ESP Through Walls", "Show slayer ESP highlights through walls and blocks.", false,
                () -> cfg.slayerESPThroughWalls, v -> cfg.slayerESPThroughWalls = v));
        register("Slayer", new Toggle("Enable Slayer Clicker",
                "Automatically clicks while holding a slayer weapon & left click.", true,
                () -> cfg.slayerClickerEnabled, v -> cfg.slayerClickerEnabled = v));
        register("Slayer", new IntValue("Slayer Clicker CPS", "Clicks per second for slayer clicker.", true,
                () -> cfg.slayerClickerCps, v -> cfg.slayerClickerCps = v, 5, 20, 1, "CPS"));
        register("Slayer", new Toggle("Enable Slayer HP Display",
                "Show boss HP timer (e.g. (02:09) Sven Packmaster 1.1M\u2764) while doing Slayer.", false,
                () -> cfg.slayerHPDisplayEnabled, v -> cfg.slayerHPDisplayEnabled = v));
        register("Slayer", new Toggle("Slayer Spawn Overlay",
                "Shows your Slayer quest progress from the sidebar and roughly when the boss spawns "
                        + "(estimated from your XP rate), then that the boss is up. Not in the original.", false,
                () -> cfg.slayerSpawnOverlayEnabled, v -> cfg.slayerSpawnOverlayEnabled = v));
        register("Slayer", new Toggle("Miniboss ESP",
                "Boxes slayer minibosses (e.g. Revenant Champion, Mutant Tarantula, Sven Alpha, Voidcrazed Maniac, "
                        + "Burningsoul Demon) through walls. Not in the original.", false,
                () -> cfg.slayerMinibossESPEnabled, v -> cfg.slayerMinibossESPEnabled = v));
        register("Slayer", new Toggle("Only my minibosses",
                "ESP, tracer and alert only for minibosses that spawned near you (within the spawn range). Not in the original.", false,
                () -> cfg.slayerMinibossOnlyMine, v -> cfg.slayerMinibossOnlyMine = v));
        register("Slayer", new IntValue("Miniboss spawn range",
                "A miniboss first seen this close to you counts as yours.", false,
                () -> cfg.slayerMinibossOwnRange, v -> cfg.slayerMinibossOwnRange = v, 4, 32, 2, "blocks"));
        register("Slayer", new Toggle("Miniboss Tracer",
                "Draws a line from your crosshair to every slayer miniboss. Not in the original.", false,
                () -> cfg.slayerMinibossTracer, v -> cfg.slayerMinibossTracer = v));
        register("Slayer", new Text("Miniboss Color", "Hex colour, e.g. #FF55FF.", false,
                () -> cfg.slayerMinibossColor, v -> cfg.slayerMinibossColor = v, 7,
                v -> v.trim().matches("#?[0-9A-Fa-f]{6}")));
        register("Slayer", new Toggle("Hide other mobs during boss",
                "When your slayer boss spawns, or you hit another player's boss, every other mob is hidden "
                        + "until that boss is dead. Players stay visible. Only visual. Not in the original.", false,
                () -> cfg.slayerHideOtherMobs, v -> cfg.slayerHideOtherMobs = v));
        register("Slayer", new Toggle("Only boss hittable during boss",
                "While your boss is up (or a boss you hit), your crosshair passes through every other mob, "
                        + "minibosses included, so you only hit the boss. Not in the original.", false,
                () -> cfg.slayerOnlyBossHittable, v -> cfg.slayerOnlyBossHittable = v));
        register("Slayer", new Toggle("Boss Alert",
                "Banner + ping when your boss spawns, or the boss of a carry customer / of /cs show boss appears. "
                        + "Not in the original.", false,
                () -> cfg.slayerBossAlert, v -> cfg.slayerBossAlert = v));
        register("Slayer", new Toggle("Miniboss Alert", "Banner + ping when a slayer miniboss spawns near you. Not in the original.", false,
                () -> cfg.slayerMinibossAlert, v -> cfg.slayerMinibossAlert = v));
        register("Slayer", new Toggle("Slayer Session HUD",
                "Bosses and XP per hour, kill times (last/avg/best), minibosses. /cs slayer session [reset]. "
                        + "Not in the original.", false,
                () -> cfg.slayerStatsHud, v -> cfg.slayerStatsHud = v));
        register("Slayer", new Toggle("Carries HUD",
                "Shows /cs carry customers and how many bosses each has left. Not in the original.", false,
                () -> cfg.slayerCarryHud, v -> cfg.slayerCarryHud = v));
        register("Slayer", new Toggle("Slayer Counter HUD",
                "Shows the carry counter: /cs slayer bosses <n> | xpgained <n> | xpontop <target> <current> | reset. "
                        + "Only finished bosses count. Not in the original.", false,
                () -> cfg.slayerCounterHud, v -> cfg.slayerCounterHud = v));
        register("Slayer", new IntValue("Carry tier (XP)",
                "Tier used for the XP of carried bosses (their tier isn't on the name tag; Atoned Horror = T5).", false,
                () -> cfg.slayerCarryTier, v -> cfg.slayerCarryTier = v, 1, 5, 1, "T"));
        register("Slayer", new IntValue("Counter X", "Distance from the left screen edge.", false,
                () -> cfg.slayerCounterX, v -> cfg.slayerCounterX = v, 0, 2000, 4, "px"));
        register("Slayer", new IntValue("Counter Y", "Distance from the top screen edge.", false,
                () -> cfg.slayerCounterY, v -> cfg.slayerCounterY = v, 0, 2000, 4, "px"));
        register("Slayer", new IntValue("Spawn Overlay X", "Distance from the left screen edge.", false,
                () -> cfg.slayerSpawnOverlayX, v -> cfg.slayerSpawnOverlayX = v, 0, 2000, 4, "px"));
        register("Slayer", new IntValue("Spawn Overlay Y", "Distance from the top screen edge.", false,
                () -> cfg.slayerSpawnOverlayY, v -> cfg.slayerSpawnOverlayY = v, 0, 2000, 4, "px"));
        register("Slayer", new Toggle("Enable Auto Soulcry",
                "Automatically activates the Soulcry ability on Katanas while attacking.", true,
                () -> cfg.autoSoulcryEnabled, v -> cfg.autoSoulcryEnabled = v));
        register("Dungeons", new Toggle("Party Finder list",
                "Shows all parties of the Party Finder menu as a list left of it: floor, leader, classes with level, missing classes, requirements, note. Click a row = click that party. Not in the original.", false,
                () -> cfg.partyFinderList, v -> cfg.partyFinderList = v));
        register("Dungeons", new Toggle("Blood Camp Helper",
                "Highlights predicted Blood mob spawn positions with a countdown.", false,
                () -> cfg.bloodCampHelperEnabled, v -> cfg.bloodCampHelperEnabled = v));
        register("Dungeons", new Text("Blood Camp Box Color", "Hex colour, e.g. #FF5555.", false,
                () -> cfg.bloodCampBoxColor, v -> cfg.bloodCampBoxColor = v, 7, EspColor::valid));
        register("Dungeons", new Text("Blood Camp Timer Color", "Hex colour, e.g. #55FF55.", false,
                () -> cfg.bloodCampTimerColor, v -> cfg.bloodCampTimerColor = v, 7, EspColor::valid));
        register("Dungeons", new Toggle("Secret Waypoints",
                "Shows the built-in dungeon secret waypoints. Collected secrets disappear for the current run.", false,
                () -> cfg.secretWaypointsEnabled, v -> cfg.secretWaypointsEnabled = v));
        register("Dungeons", new Toggle("Secret Waypoints: through walls",
                "Show secret waypoints through blocks. Disable to show only unobstructed waypoints.", false,
                () -> cfg.secretWaypointsThroughWalls, v -> cfg.secretWaypointsThroughWalls = v));
        register("Dungeons", new Text("Secret Waypoints: Chest", "Hex colour, e.g. #78FF68.", false,
                () -> cfg.secretWaypointGreenColor, v -> cfg.secretWaypointGreenColor = v, 7, EspColor::valid));
        register("Dungeons", new Text("Secret Waypoints: Item/drops", "Hex colour, e.g. #668CFF.", false,
                () -> cfg.secretWaypointBlueColor, v -> cfg.secretWaypointBlueColor = v, 7, EspColor::valid));
        register("Dungeons", new Text("Secret Waypoints: Bat", "Hex colour, e.g. #65FFF1.", false,
                () -> cfg.secretWaypointCyanColor, v -> cfg.secretWaypointCyanColor = v, 7, EspColor::valid));
        register("Dungeons", new Text("Secret Waypoints: Essence", "Hex colour, e.g. #DC75FF.", false,
                () -> cfg.secretWaypointPurpleColor, v -> cfg.secretWaypointPurpleColor = v, 7, EspColor::valid));
        register("Dungeons", new Toggle("Secret Waypoints: clearer",
                "Translucent fill, thicker outline and a short beam on each secret. Not in the original.", false,
                () -> cfg.secretWaypointsClearer, v -> cfg.secretWaypointsClearer = v));
        register("Dungeons", new Toggle("Secret Waypoints: labels",
                "Writes Chest / Item / Bat / Essence above each secret. Not in the original.", false,
                () -> cfg.secretWaypointsLabels, v -> cfg.secretWaypointsLabels = v));
        register("Dungeons", new Toggle("Mimic helper",
                "Marks trapped chests as \"Mimic\" and shows \"Mimic killed!\" when the Mimic dies. Not in the original.", false,
                () -> cfg.mimicHelper, v -> cfg.mimicHelper = v));
        register("Dungeons", new Toggle("Terracotta spawn timer (F6/M6)",
                "Countdown above each flower pot until its Terracotta respawns (15 s / 12 s). Not in the original.", false,
                () -> cfg.terracottaTimer, v -> cfg.terracottaTimer = v));
        register("Dungeons", new Toggle("Livid solver (F5/M5)",
                "Highlights the real Livid (box + tracer) and names it under the crosshair. Not in the original.", false,
                () -> cfg.lividSolver, v -> cfg.lividSolver = v));
        register("Dungeons", new Toggle("Fire Freeze timer (F3/M3)",
                "5 s countdown after The Professor's weakness line, in server ticks, then FIRE FREEZE NOW. "
                        + "Not in the original.", false,
                () -> cfg.fireFreezeTimer, v -> cfg.fireFreezeTimer = v));
        register("Dungeons", new Toggle("Wither Door Highlight",
                "Highlights unopened Wither and Blood doors in dungeons (green = your team has a key).", false,
                () -> cfg.witherDoorHighlightEnabled, v -> cfg.witherDoorHighlightEnabled = v));
        register("Dungeons", new Toggle("Wither Door: all doors",
                "Off = only the first unopened door (default), on = every unopened door.", false,
                () -> cfg.witherDoorHighlightAllDoors, v -> cfg.witherDoorHighlightAllDoors = v));
        register("Dungeons", new Toggle("Key doors: until walked through",
                "Every Wither, Fairy and Blood door stays marked, also once it's open (blue), until you went through it "
                        + "yourself. Needs the two door highlights. Not in the original.", false,
                () -> cfg.keyDoorsUntilPassed, v -> cfg.keyDoorsUntilPassed = v));
        register("Dungeons", new Toggle("Blood Door ESP",
                "Own colour, label and distance for the Blood door, always shown through walls (green = your team has the "
                        + "Blood key). Not in the original.", false,
                () -> cfg.bloodDoorHighlight, v -> cfg.bloodDoorHighlight = v));
        register("Dungeons", new Toggle("Blood Door ESP: tracer",
                "Line to the Blood door once your team has the Blood key. Not in the original.", false,
                () -> cfg.bloodDoorTracer, v -> cfg.bloodDoorTracer = v));
        register("Dungeons", new Text("Blood Door ESP Color", "Hex colour without a key, e.g. #FF1E78.", false,
                () -> cfg.bloodDoorColor, v -> cfg.bloodDoorColor = v, 7, dev.cleansky.render.EspColor::valid));
        register("Dungeons", new Toggle("Enable Dungeon ESP",
                "Highlight Starred Mobs, Shadow Assassins, and Bats while in Dungeons.", false,
                () -> cfg.dungeonESPEnabled, v -> cfg.dungeonESPEnabled = v));
        register("Dungeons", new Text("Starred Mob Color", "Outline color for starred mobs.", false,
                () -> cfg.dungeonESPStarColor, v -> cfg.dungeonESPStarColor = v, 7, dev.cleansky.render.EspColor::valid));
        register("Dungeons", new Text("Shadow Assassin Color", "Outline color for Shadow Assassins.", false,
                () -> cfg.dungeonESPSAColor, v -> cfg.dungeonESPSAColor = v, 7, dev.cleansky.render.EspColor::valid));
        register("Dungeons", new Text("Bat Color", "Outline color for bats.", false,
                () -> cfg.dungeonESPBatColor, v -> cfg.dungeonESPBatColor = v, 7, dev.cleansky.render.EspColor::valid));
        register("Dungeons", new IntValue("ESP Opacity", "Overall opacity percentage for all ESP highlights.", false,
                () -> cfg.dungeonESPOpacityPct, v -> cfg.dungeonESPOpacityPct = v, 1, 100, 5, "%"));
        register("Dungeons", new Toggle("ESP Through Walls", "Show ESP highlights through walls and blocks.", false,
                () -> cfg.dungeonESPThroughWalls, v -> cfg.dungeonESPThroughWalls = v));
        register("Dungeons", new Toggle("Dungeon ESP Performance Mode",
                "Optimizes ESP rendering for better performance (rescan every 20 instead of 10 ticks).", false,
                () -> cfg.dungeonESPPerfMode, v -> cfg.dungeonESPPerfMode = v));
        register("Dungeons", new Toggle("Enable Terminator Clicker",
                "Automatically uses your Terminator's Salvation ability while right click is held down.", true,
                () -> cfg.terminatorClickerEnabled, v -> cfg.terminatorClickerEnabled = v));
        register("Dungeons", new IntValue("Terminator Clicker CPS", "Clicks per second for terminator clicker.", true,
                () -> cfg.terminatorClickerCps, v -> cfg.terminatorClickerCps = v, 5, 20, 1, "CPS"));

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

        register("Jerry", new Toggle("Enable Jerry ESP", "Highlight Green, Blue, Purple, and Golden Jerries.", false,
                () -> cfg.jerryESPEnabled, v -> cfg.jerryESPEnabled = v));
        register("Jerry", new Toggle("Line to Jerry",
                "Draw a rarity-colored line to Jerries. Works independently of boxes and respects Highlight every Jerry.", false,
                () -> cfg.jerryTracerEnabled, v -> cfg.jerryTracerEnabled = v));
        register("Jerry", new Toggle("Highlight every Jerry", "Show all Jerries regardless of owner.", false,
                () -> cfg.jerryESPIgnorePlayerNames, v -> cfg.jerryESPIgnorePlayerNames = v));
        register("Rift", new Toggle("Dance Room Solver",
                "Enables the Dance Room Solver for the Mirrorverse. Stand on the green glass, then step onto the stone. Sneak pauses.", true,
                () -> cfg.drSolverEnabled, v -> cfg.drSolverEnabled = v));
        register("Rift", new Toggle("Rift Automation HUD",
                "Shows which Rift automation is currently active.", false,
                () -> cfg.riftAutomationHudEnabled, v -> cfg.riftAutomationHudEnabled = v));
        register("Puzzles", new Toggle("Three Weirdos Solver",
                "Identifies the correct NPC to talk to in the Three Weirdos puzzle.", false,
                () -> cfg.threeWeirdosSolver, v -> cfg.threeWeirdosSolver = v));
        register("Puzzles", new Toggle("Trivia (Quiz) Solver",
                "Highlights the correct answer in the Trivia puzzle.", false,
                () -> cfg.triviaSolver, v -> cfg.triviaSolver = v));
        register("Puzzles", new Toggle("Teleport Maze Solver",
                "Points towards the end of the Teleport Maze.", false,
                () -> cfg.teleportMazeSolver, v -> cfg.teleportMazeSolver = v));
        register("Puzzles", new Toggle("Boulder Solver",
                "Shows the solution for the Boulder puzzle.", false,
                () -> cfg.boulderSolver, v -> cfg.boulderSolver = v));
        register("Puzzles", new Toggle("Creeper Beams Solver",
                "Highlights where to lead the creepers in the Creeper Beam puzzle.", false,
                () -> cfg.creeperBeamsSolver, v -> cfg.creeperBeamsSolver = v));
        register("Puzzles", new Toggle("Ice Path Solver",
                "Shows the path to guide the Silverfish in the Ice Path puzzle.", false,
                () -> cfg.icePathSolver, v -> cfg.icePathSolver = v));
        register("Puzzles", new Toggle("Tic Tac Toe Solver",
                "Highlights the best moves for the Tic Tac Toe puzzle.", false,
                () -> cfg.ticTacToeSolver, v -> cfg.ticTacToeSolver = v));
        register("Puzzles", new Toggle("Blaze Solver",
                "Highlights the correct blazes to shoot in the Blaze puzzle.", false,
                () -> cfg.blazeSolver, v -> cfg.blazeSolver = v));
        register("Puzzles", new Toggle("Ice Fill Solver",
                "Displays the path to take in the Ice Fill puzzle.", false,
                () -> cfg.iceFillSolver, v -> cfg.iceFillSolver = v));
        register("Puzzles", new Toggle("Automatic Ice Fill",
                "Step onto the first block of a floor and the route is walked for you, stairs included.", true,
                () -> cfg.automaticIceFill, v -> cfg.automaticIceFill = v));
        register("Puzzles", new Toggle("Optimized Ice Fill Paths",
                "Uses faster precomputed Ice Fill routes instead of the easier routes.", false,
                () -> cfg.iceFillOptimizedPatterns, v -> cfg.iceFillOptimizedPatterns = v));
        register("Puzzles", new Toggle("Water Board Solver",
                "Shows the lever order and timing for the Water Board puzzle.", false,
                () -> cfg.waterBoardSolver, v -> cfg.waterBoardSolver = v));
        register("Puzzles", new Toggle("Efficient Water Board Mode",
                "Uses the optimized Water Board solution set.", false,
                () -> cfg.waterBoardEfficient, v -> cfg.waterBoardEfficient = v));
        register("Dungeons", new Toggle("Enable Fast Join: Catacombs (/f)",
                "Adds /f1 to /f7 for Catacombs floors, e.g. /f5 opens the menu to join Floor 5.", false,
                () -> cfg.fastJoinDungeons, v -> cfg.fastJoinDungeons = v));
        register("Dungeons", new Toggle("Enable Fast Join: Master Mode (/m)",
                "Adds /m1 ... /m7 for Master floors, e.g. /m7 opens the menu to join Master Floor 7.", false,
                () -> cfg.fastJoinMaster, v -> cfg.fastJoinMaster = v));
        register("Dungeons", new Toggle("Enable Fast Join: Kuudra (/t)",
                "Adds /t1 ... /t5 for Kuudra tiers, e.g. /t3 opens the menu to join Burning Kuudra.", false,
                () -> cfg.fastJoinKuudra, v -> cfg.fastJoinKuudra = v));
        register("Dungeons", new Toggle("Dungeon Breaker Charges Overlay",
                "Shows DungeonBreaker charges (⛏ <count>) while holding the DungeonBreaker.", false,
                () -> cfg.dbDisplayEnabled, v -> cfg.dbDisplayEnabled = v));
        register("Dungeons", new Toggle("Simon Says Helper",
                "Highlights the remaining device buttons after you manually start Simon Says.", false,
                () -> cfg.simonSaysHelperEnabled, v -> cfg.simonSaysHelperEnabled = v));
        register("Dungeons", new Text("Simon Says First Button Color", "Hex colour, e.g. #00FF00.", false,
                () -> cfg.simonSaysFirstColor, v -> cfg.simonSaysFirstColor = v, 7, EspColor::valid));
        register("Dungeons", new Text("Simon Says Second Button Color", "Hex colour, e.g. #FFFF00.", false,
                () -> cfg.simonSaysSecondColor, v -> cfg.simonSaysSecondColor = v, 7, EspColor::valid));
        register("Dungeons", new Text("Simon Says Remaining Buttons Color", "Hex colour, e.g. #FF0000.", false,
                () -> cfg.simonSaysThirdColor, v -> cfg.simonSaysThirdColor = v, 7, EspColor::valid));
        register("Dungeons", new Toggle("Automatic Simon Says",
                "Smoothly aims and right clicks the device buttons. You must click the start button yourself.", true,
                () -> cfg.automaticSimonSays, v -> cfg.automaticSimonSays = v));
        register("Dungeons", new IntValue("Automatic Click Delay",
                "Minimum time between device clicks in milliseconds (120-240).", true,
                () -> cfg.automaticSimonSaysDelay, v -> cfg.automaticSimonSaysDelay = v, 120, 240, 10, "ms"));
        register("Dungeons", new Toggle("Automatic Skip Helper",
                "Once per world, adds two start clicks after your manual start, 130 ms apart. Requires Automatic Simon Says.", true,
                () -> cfg.automaticSimonSaysSkip, v -> cfg.automaticSimonSaysSkip = v));
        register("Dungeons", new Toggle("Enable AutoGFS (/gfs automation)",
                "Grab dungeon consumables from sacks with /gfs and automatically fill to the perfect amount.", true,
                () -> cfg.autoGfsEnabled, v -> cfg.autoGfsEnabled = v));
        register("Dungeons", new Toggle("AutoGFS: Ender Pearls",
                "Grab Ender Pearls from sacks.", false,
                () -> cfg.autoGfsPearls, v -> cfg.autoGfsPearls = v));
        register("Dungeons", new Toggle("AutoGFS: Superboom TNT",
                "Grab Superboom TNT from sacks.", false,
                () -> cfg.autoGfsSuperboom, v -> cfg.autoGfsSuperboom = v));
        register("Dungeons", new Toggle("AutoGFS: Inflatable Jerry",
                "Grab Inflatable Jerry from sacks.", false,
                () -> cfg.autoGfsJerry, v -> cfg.autoGfsJerry = v));
        register("Dungeons", new Toggle("AutoGFS: Decoy",
                "Grab Decoy from sacks.", false,
                () -> cfg.autoGfsDecoy, v -> cfg.autoGfsDecoy = v));
        register("Dungeons", new Toggle("Only in Dungeons (AutoGFS)",
                "Run AutoGFS only while in Dungeons.", false,
                () -> cfg.autoGfsInDungeonsOnly, v -> cfg.autoGfsInDungeonsOnly = v));
        register("Terminals", new Toggle("Terminal Solvers",
                "Highlights the solution in supported F7 terminal windows.", false,
                () -> cfg.terminalSolverEnabled, v -> cfg.terminalSolverEnabled = v));
        register("Terminals", new Toggle("Solver: Correct all the panes",
                "Use the CleanSky solver for this terminal (off = vanilla).", false,
                () -> cfg.terminalPanesEnabled, v -> cfg.terminalPanesEnabled = v));
        register("Terminals", new Toggle("Solver: Change all to same color",
                "Use the CleanSky solver for this terminal (off = vanilla).", false,
                () -> cfg.terminalRubixEnabled, v -> cfg.terminalRubixEnabled = v));
        register("Terminals", new Toggle("Solver: Click in order",
                "Use the CleanSky solver for this terminal (off = vanilla).", false,
                () -> cfg.terminalNumbersEnabled, v -> cfg.terminalNumbersEnabled = v));
        register("Terminals", new Toggle("Solver: What starts with",
                "Use the CleanSky solver for this terminal (off = vanilla).", false,
                () -> cfg.terminalStartsWithEnabled, v -> cfg.terminalStartsWithEnabled = v));
        register("Terminals", new Toggle("Solver: Select all the items",
                "Use the CleanSky solver for this terminal (off = vanilla).", false,
                () -> cfg.terminalSelectAllEnabled, v -> cfg.terminalSelectAllEnabled = v));
        register("Terminals", new Toggle("Solver: Click the button on time",
                "Use the CleanSky solver for this terminal (off = vanilla).", false,
                () -> cfg.terminalMelodyEnabled, v -> cfg.terminalMelodyEnabled = v));
        register("Terminals", new Toggle("Custom terminal GUI",
                "Replaces the terminal window with an own scalable grid (like the original's Jyn Terminal GUI).", false,
                () -> cfg.terminalCustomGui, v -> cfg.terminalCustomGui = v));
        register("Terminals", new IntValue("Terminal size", "Size of the custom terminal GUI (original: Terminal Size 1-3).", false,
                () -> cfg.terminalSize, v -> cfg.terminalSize = v, 100, 300, 10, "%"));
        register("Terminals", new Toggle("Block wrong clicks",
                "Ignores clicks on terminal slots that aren't part of the solution; hold sneak to click anyway. Not in the original.", false,
                () -> cfg.terminalBlockWrongClicks, v -> cfg.terminalBlockWrongClicks = v));
        register("Terminals", new Toggle("Terminal locations",
                "F7 P3: every terminal, device and lever of the current section that isn't done yet, through walls. Not in the original.", false,
                () -> cfg.terminalWaypoints, v -> cfg.terminalWaypoints = v));
        register("Terminals", new Toggle("Device: Arrow Align solver",
                "Shows how many right-clicks each arrow frame still needs. Not in the original.", false,
                () -> cfg.arrowAlignSolver, v -> cfg.arrowAlignSolver = v));
        register("Terminals", new Toggle("Device: Arrow Align block wrong clicks",
                "Ignores clicks on frames that are already right; sneak to click anyway. Not in the original.", false,
                () -> cfg.arrowAlignBlockWrong, v -> cfg.arrowAlignBlockWrong = v));
        register("Terminals", new Toggle("Device: Sharp Shooter solver",
                "Green = block to shoot now, blue = already hit, in the 3x3 target. Not in the original.", false,
                () -> cfg.sharpShooterSolver, v -> cfg.sharpShooterSolver = v));
        register("Terminals", new Toggle("Device: Lights (lever) solver",
                "F7 S2 lights device: boxes every one of the six levers that is still off. Not in the original.", false,
                () -> cfg.lightsDeviceSolver, v -> cfg.lightsDeviceSolver = v));
        register("Terminals", new Toggle("Automatic Terminals",
                "Automatically completes terminals for you! Requires Terminal Solvers to be enabled.", true,
                () -> cfg.automaticTerminals, v -> cfg.automaticTerminals = v));
        register("Terminals", new Text("General Color", "The solution color used outside of order terminals.", false,
                () -> cfg.terminalGeneralColor, v -> cfg.terminalGeneralColor = v, 7, EspColor::valid));
        register("Terminals", new Text("Order First Number", "The color of the next number in Click in Order terminals.", false,
                () -> cfg.terminalOrderFirstColor, v -> cfg.terminalOrderFirstColor = v, 7, EspColor::valid));
        register("Terminals", new Text("Order Second Number", "The color of the second upcoming number.", false,
                () -> cfg.terminalOrderSecondColor, v -> cfg.terminalOrderSecondColor = v, 7, EspColor::valid));
        register("Terminals", new Text("Order Third Number", "The color of the third upcoming number.", false,
                () -> cfg.terminalOrderThirdColor, v -> cfg.terminalOrderThirdColor = v, 7, EspColor::valid));
        register("Dungeons", new Toggle("Auto Sell",
                "In Trades or Booster Cookie, press the Auto Sell button (or /cs autosell) to sell matching dungeon junk.", true,
                () -> cfg.autoSellEnabled, v -> cfg.autoSellEnabled = v));
        register("Dungeons", new Text("Auto Sell: extra items",
                "Comma-separated item name prefixes to sell as well.", false,
                () -> cfg.autoSellExtraItems, v -> cfg.autoSellExtraItems = v, 256, v -> true));
        register("Dungeons", new Text("Auto Sell: disabled defaults",
                "Comma-separated default entries not to sell, e.g. enchanted bone, carpet.", false,
                () -> cfg.autoSellDisabledDefaults, v -> cfg.autoSellDisabledDefaults = v, 256, v -> true));
        register("Dungeons", new Toggle("Score HUD",
                "Estimated score (S/S+), secrets found and still needed, crypts, deaths, Mimic. Not in the original.", false,
                () -> cfg.dungeonScoreHud, v -> cfg.dungeonScoreHud = v));
        register("Dungeons", new Toggle("Score HUD: Paul bonus",
                "Turn on while Paul is mayor with EZPZ: adds his +10 to the estimated score. Not in the original.", false,
                () -> cfg.dungeonScorePaul, v -> cfg.dungeonScorePaul = v));
        register("Dungeons", new Toggle("Spirit Leap overlay",
                "Colours the heads in the Spirit Leap menu by class and shows the class letter. Not in the original.", false,
                () -> cfg.leapOverlay, v -> cfg.leapOverlay = v));
        register("Dungeons", new Toggle("Spirit Leap map",
                "Shows the dungeon map next to the Spirit Leap menu; click a teammate's head on it to leap to them. "
                        + "Not in the original.", false,
                () -> cfg.leapMap, v -> cfg.leapMap = v));
        register("Dungeons", new Toggle("Leap menu in boss rooms",
                "Big cards with head, name and class instead of the Spirit Leap window once you are in the boss room. "
                        + "Click one or press 1-4. Not in the original.", false,
                () -> cfg.leapMenu, v -> cfg.leapMenu = v));
        register("Dungeons", new Toggle("Croesus: highlight unopened chests",
                "Croesus menu: green = nothing opened yet, gold = one chest opened, dark = done. Not in the original.", false,
                () -> cfg.croesusHighlight, v -> cfg.croesusHighlight = v));
        register("Dungeons", new Toggle("Croesus: chest profit",
                "Value, cost and profit of each dungeon chest, best one green. Not in the original.", false,
                () -> cfg.croesusProfit, v -> cfg.croesusProfit = v));
        register("Dungeons", new Toggle("Croesus: live prices",
                "Loads the public bazaar and auction prices from api.hypixel.net while a Croesus menu is open. No API key, sends "
                        + "nothing about you. The auction list is about 50 MB, at most every 10 minutes. Off = bundled "
                        + "snapshot. Not in the original.", false,
                () -> cfg.croesusLivePrices, v -> cfg.croesusLivePrices = v));
        register("Dungeons", new Toggle("Teammate highlight",
                "Outlines your dungeon teammates in their class colour (Healer pink, Mage aqua, Berserk red, Archer gold, "
                        + "Tank green). Not in the original.", false,
                () -> cfg.teammateHighlight, v -> cfg.teammateHighlight = v));
        register("Dungeons", new Toggle("Teammate highlight through walls",
                "Teammate outlines are visible through walls.", false,
                () -> cfg.teammateHighlightThroughWalls, v -> cfg.teammateHighlightThroughWalls = v));
        register("Dungeons", new Toggle("Blood room timer",
                "Times the blood room from The Watcher's first line until it's done. Not in the original.", false,
                () -> cfg.bloodTimer, v -> cfg.bloodTimer = v));
        register("Dungeons", new Toggle("Run splits",
                "Dungeon and Kuudra splits (blood, portal, boss phases / supplies, build, stun) with personal bests "
                        + "per segment, listed in chat when the run ends. Split points from Odin. Not in the original.", false,
                () -> cfg.runSplits, v -> cfg.runSplits = v));
        register("General", new Toggle("Drop tracker",
                "Counts this session's RARE / VERY RARE / CRAZY RARE / PET drops per item in a movable HUD. "
                        + "/cs drops reset clears it. Not in the original.", false,
                () -> cfg.dropTracker, v -> cfg.dropTracker = v));
        register("Inventory", new Toggle("Reforge info",
                "Tooltip line with the item's reforge and its reforge stone (or Blacksmith), from NEU data. "
                        + "Not in the original.", false,
                () -> cfg.reforgeInfo, v -> cfg.reforgeInfo = v));
        register("Inventory", new Toggle("Item prices",
                "Tooltip on SkyBlock: bazaar buy/sell and NPC price. Loads the public bazaar list from api.hypixel.net while prices are shown (no API key, nothing about you). Not in the original.", false,
                () -> cfg.itemPrices, v -> cfg.itemPrices = v));
        register("Inventory", new Toggle("Item prices: lowest BIN",
                "Lowest BIN for items the bazaar does not have. Loads the public auction list (about 50 MB), at most every 10 minutes. Not in the original.", false,
                () -> cfg.itemPricesAuctions, v -> cfg.itemPricesAuctions = v));
        register("Inventory", new Toggle("Item prices: raw craft cost",
                "What the materials cost right now (bazaar instant buy / lowest BIN, or crafted themselves if cheaper). Not in the original.", false,
                () -> cfg.itemPricesCraft, v -> cfg.itemPricesCraft = v));
        register("Inventory", new Toggle("Item prices: enchants & upgrades",
                "Value of enchants, recombobulator, potato books, stars, reforge stone, gems, scrolls and more, and the total. Not in the original.", false,
                () -> cfg.itemPricesExtras, v -> cfg.itemPricesExtras = v));
        register("Inventory", new Toggle("Container value",
                "Panel next to chests, backpacks and the ender chest with the total value and the most valuable items. Uses the same prices. Not in the original.", false,
                () -> cfg.containerValue, v -> cfg.containerValue = v));
        register("Inventory", new Toggle("Obtained date",
                "Tooltip line with the date you got the item. Not in the original.", false,
                () -> cfg.itemObtained, v -> cfg.itemObtained = v));
        register("Inventory", new Toggle("Scroll long tooltips",
                "Tooltips taller than the screen start at the top and scroll with the mouse wheel. Not in the original.", false,
                () -> cfg.tooltipScroll, v -> cfg.tooltipScroll = v));
        register("Inventory", new Toggle("Inventory full alert",
                "Banner and ping when your inventory gets full on SkyBlock. Not in the original.", false,
                () -> cfg.inventoryFullAlert, v -> cfg.inventoryFullAlert = v));
        register("Inventory", new Toggle("Storage search",
                "Remembers what is in your ender chest, backpacks and island chests when you open them. /cs find <item> shows where it is, /cs storage the total value. Not in the original.", false,
                () -> cfg.storageSearch, v -> cfg.storageSearch = v));
        register("Inventory", new Toggle("Protect valuable items",
                "Dropping (Q) or selling to an NPC needs a second click within 3 seconds for items above the value below. Not for Q in dungeons (class ability). Not in the original.", false,
                () -> cfg.protectItems, v -> cfg.protectItems = v));
        register("Inventory", new IntValue("Protect from", "Value from which items are protected.", false,
                () -> cfg.protectItemsFrom, v -> cfg.protectItemsFrom = v, 1, 500, 1, "M"));
        register("Inventory", new Toggle("Auction price warning",
                "Warns when your BIN price is far below the lowest BIN; creating the auction then needs a second click. Not in the original.", false,
                () -> cfg.auctionWarning, v -> cfg.auctionWarning = v));
        register("Inventory", new IntValue("Auction warning below", "Percent of the lowest BIN.", false,
                () -> cfg.auctionWarningBelow, v -> cfg.auctionWarningBelow = v, 10, 100, 5, "%"));
        register("Inventory", new Toggle("Missing enchants",
                "Tooltip: how many enchants are missing or not maxed; hold Shift for the list with prices. Not in the original.", false,
                () -> cfg.missingEnchants, v -> cfg.missingEnchants = v));
        register("Inventory", new Toggle("Compare items",
                "Hold the \"Compare item\" key (V) over armor or a weapon: stat difference to what you wear or hold. Not in the original.", false,
                () -> cfg.itemCompare, v -> cfg.itemCompare = v));
        register("Inventory", new Toggle("Rarity background",
                "Coloured square behind items by SkyBlock rarity. Not in the original.", false,
                () -> cfg.rarityBackground, v -> cfg.rarityBackground = v));
        register("Inventory", new Toggle("Item numbers",
                "Enchant level on books, pet level, minion tier in the slot corner. Not in the original.", false,
                () -> cfg.itemNumbers, v -> cfg.itemNumbers = v));
        register("Inventory", new Toggle("Item list",
                "All SkyBlock items next to your inventory, with a search bar below (like NEU). Click = view recipe. Not in the original.", false,
                () -> cfg.itemList, v -> cfg.itemList = v));
        register("Inventory", new Toggle("Item search",
                "Search field above inventories and chests; other slots are dimmed. Not in the original.", false,
                () -> cfg.inventorySearch, v -> cfg.inventorySearch = v));
        register("Inventory", new Toggle("Slot binds",
                "In your inventory: \"Slot bind\" key over an inventory slot, then over a hotbar slot; shift-click swaps them. Not in the original.", false,
                () -> cfg.slotBindsEnabled, v -> cfg.slotBindsEnabled = v));
        register("Inventory", new Action("Clear slot binds", "Removes all slot binds.", false, () -> {
            cfg.slotBinds.clear();
            Config.save();
            dev.cleansky.Chat.info("\u00a77All slot binds removed.");
        }));
        register("Inventory", new Action("List locked slots",
                "Lock any slot, also in chests and backpacks: \"Lock slot\" key over it (L while unbound). Hotbar also with /cs lock <1-9>. Not in the original.", false,
                dev.cleansky.features.inventory.ContainerOverlays::listLocks));
        register("Settings", new Text("Hypixel API key",
                "Only for /pv (Profile Viewer). Sent only to api.hypixel.net. Get one at developer.hypixel.net. Not in the original.", false,
                () -> cfg.hypixelApiKey, v -> cfg.hypixelApiKey = v, 36, v -> v.isBlank() || dev.cleansky.net.HypixelApi.validKey(v)));
        register("General", new Toggle("Drop tracker: coins",
                "Value of each drop, total and coins per hour, plus profit of opened dungeon chests. Not in the original.", false,
                () -> cfg.dropTrackerCoins, v -> cfg.dropTrackerCoins = v));
        register("General", new Toggle("Etherwarp preview",
                "While sneaking with an Etherwarp item: target block in green, red if you can not warp there. Not in the original.", false,
                () -> cfg.etherwarpPreview, v -> cfg.etherwarpPreview = v));
        register("General", new Toggle("Spring Boots height",
                "Shows how high your charged Spring Boots jump, as a HUD and a box in the world. Not in the original.", false,
                () -> cfg.springBoots, v -> cfg.springBoots = v));
        register("General", new Toggle("NPC labels",
                "Names over the NPCs of your island (48 blocks). /cs npc <name> sets a waypoint. Not in the original.", false,
                () -> cfg.npcLabels, v -> cfg.npcLabels = v));
        register("General", new Toggle("Hide Tia / healer fairy",
                "The fairy that follows the Healer in dungeons and Tia the Fairy in the Hub are gone; you click through them. Only on your screen. Not in the original.", false,
                () -> cfg.hideTia, v -> cfg.hideTia = v));
        register("Crimson Isle", new Toggle("Faction quest HUD",
                "Today's faction quests (dailies) from the tab list, done ones green. Not in the original.", false,
                () -> cfg.crimsonQuestHud, v -> cfg.crimsonQuestHud = v));
        register("Crimson Isle", new Toggle("Quest waypoints",
                "Boxes and names at the places of open quests (minibosses, Dojo, Kuudra keys, ...). Not in the original.", false,
                () -> cfg.crimsonQuestWaypoints, v -> cfg.crimsonQuestWaypoints = v));
        register("Crimson Isle", new Toggle("Always show rescue starts",
                "Marks the rescue mission path starts even without an open Rescue Mission quest. Not in the original.", false,
                () -> cfg.crimsonRescueAlways, v -> cfg.crimsonRescueAlways = v));
        register("Crimson Isle", new IntValue("Barbarian S path",
                "Which of the two Barbarian S-tier rescue paths is drawn (like SkyHanni's path variant). Not in the original.", false,
                () -> cfg.crimsonRescueVariant, v -> cfg.crimsonRescueVariant = v, 1, 2, 1, ""));
        register("Crimson Isle", new Toggle("Kuudra helper",
                "Kuudra HP, supply crate ESP + tracer, supply piles (splits: see \"Run splits\"). Not in the original.", false,
                () -> cfg.kuudraHelper, v -> cfg.kuudraHelper = v));
        register("General", new Toggle("Party commands",
                "/pw warp, /pd disband, /pko kickoffline, /pl list, /pk /pt /pp /pa /pi <name>. Not in the original.", false,
                () -> cfg.partyCommands, v -> cfg.partyCommands = v));
        register("General", new Toggle("Pet HUD",
                "Shows your active pet and its level. Not in the original.", false,
                () -> cfg.petHud, v -> cfg.petHud = v));
        register("General", new Toggle("Ping / TPS HUD",
                "Shows your ping and the server TPS permanently. Not in the original.", false,
                () -> cfg.pingTpsHud, v -> cfg.pingTpsHud = v));
        register("Dungeon Map", new Toggle("Enable Dungeon Map",
                "Shows a map of the dungeon with room types, doors, checkmarks and players.", false,
                () -> cfg.dungeonMapEnabled, v -> cfg.dungeonMapEnabled = v));
        register("Dungeon Map", new IntValue("Map Scale", "Size of the map.", false,
                () -> cfg.dungeonMapScale, v -> cfg.dungeonMapScale = v, 60, 400, 10, "%"));
        register("Dungeon Map", new IntValue("Map X", "Distance from the left screen edge.", false,
                () -> cfg.dungeonMapX, v -> cfg.dungeonMapX = v, 0, 1000, 4, "px"));
        register("Dungeon Map", new IntValue("Map Y", "Distance from the top screen edge.", false,
                () -> cfg.dungeonMapY, v -> cfg.dungeonMapY = v, 0, 1000, 4, "px"));
        register("Dungeon Map", new Toggle("Render Checkmarks",
                "Draws the room checkmarks (white, green, failed, unexplored).", false,
                () -> cfg.dungeonMapRenderCheckmark, v -> cfg.dungeonMapRenderCheckmark = v));
        register("Dungeon Map", new Toggle("Render Hidden Rooms",
                "Also shows rooms that were scanned in the world but are not on the map yet (darkened).", false,
                () -> cfg.dungeonMapRenderHiddenRooms, v -> cfg.dungeonMapRenderHiddenRooms = v));
        register("Dungeon Map", new IntValue("Hidden room brightness",
                "How bright not-yet-explored rooms are drawn (original: 70 %). Not in the original.", false,
                () -> cfg.dungeonMapHiddenBrightness, v -> cfg.dungeonMapHiddenBrightness = v, 30, 100, 5, "%"));
        register("Dungeon Map", new Text("Uncleared room text",
                "Text colour of rooms that aren't cleared yet; cleared = white, all secrets = green. Not in the original.", false,
                () -> cfg.dungeonMapUnclearedColor, v -> cfg.dungeonMapUnclearedColor = v, 7, dev.cleansky.render.EspColor::valid));
        register("Dungeon Map", new Toggle("Player heads",
                "Draws you and your living teammates as faces, also out of render distance. Not in the original.", false,
                () -> cfg.dungeonMapPlayerHeads, v -> cfg.dungeonMapPlayerHeads = v));
        register("Dungeon Map", new Toggle("Room names",
                "Writes room names and secrets (found/total) on the map: dark = not cleared, white = cleared, green = all secrets, red = failed. Not in the original.", false,
                () -> cfg.dungeonMapRoomNames, v -> cfg.dungeonMapRoomNames = v));
        register("Dungeon Map", new Toggle("Show all hidden rooms",
                "Shows every room scanned in the world, also unexplored ones (darkened, grey name). Not in the original.", false,
                () -> cfg.dungeonMapShowAllRooms, v -> cfg.dungeonMapShowAllRooms = v));
        register("Dungeon Map", new Toggle("Secrets needed under map",
                "Shows below the map how many secrets are still needed for full score. Not in the original.", false,
                () -> cfg.dungeonMapSecretsFooter, v -> cfg.dungeonMapSecretsFooter = v));
        register("Dungeon Map", new Text("Dungeon Map Border Color", "Hex colour, e.g. #00FF00.", false,
                () -> cfg.dungeonMapBorderColor, v -> cfg.dungeonMapBorderColor = v, 7, EspColor::valid));
        register("Fishing", new Toggle("Auto Fishing",
                "Fishes for you: casts, reels on \"!!!\" and kills your sea creatures. Start/stop with the \"Start CleanSky Fisher\" key (Controls). Stay on your spot.", true,
                () -> cfg.autoFishingEnabled, v -> cfg.autoFishingEnabled = v));
        register("Fishing", new Toggle("Crouch While Fishing", "Holds sneak while fishing.", false,
                () -> cfg.autoFishingCrouch, v -> cfg.autoFishingCrouch = v));
        register("Fishing", new IntValue("Throw/Cast Delay", "Delay before each cast, in tenths of a second (5 = 0.5 s).", false,
                () -> cfg.autoFishingDelayTenths, v -> cfg.autoFishingDelayTenths = v, 1, 50, 1, "/10 s"));
        register("Fishing", new IntValue("Retry Cast Delay", "Recast when nothing bit for this long (0 = off).", false,
                () -> cfg.autoFishingRetrySeconds, v -> cfg.autoFishingRetrySeconds = v, 0, 120, 1, "s"));
        register("Fishing", new Toggle("Slug Trophy Fishing", "Only reels after the trophy fish minimum time.", false,
                () -> cfg.autoFishingSlugTrophy, v -> cfg.autoFishingSlugTrophy = v));
        register("Fishing", new Toggle("Slug Pet Equipped", "On: 10 s minimum (Slug pet). Off: 20 s.", false,
                () -> cfg.autoFishingSlugPet, v -> cfg.autoFishingSlugPet = v));
        register("Fishing", new Text("Kill Mode", "auto, off, hyperion, scepter, midas, whip, melee or other.", false,
                () -> cfg.autoFishingKillMode, v -> cfg.autoFishingKillMode = v, 8,
                v -> java.util.Set.of("auto", "off", "hyperion", "scepter", "midas", "whip", "melee", "other").contains(v.trim().toLowerCase(java.util.Locale.ROOT))));
        register("Fishing", new IntValue("Weapon Slot", "Hotbar slot for Melee / Other Weapon.", false,
                () -> cfg.autoFishingWeaponSlot, v -> cfg.autoFishingWeaponSlot = v, 1, 9, 1, ""));
        register("Fishing", new IntValue("CPS", "Clicks per second for melee.", false,
                () -> cfg.autoFishingMeleeCps, v -> cfg.autoFishingMeleeCps = v, 1, 20, 1, ""));
        register("Fishing", new Toggle("Other Weapon: Look Down", "Other Weapon aims down instead of at the sea creature.", false,
                () -> cfg.autoFishingAimLookDown, v -> cfg.autoFishingAimLookDown = v));
        register("Fishing", new Toggle("Other Weapon: Left Click", "Other Weapon left-clicks instead of right-clicking.", false,
                () -> cfg.autoFishingLeftClick, v -> cfg.autoFishingLeftClick = v));
        register("Fishing", new IntValue("Reel to Kill Delay", "Wait after reeling before killing, in tenths of a second.", false,
                () -> cfg.autoFishingReelKillDelayTenths, v -> cfg.autoFishingReelKillDelayTenths = v, 0, 20, 1, "/10 s"));
        register("Fishing", new Toggle("Ignore Squids", "Doesn't kill Squids and Night Squids.", false,
                () -> cfg.autoFishingIgnoreSquids, v -> cfg.autoFishingIgnoreSquids = v));
        register("Fishing", new Toggle("Fishing HUD", "Shows the fisher's status panel.", false,
                () -> cfg.autoFishingHud, v -> cfg.autoFishingHud = v));
        register("Fishing", new Toggle("Stridersurfer Fishing Macro",
                "Galatea: fishes on the Sawyer / South Reaches pad and kills Stridersurfers in batches. Start/stop with the \"Start CleanSky Strider Fisher\" key.", true,
                () -> cfg.stridersurferMacroEnabled, v -> cfg.stridersurferMacroEnabled = v));
        register("Fishing", new IntValue("Stridersurfer Count Threshold", "Kill once this many Stridersurfers are near you.", false,
                () -> cfg.stridersurferThreshold, v -> cfg.stridersurferThreshold = v, 1, 50, 1, ""));
        register("Fishing", new Toggle("Use Soul Whip/Flaming Flay instead", "Kills with the whip instead of the Figstone Splitter.", false,
                () -> cfg.stridersurferUseWhip, v -> cfg.stridersurferUseWhip = v));
        register("Fishing", new Toggle("Stridersurfer HUD", "Shows the macro's status panel.", false,
                () -> cfg.stridersurferHud, v -> cfg.stridersurferHud = v));
        register("Carnival", new Toggle("Automatically Accept Carnival Games",
                "Automatically clicks each chat message taking you in either of the 3 Carnival mini-games.", true,
                () -> cfg.autoAcceptCarnivalGames, v -> cfg.autoAcceptCarnivalGames = v));
        register("Carnival", new Toggle("Automatic Zombie Shootout", "Automatically completes the Carnival Zombie Shootout Minigame.", true,
                () -> cfg.autoCarnivalEnabled, v -> cfg.autoCarnivalEnabled = v));
        register("Carnival", new IntValue("Zombie Shootout Ping", "How far to predict; adjust this based on your ping.", false,
                () -> cfg.autoCarnivalPing, v -> cfg.autoCarnivalPing = v, 0, 500, 10, "ms"));
        register("Carnival", new IntValue("Zombie Rotation Smoothing", "How smoothly the camera moves.", false,
                () -> cfg.autoCarnivalZombieRotateSmoothing, v -> cfg.autoCarnivalZombieRotateSmoothing = v, 0, 10, 1, ""));
        register("Carnival", new Toggle("Automatic Carnival Fishing", "Automatically completes the Carnival Fishing Minigame.", true,
                () -> cfg.autoCarnivalFishingEnabled, v -> cfg.autoCarnivalFishingEnabled = v));
        register("Carnival", new IntValue("Fish Prediction", "How far to predict the fish (percent of its last movement).", false,
                () -> cfg.autoCarnivalFishingPrediction, v -> cfg.autoCarnivalFishingPrediction = v, 50, 300, 5, "%"));
        register("Carnival", new IntValue("Fishing Rotation Smoothing", "How smoothly the camera moves.", false,
                () -> cfg.autoCarnivalFishingRotateSmoothing, v -> cfg.autoCarnivalFishingRotateSmoothing = v, 0, 10, 1, ""));
        register("Carnival", new Toggle("Safe Water Approach", "Moves to a safe position closer to the water before fishing.", false,
                () -> cfg.autoCarnivalFishingSafeApproach, v -> cfg.autoCarnivalFishingSafeApproach = v));
        register("Carnival", new Toggle("Automatic Fruit Digging", "Automatically completes the Carnival Fruit Digging Minigame.", true,
                () -> cfg.autoCarnivalFruitDiggingEnabled, v -> cfg.autoCarnivalFruitDiggingEnabled = v));
        register("Carnival", new Toggle("Carnival HUD", "Shows which Carnival automation is active (tap sneak to pause).", false,
                () -> cfg.carnivalHudEnabled, v -> cfg.carnivalHudEnabled = v));
        register("General", new Toggle("Enable Auto Jax",
                "Automatically aims and fires at the unlit redstone lamps during Jax Practice Mode. Stand on Jax's pressure plate and hold a shortbow.", true,
                () -> cfg.autoJaxEnabled, v -> cfg.autoJaxEnabled = v));
        register("Events", new Toggle("Auto Gift Opener",
                "Turns to the nearest White, Green or Red Gift within 3.5 blocks and right-clicks it. Not in the original.", true,
                () -> cfg.autoGiftOpenerEnabled, v -> cfg.autoGiftOpenerEnabled = v));
        register("Events", new Toggle("Automatic Beach Baller",
                "Year of the Seal: places Bouncy Beach Balls and keeps them bouncing on your head. Toggle with the \"Toggle Automatic Beach Baller\" key.", true,
                () -> cfg.beachBallerEnabled, v -> cfg.beachBallerEnabled = v));
        register("Events", new Toggle("Beach Baller: Hold Down Shift", "Hold Shift while bouncing beach balls.", false,
                () -> cfg.beachBallerHoldShift, v -> cfg.beachBallerHoldShift = v));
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

        register("Dojo", new Toggle("Fully automatic Control",
                "Keeps your aim on the Wither Skeleton (with ping and jump lead), stays in the middle "
                        + "of the platform and hits zombies that get too close. Full auto-play. "
                        + "Sneak to pause/resume.", true,
                () -> cfg.fullyAutomaticControl, v -> cfg.fullyAutomaticControl = v));
        register("Dojo", new Toggle("Control: lead by ping",
                "Aims ahead by your ping plus a value measured in the test arena. Off = like the original, always at least 430 ms. "
                        + "Not in the original, not proven on Hypixel.", true,
                () -> cfg.controlAdaptiveLead, v -> cfg.controlAdaptiveLead = v));
        register("Dojo", new Toggle("Dojo clicker",
                "While you hold left click in Force (or Discipline without full auto), clicks for you "
                        + "at the CPS below. In Discipline it switches to the right sword first.", true,
                () -> cfg.dojoClickerEnabled, v -> cfg.dojoClickerEnabled = v));
        register("Dojo", new IntValue("Dojo clicker CPS",
                "Clicks per second while the Dojo clicker is active.", true,
                () -> cfg.dojoClickerCps, v -> cfg.dojoClickerCps = v,
                6, 16, 1, "CPS"));

        register("Dojo", new Toggle("Fully automatic Force",
                "Walks to and hits the highest-value zombies, never the negative ones, and won't step "
                        + "off the platform edge. Full auto-combat. Sneak to pause/resume.", true,
                () -> cfg.fullyAutomaticForce, v -> cfg.fullyAutomaticForce = v));
        register("Dojo", new Toggle("Fully Automatic Swiftness",
                "Automatically routes to the latest Swiftness lime wool target, including 1-3 block gap jumps. "
                        + "Predicts every jump before taking it. Sneak to pause/resume.", true,
                () -> cfg.fullyAutomaticSwiftness, v -> cfg.fullyAutomaticSwiftness = v));

        // Skins & Camo and useful extras: user requests (23.12.2026), not in the original. All only on your screen.
        register("Emotes", new Toggle("Emotes", "Poses for your own model, only you see them. Also /cs emote <name> and a key for the last one. Not in the original.", false,
                () -> cfg.emotes, v -> cfg.emotes = v));
        register("Emotes", new Toggle("Show emotes from outside", "Switches to the front camera while an emote plays, then back.", false,
                () -> cfg.emoteCamera, v -> cfg.emoteCamera = v));
        register("Emotes", new Toggle("Stop emote when moving", "Walking, jumping or sneaking ends the emote (except Griddy).", false,
                () -> cfg.emoteStopOnMove, v -> cfg.emoteStopOnMove = v));
        for (dev.cleansky.features.camo.Emotes.Emote e : dev.cleansky.features.camo.Emotes.Emote.values()) {
            register("Emotes", new Action(e.title, "Closes the menu and plays the emote.", false, () -> {
                Minecraft.getInstance().gui.setScreen(null);
                dev.cleansky.features.camo.Emotes.play(e);
            }));
        }
        register("Model Swap", new Toggle("Model swap", "Draws your dungeon party, other players, mobs or your pet as a skin or 3D model. Only you see it. Not in the original.", false,
                () -> cfg.modelSwap, v -> cfg.modelSwap = v));
        register("Model Swap", new Action("Choose models", "Opens the skin window (/cs skin); the button For: switches between you, party, players, mobs and pet.", false,
                dev.cleansky.gui.SkinScreen::request));
        register("Model Swap", new Text("Mob names", "Mobs whose name contains one of these get the model, separated by commas.", false,
                () -> cfg.swapMobNames, v -> cfg.swapMobNames = v, 80, v -> true));
        register("Model Swap", new IntValue("Detail for others", "Most triangles per swapped player, mob or pet. Less = more FPS.", false,
                () -> cfg.swapDetail, v -> {
                    cfg.swapDetail = v;
                    dev.cleansky.features.CustomSkin.reload();
                }, 5, 60, 5, "k"));
        register("Model Swap", new IntValue("Pet size", "Size of the pet model, 100 = as big as a player.", false,
                () -> cfg.swapPetSize, v -> cfg.swapPetSize = v, 10, 150, 5, "%"));
        register("Kill Effects", new Toggle("Kill effects", "Effects when a mob dies within 3 s of your hit. Not in the original.", false,
                () -> cfg.killEffects, v -> cfg.killEffects = v));
        register("Kill Effects", new Toggle("Every death nearby", "Also mobs within 10 blocks you did not hit yourself (arrows, abilities, party).", false,
                () -> cfg.killAll, v -> cfg.killAll = v));
        register("Kill Effects", new Toggle("Lightning", "A harmless lightning bolt on every kill.", false,
                () -> cfg.killLightning, v -> cfg.killLightning = v));
        register("Kill Effects", new Toggle("Confetti", "Coloured particles on every kill.", false,
                () -> cfg.killConfetti, v -> cfg.killConfetti = v));
        register("Kill Effects", new Toggle("+1", "A floating +1 on every kill.", false,
                () -> cfg.killPlusOne, v -> cfg.killPlusOne = v));
        register("Kill Effects", new Text("Kill sound", "Sound id like minecraft:entity.experience_orb.pickup, empty = none.", false,
                () -> cfg.killSound, v -> cfg.killSound = v, 80, dev.cleansky.features.camo.KillEffects::isSound));
        register("Kill Effects", new Text("Hit sound", "Sound id played on every hit, empty = none. Needs Kill effects.", false,
                () -> cfg.hitSound, v -> cfg.hitSound = v, 80, dev.cleansky.features.camo.KillEffects::isSound));
        register("Kill Effects", new Toggle("Ragdolls", "Dying mobs fly off, tumble and bounce. Works on its own. Not in the original.", false,
                () -> cfg.ragdolls, v -> cfg.ragdolls = v));
        register("Kill Effects", new IntValue("Ragdoll force", "How far they fly.", false,
                () -> cfg.ragdollForce, v -> cfg.ragdollForce = v, 50, 400, 25, "%"));
        register("Kill Effects", new Text("Drop sound", "Sound id for rare drops, e.g. minecraft:ui.toast.challenge_complete, empty = none.", false,
                () -> cfg.dropSound, v -> cfg.dropSound = v, 80, dev.cleansky.features.camo.KillEffects::isSound));
        register("Kill Effects", new Toggle("Jackpot", "A screen full of confetti for INSANE and RNGesus drops or ones worth enough. Not in the original.", false,
                () -> cfg.dropJackpot, v -> cfg.dropJackpot = v));
        register("Kill Effects", new IntValue("Jackpot from", "Drops worth at least this much count too (only if prices are already loaded).", false,
                () -> cfg.dropJackpotMillions, v -> cfg.dropJackpotMillions = v, 1, 500, 1, "M"));
        register("Kill Effects", new Action("Test jackpot", "Closes the menu and shows it once.", false,
                () -> {
                    Minecraft.getInstance().gui.setScreen(null);
                    dev.cleansky.features.camo.Jackpot.show("INSANE DROP!", "\u00a7dTest \u00a7e1.2B");
                }));
        register("Trails & Aura", new Toggle("Rainbow trail", "A rainbow behind you while you move. Only you see it. Not in the original.", false,
                () -> cfg.trailRainbow, v -> cfg.trailRainbow = v));
        register("Trails & Aura", new Toggle("Flame trail", "Small flames behind you.", false,
                () -> cfg.trailFlames, v -> cfg.trailFlames = v));
        register("Trails & Aura", new Toggle("Heart trail", "Hearts behind you.", false,
                () -> cfg.trailHearts, v -> cfg.trailHearts = v));
        register("Trails & Aura", new Toggle("Aura", "Particles circling around you (third person).", false,
                () -> cfg.aura, v -> cfg.aura = v));
        register("Trails & Aura", new Toggle("Halo", "A golden ring above your head (third person).", false,
                () -> cfg.halo, v -> cfg.halo = v));
        register("Trails & Aura", new Toggle("Wings", "Flapping wings on your back (third person).", false,
                () -> cfg.wings, v -> cfg.wings = v));
        register("Trails & Aura", new Text("Wing and aura color", "#RRGGBB", false,
                () -> cfg.wingColor, v -> cfg.wingColor = v, 7, v -> v.matches("#[0-9a-fA-F]{6}")));
        register("Timers", new Toggle("Timer HUD", "Time left on cookie, God Potion and forge, plus the next events. Movable in the HUD editor. Not in the original.", false,
                () -> cfg.timerHud, v -> cfg.timerHud = v));
        register("Timers", new Toggle("Timer HUD: events", "Dark Auction, Traveling Zoo, Spooky Festival, Season of Jerry and New Year.", false,
                () -> cfg.timerEvents, v -> cfg.timerEvents = v));
        register("Timers", new Toggle("Timer alerts", "Alert when a forge slot is ready or cookie / God Potion run out in 10 minutes.", false,
                () -> cfg.timerAlerts, v -> cfg.timerAlerts = v));
        register("Dungeons", new Toggle("Team summary", "After a run: rooms, secrets (estimated), crypts, deaths, terminals, levers and devices of every player in chat. "
                + "Only you see it, /cs team shows it again. Not in the original.", false,
                () -> cfg.teamSummary, v -> cfg.teamSummary = v));
        register("Dungeons", new Toggle("Run statistics", "Remembers time, splits, score, secrets, deaths and chest profit of every dungeon and Kuudra run. Not in the original.", false,
                () -> cfg.runStats, v -> cfg.runStats = v));
        register("Dungeons", new Toggle("Run statistics HUD", "This session, shown in dungeons and the Dungeon Hub.", false,
                () -> cfg.runStatsHud, v -> cfg.runStatsHud = v));
        register("Dungeons", new Action("Show run statistics", "Averages per floor (/cs runs).", false,
                dev.cleansky.gui.RunStatsScreen::request));
        register("Garden", new Toggle("Farming HUD", "Crops per hour (needs Cultivating on the tool), blocks per second and crop milestone. Movable in /cs huds. Not in the original.", false,
                () -> cfg.farmingHud, v -> cfg.farmingHud = v));
        register("Garden", new Toggle("Farming HUD: coins", "Coins per hour at bazaar instant sell or NPC price, whichever is higher.", false,
                () -> cfg.farmingCoins, v -> cfg.farmingCoins = v));
        register("Garden", new Toggle("Farming HUD: yaw and pitch", "Shows where you look, for lining up with the rows.", false,
                () -> cfg.farmingAngle, v -> cfg.farmingAngle = v));
        register("Garden", new Toggle("Visitor offers", "Next to a visitor: what the items cost, what the rewards are worth and coins per copper. Not in the original.", false,
                () -> cfg.visitorHelper, v -> cfg.visitorHelper = v));
        register("Garden", new Toggle("Visitor shopping list", "What all visitors you talked to want, on the Garden and the Hub. Counts your inventory, not your sacks.", false,
                () -> cfg.visitorList, v -> cfg.visitorList = v));
        register("Mining", new Toggle("Commission HUD", "Your commissions from the tab list. Not in the original.", false,
                () -> cfg.commissionHud, v -> cfg.commissionHud = v));
        register("Mining", new Toggle("Commission waypoints", "Marks the area of each commission in the Dwarven Mines and Glacite Tunnels, and the nearest emissary once one is done.", false,
                () -> cfg.commissionWaypoints, v -> cfg.commissionWaypoints = v));
        register("Mining", new Toggle("Commission alert", "Banner and sound when a commission is done.", false,
                () -> cfg.commissionAlert, v -> cfg.commissionAlert = v));
        register("Mining", new Toggle("Crystal Hollows map", "Small map with the places found in this lobby: where you entered them, or named with coordinates in chat. /cs ch add|remove <name>, /cs ch clear. Not in the original.", false,
                () -> cfg.crystalHollowsMap, v -> cfg.crystalHollowsMap = v));
        register("Mining", new Toggle("Crystal Hollows waypoints", "Shows the places on the map in the world too.", false,
                () -> cfg.crystalHollowsWaypoints, v -> cfg.crystalHollowsWaypoints = v));
        register("Diana", new Toggle("Burrow helper", "Marks Griffin burrows near you and guesses the next one when you use the spade. Hub only, with a spade in the hotbar. Not in the original.", false,
                () -> cfg.dianaHelper, v -> cfg.dianaHelper = v));
        register("Diana", new Toggle("Suggest warps", "Names the warp closest to the burrow. Your own key (Controls > CleanSky) then sends /warp.", false,
                () -> cfg.dianaWarp, v -> cfg.dianaWarp = v));
        register("Diana", new Toggle("Diana statistics", "Burrows per hour, creatures, feathers and coins of this session. /cs diana reset.", false,
                () -> cfg.dianaStats, v -> cfg.dianaStats = v));
        register("Diana", new Toggle("Rare creature alert", "Alert and waypoint for Inquisitor, Sphinx, King Minos and Manticore, also from coordinates in party chat.", false,
                () -> cfg.dianaRare, v -> cfg.dianaRare = v));
        register("Diana", new Toggle("Share rare creatures", "Writes the coordinates to party chat by itself when you dig up a rare creature.", true,
                () -> cfg.dianaShare, v -> cfg.dianaShare = v));
        register("Dungeons", new Toggle("Run splits: pace", "Below the run splits: how far ahead or behind your best segments you are.", false,
                () -> cfg.splitPace, v -> cfg.splitPace = v));
        for (int i = 0; i < 8; i++) {
            int slot = i;
            register("Quick Wheel", new Text("Command " + (i + 1) + (i == 0 ? " (top)" : ""), "Hold your key (Controls > CleanSky > Quick wheel), point at a command and let go. Slots run clockwise. Not in the original.", false,
                    () -> cfg.wheel[slot], v -> cfg.wheel[slot] = v, 60, v -> true));
        }
        register("Waypoints", new Toggle("Own waypoints", "Saved per island: /cs wp add <name>, remove <name>, list, clear. Not in the original.", false,
                () -> cfg.waypoints, v -> cfg.waypoints = v));
        register("Waypoints", new Toggle("Waypoints from chat", "Marks coordinates others write (x: 1, y: 2, z: 3) for three minutes, for example mineshaft corpses.", false,
                () -> cfg.waypointsChat, v -> cfg.waypointsChat = v));
        register("Waypoints", new Toggle("Fairy souls", "Marks fairy souls on this island until you find them. Already had them? /cs souls island marks all here as found.", false,
                () -> cfg.soulWaypoints, v -> cfg.soulWaypoints = v));
        register("Waypoints", new Toggle("Spider's Den relics", "Marks the relics until you find them.", false,
                () -> cfg.relicWaypoints, v -> cfg.relicWaypoints = v));
        register("Waypoints", new Toggle("Hoppity egg places", "In spring: every known egg place on this island where you have not found an egg yet.", false,
                () -> cfg.eggWaypoints, v -> cfg.eggWaypoints = v));
        register("Waypoints", new Toggle("Hoppity egg HUD", "In spring: which of the six eggs is there and when the next one appears.", false,
                () -> cfg.eggHud, v -> cfg.eggHud = v));
        register("Waypoints", new Toggle("Hoppity egg alert", "Banner and sound when a new egg appears.", false,
                () -> cfg.eggAlert, v -> cfg.eggAlert = v));
        register("Tracker", new Toggle("Coins per hour", "Purse, picked up items, sacks (needs the sack messages in chat) and reward chests, per island. /cs session reset. Not in the original.", false,
                () -> cfg.sessionHud, v -> cfg.sessionHud = v));
        register("Tracker", new Toggle("Daily list", "What is still to do today. Tick it off with /cs daily.", false,
                () -> cfg.dailyHud, v -> cfg.dailyHud = v));
        register("Tracker", new Text("Daily list: entries", "Your tasks, separated by commas. Experiments, Commissions and Fetchur tick themselves.", false,
                () -> cfg.dailyItems, v -> cfg.dailyItems = v, 300, v -> true));
        register("Tracker", new IntValue("Daily list: reset hour", "Hour (UTC) at which the list starts again.", false,
                () -> cfg.dailyResetHour, v -> cfg.dailyResetHour = v, 0, 23, 1, " UTC"));
        register("Tracker", new Toggle("Achievements", "18 achievements just for fun, only on your computer: /cs achievements. Runs need Run statistics.", false,
                () -> cfg.achievements, v -> cfg.achievements = v));
        register("Tracker", new Toggle("Remember collections", "Remembers Bestiary, Trophy Fish and rabbit menus you open: /cs bestiary, /cs trophy, /cs rabbits.", false,
                () -> cfg.collectionLists, v -> cfg.collectionLists = v));
        register("Tracker", new Toggle("Craft plan HUD", "What is missing for /cs plan [amount] <item>. Uses what Storage search remembers. Not in the original.", false,
                () -> cfg.planHud, v -> cfg.planHud = v));
        register("Tracker", new Toggle("Minion income", "Measures what each minion earns between two visits: /cs minions.", false,
                () -> cfg.minionIncome, v -> cfg.minionIncome = v));
        register("Tracker", new Action("Craft plan", "The recipe tree of your plan (/cs plan).", false, dev.cleansky.features.prices.Planner::open));
        register("Tracker", new Action("Forge profit", "Forge recipes by profit per hour (/cs forge).", false, dev.cleansky.features.prices.MoneyLists::openForge));
        register("Tracker", new Action("Missing accessories", "By coins per Magical Power (/cs accessories).", false, dev.cleansky.features.prices.MoneyLists::openAccessories));
        register("Bazaar", new Toggle("Mark outbid orders", "In your bazaar orders: green = best price, red = someone is ahead. Up to a minute old. Not in the original.", false,
                () -> cfg.orderWatch, v -> cfg.orderWatch = v));
        register("Chat", new Toggle("Own alarms", "Banner and sound when chat contains your text: /cs alarm add <text> | <banner>, list, remove <number>. Not in the original.", false,
                () -> cfg.chatAlarms, v -> cfg.chatAlarms = v));
        register("Chat", new Text("Own alarms: sound", "Sound ID, e.g. minecraft:block.bell.use. Empty = only the ping.", false,
                () -> cfg.alarmSound, v -> cfg.alarmSound = v, 100, dev.cleansky.features.camo.KillEffects::isSound));
        register("Garden", new Toggle("Pest HUD", "Pests, plots and cooldown from the tab list (/widgets).", false,
                () -> cfg.pestHud, v -> cfg.pestHud = v));
        register("Garden", new Toggle("Pest alert", "When a pest appears and when the cooldown is over.", false,
                () -> cfg.pestAlert, v -> cfg.pestAlert = v));
        register("Garden", new Toggle("Jacob's Contest HUD", "The contest from the tab list (/widgets), on every island.", false,
                () -> cfg.contestHud, v -> cfg.contestHud = v));
        register("Mining", new Toggle("Powder HUD", "Powder from the tab list (/widgets) with the amount per hour.", false,
                () -> cfg.powderHud, v -> cfg.powderHud = v));
        register("Mining", new Toggle("Mineshaft corpses", "Corpses still open in the mineshaft (/widgets), and an alert when you find a mineshaft.", false,
                () -> cfg.corpseHud, v -> cfg.corpseHud = v));
        register("Fishing", new Toggle("Sea creature HUD", "Caught this session, per hour and since the last rare one. /cs creatures reset. Not in the original.", false,
                () -> cfg.creatureHud, v -> cfg.creatureHud = v));
        register("Fishing", new Toggle("Rare sea creature alert", "Banner and sound for rare sea creatures.", false,
                () -> cfg.creatureAlert, v -> cfg.creatureAlert = v));
        register("Dungeons", new Toggle("M7 dragons", "Which dragon spawns, countdown, where to go, kill box and health. Not in the original.", false,
                () -> cfg.m7Dragons, v -> cfg.m7Dragons = v));
        register("Dungeons", new Text("M7 dragons: order", "If two spawn at once, the first of these is marked: O, R, B, P, G.", false,
                () -> cfg.m7DragonOrder, v -> cfg.m7DragonOrder = v, 5, v -> v.matches("[ORBPGorbpg]{5}")));
        register("Dungeons", new Toggle("Own routes", "Record points per room (key or /cs route add <text>) and see them again next time. /cs route undo, clear.", false,
                () -> cfg.routes, v -> cfg.routes = v));
        register("Dungeons", new Toggle("Run review", "After a run: compared with your average, and where the most time went. Needs Run statistics.", false,
                () -> cfg.runReview, v -> cfg.runReview = v));
        register("Dojo", new Toggle("Swiftness ghost", "Test arena: your best first 60 seconds run along as a ghost.", false,
                () -> cfg.swiftnessGhost, v -> cfg.swiftnessGhost = v));
        register("Profiles", new Toggle("Switch profiles by island", "Dungeon, Slayer, Farming or Default, 3 s after you arrive. Changes you make belong to the active profile. Not in the original.", false,
                () -> cfg.profilesAuto, v -> cfg.profilesAuto = v));
        for (String p : dev.cleansky.features.Profiles.NAMES) {
            register("Profiles", new Action("Use " + p, "Saves the current switches, numbers and HUD places and loads this profile (/cs profile " + p.toLowerCase(java.util.Locale.ROOT)
                    + "). A new one starts as a copy.", false, () -> dev.cleansky.features.Profiles.use(p)));
        }
        register(SETTINGS_CATEGORY, new Action("Edit HUD positions",
                "Drag every CleanSky HUD to where you want it (also /cs huds). Right-click resets one.", false,
                () -> Minecraft.getInstance().gui.setScreen(new dev.cleansky.gui.HudEditorScreen(Minecraft.getInstance().gui.screen()))));
        // Not in the original: user request (20.12.2026).
        register(SETTINGS_CATEGORY, new Toggle("UI Features Only",
                "Only visual features (ESP, HUDs, solvers, overlays) stay usable. Everything that clicks, "
                        + "aims, moves, closes menus or sends commands for you is turned off and locked. "
                        + "Switching it off restores what was on before. Not in the original.", false,
                () -> cfg.uiOnlyMode, Settings::setUiOnly));
        enforceUiOnly();
        ClientTickEvents.END_CLIENT_TICK.register(mc -> enforceUiOnly());
    }
}
