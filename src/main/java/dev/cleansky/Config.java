package dev.cleansky;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Tiny JSON config stored in .minecraft/config/cleansky.json. */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("cleansky.json");
    private static final Path SKINS = FabricLoader.getInstance().getConfigDir().resolve("cleansky-skins");
    private static final long MAX_SKIN_BYTES = 8_000_000;
    private static final long MAX_GLB_BYTES = 256_000_000;
    private static final Path STORAGE_FILE = FabricLoader.getInstance().getConfigDir().resolve("cleansky-storage.json");

    private static final Path RUNS_FILE = FabricLoader.getInstance().getConfigDir().resolve("cleansky-runs.json");

    private static final Path EXTRAS_FILE = FabricLoader.getInstance().getConfigDir().resolve("cleansky-extras.json");

    private static final class StorageFile {
        java.util.TreeMap<String, java.util.List<StoredItem>> containers = new java.util.TreeMap<>();
    }
    private static Config instance = new Config();

    public boolean fullbright = false;
    /** Third person while holding a Hyperion (user request, not in the original). */
    public boolean hyperionThirdPerson = false;
    /** Camera / particles / dungeon extras (user requests, not in the original). */
    public boolean disableSecondPerson = false;
    public boolean hideInventoryEffects = true;
    public boolean hideHudEffects = false;
    public boolean particlesDisableAll = false;
    public boolean particlesExplosion = false;
    public boolean particlesCrit = false;
    public boolean particlesDamage = false;
    public boolean particlesSmoke = false;
    public boolean particlesPortal = false;
    public boolean particlesFirework = false;
    public boolean particlesWater = false;
    public boolean particlesBlockBreak = false;
    public String particlesCustom = "";
    public boolean secretWaypointsClearer = true;
    public boolean secretWaypointsLabels = true;
    public boolean mimicHelper = true;
    public boolean terracottaTimer = true;
    public boolean lividSolver = true;
    public boolean fireFreezeTimer = true;
    /** Own player model size, only on your screen (user request, not in the original). */
    public boolean playerModelEnabled = false;
    /** Other players' model sizes by name (lower case) -> "h,w,l" (user request, not in the original). */
    public boolean playerModelOthersEnabled = true;
    public java.util.Map<String, String> playerModelOthers = new java.util.HashMap<>();
    /** Hide other players (user request, not in the original). */
    public boolean hidePlayersEnabled = false;
    public int hidePlayersRange = 0;
    public String hidePlayersWhitelist = "";
    /** Chat Filter (user request, not in the original). */
    public boolean chatFilterKillCombo = true;
    public boolean chatFilterMana = true;
    public boolean chatFilterCooldown = true;
    public boolean chatFilterAbilityDamage = false;
    public boolean chatFilterBlocks = true;
    public boolean chatFilterBank = false;
    public boolean chatFilterWatchdog = true;
    public boolean chatFilterFriendGuild = false;
    public boolean chatFilterStash = false;
    public String chatFilterCustom = "";
    public int playerModelHeightPct = 100;
    public int playerModelWidthPct = 100;
    public int playerModelLengthPct = 100;
    /** Implosion damage under the crosshair instead of chat (user request, not in the original). */
    public boolean implosionDisplay = true;
    /** Slayer Spawn Overlay (user request, not in the original). */
    public boolean slayerSpawnOverlayEnabled = true;
    /** Hide other mobs while your/hit slayer boss is up (user request, not in the original). */
    public boolean slayerHideOtherMobs = false;
    /** Crosshair passes through everything but the focused boss (user request, not in the original). */
    public boolean slayerOnlyBossHittable = false;
    /** Slayer Counter for carries (user request, not in the original). Mode: off, bosses or xp. */
    public String slayerCounterMode = "off";
    public long slayerCounterGoal = 0;
    public long slayerCounterProgress = 0;
    public long slayerCounterBaseXp = 0;
    public int slayerCounterBosses = 0;
    public int slayerCounterLastXp = 0;
    public int slayerCarryTier = 4;
    /** Carry customers: name -> bosses left; HUDs and alerts (user request, not in the original). */
    public java.util.Map<String, Integer> slayerCarries = new java.util.LinkedHashMap<>();
    public boolean slayerCarryHud = true;
    public boolean slayerStatsHud = true;
    public boolean slayerBossAlert = true;
    public boolean slayerMinibossAlert = true;
    public boolean slayerCounterHud = true;
    public int slayerCounterX = 4;
    public int slayerCounterY = 170;
    /** Slayer Miniboss ESP + tracer, always through walls (user request, not in the original). */
    public boolean slayerMinibossESPEnabled = true;
    public boolean slayerMinibossTracer = true;
    public String slayerMinibossColor = "#FF55FF";
    public int slayerSpawnOverlayX = 4;
    public int slayerSpawnOverlayY = 120;
    /** Block Highlight (/cs highlight; user request, not in the original). Positions as "x,y,z". */
    public boolean blockHighlightEnabled = true;
    public String blockHighlightColor = "#00FFFF";
    public boolean blockHighlightThroughWalls = true;
    public java.util.List<String> blockHighlightPositions = new java.util.ArrayList<>();
    public boolean petKeybinds = true;
    public boolean wardrobeKeybinds = true;
    /** Ticks to wait after the wardrobe menu has loaded before clicking (20 ticks = 1 s). */
    public int wardrobeClickDelayTicks = 4;
    public boolean bazaarQuickTrade = true;
    public boolean bazaarAutoSell = true;
    public boolean autoFusion = true;
    public int autoFusionDelayMs = 150;
    public boolean loadoutKeybinds = true;
    public boolean loadoutCloseAfterUse = false;
    public boolean autoRuneCombine = true;
    public int autoRuneCombineExtraDelayMs = 0;
    public boolean factoryHelper = true;
    public boolean autoBookCombine = true;
    public boolean autoBookCombineMessages = true;
    public int autoBookCombineDelayMs = 0;
    public boolean witherShieldOverlay = true;
    public boolean dojoChallengeTracking = true;
    public boolean fullyAutomaticMastery = false;
    public boolean fullyAutomaticDiscipline = false;
    public boolean disciplineSwordAssist = true;
    public boolean fullyAutomaticForce = false;
    public boolean fullyAutomaticSwiftness = false;
    public boolean fullyAutomaticControl = false;
    public boolean autoConversationEnabled = false;
    public boolean highlightCakePlayersEnabled = false;
    public boolean autoCakeEaterEnabled = false;
    public boolean autoClaimRafflesEnabled = false;
    public boolean autoCloseSecretChests = false;
    public boolean skyblockPackEnabled = false;
    public boolean skyblockPackVanillaColors = true;
    public boolean skyblockPackVanillaTooltip = true;
    public boolean skyblockPackPreItems = true;
    public String skyblockPackOverridesJson = "{}";
    public boolean customMobEspEnabled = false;
    public int customMobEspUpdateDelay = 4;
    public boolean customMobEspThroughWalls = true;
    public String customMobEspEntriesJson = "[]";
    public boolean slayerESPEnabled = false;
    public String slayerESPColor = "#32CD32";
    public int slayerESPOpacityPct = 60;
    public boolean slayerESPThroughWalls = false;
    public boolean slayerClickerEnabled = false;
    public int slayerClickerCps = 10;
    public boolean slayerHPDisplayEnabled = false;
    public boolean autoSoulcryEnabled = false;
    public boolean terminatorClickerEnabled = false;
    public boolean witherDoorHighlightEnabled = false;
    public boolean blazeSolver = false;
    public boolean boulderSolver = false;
    public boolean creeperBeamsSolver = false;
    public boolean iceFillSolver = false;
    public boolean iceFillOptimizedPatterns = false;
    public boolean automaticIceFill = false;
    public boolean icePathSolver = false;
    public boolean teleportMazeSolver = false;
    public boolean threeWeirdosSolver = false;
    public boolean ticTacToeSolver = false;
    public boolean triviaSolver = false;
    public boolean waterBoardSolver = false;
    public boolean waterBoardEfficient = false;
    public boolean fastJoinDungeons = false;
    public boolean fastJoinMaster = false;
    public boolean fastJoinKuudra = false;
    public boolean dbDisplayEnabled = false;
    public boolean simonSaysHelperEnabled = false;
    public String simonSaysFirstColor = "#00FF00";
    public String simonSaysSecondColor = "#FFFF00";
    public String simonSaysThirdColor = "#FF0000";
    public boolean automaticSimonSays = false;
    public int automaticSimonSaysDelay = 160;
    public boolean automaticSimonSaysSkip = true;
    public boolean autoGfsEnabled = false;
    public boolean autoGfsPearls = true;
    public boolean autoGfsSuperboom = true;
    public boolean autoGfsJerry = false;
    public boolean autoGfsDecoy = false;
    public boolean autoGfsInDungeonsOnly = false;
    public boolean terminalSolverEnabled = false;
    public boolean terminalPanesEnabled = true;
    public boolean terminalRubixEnabled = true;
    public boolean terminalNumbersEnabled = true;
    public boolean terminalStartsWithEnabled = true;
    public boolean terminalSelectAllEnabled = true;
    public boolean terminalMelodyEnabled = true;
    public boolean automaticTerminals = false;
    public String terminalGeneralColor = "#00FF00";
    public String terminalOrderFirstColor = "#00FF00";
    public String terminalOrderSecondColor = "#006DC8";
    public String terminalOrderThirdColor = "#EA3F3F";
    public boolean autoSellEnabled = false;
    public boolean dungeonMapEnabled = true;
    public boolean autoFishingEnabled = false;
    public boolean autoFishingCrouch = false;
    public int autoFishingDelayTenths = 5;
    public int autoFishingRetrySeconds = 12;
    public boolean autoFishingSlugTrophy = false;
    public boolean autoFishingSlugPet = true;
    public String autoFishingKillMode = "auto";
    public int autoFishingWeaponSlot = 1;
    public int autoFishingMeleeCps = 12;
    public boolean autoFishingAimLookDown = false;
    public boolean autoFishingLeftClick = false;
    public int autoFishingReelKillDelayTenths = 4;
    public boolean autoFishingIgnoreSquids = false;
    public boolean autoFishingHud = true;
    public boolean stridersurferMacroEnabled = false;
    public boolean autoAcceptCarnivalGames = false;
    public boolean autoCarnivalEnabled = false;
    public int autoCarnivalPing = 120;
    public int autoCarnivalZombieRotateSmoothing = 0;
    public boolean autoCarnivalFishingEnabled = false;
    public int autoCarnivalFishingPrediction = 75;
    public int autoCarnivalFishingRotateSmoothing = 0;
    public boolean autoCarnivalFishingSafeApproach = true;
    public boolean autoCarnivalFruitDiggingEnabled = false;
    public boolean carnivalHudEnabled = true;
    public boolean autoJaxEnabled = false;
    public boolean beachBallerEnabled = false;
    public boolean autoGiftOpenerEnabled = false;
    public boolean beachBallerHoldShift = true;
    public int stridersurferThreshold = 10;
    public boolean stridersurferUseWhip = false;
    public boolean stridersurferHud = true;
    public int dungeonMapScale = 180;
    public int dungeonMapX = 4;
    public int dungeonMapY = 4;
    public boolean dungeonMapRenderCheckmark = true;
    public boolean dungeonMapRenderHiddenRooms = false;
    public boolean dungeonMapRoomNames = true;
    public boolean dungeonMapShowAllRooms = true;
    public boolean dungeonMapSecretsFooter = true;
    public boolean dungeonScoreHud = true;
    public boolean dungeonScorePaul = false;
    public boolean keyDoorsUntilPassed = true;
    public boolean leapOverlay = true;
    public boolean leapMap = true;
    public boolean bloodDoorHighlight = true;
    public boolean bloodDoorTracer = true;
    public String bloodDoorColor = "#FF1E78";
    public String dungeonMapUnclearedColor = "#101010";
    public boolean croesusHighlight = true;
    public boolean croesusProfit = true;
    public boolean croesusLivePrices = true;
    /** Teammate outlines in class colours (not in the original). */
    public boolean teammateHighlight = false;
    public boolean teammateHighlightThroughWalls = true;
    public boolean bloodTimer = true;
    /** Run splits for dungeons and Kuudra (not in the original), personal bests per segment in ms. */
    public boolean runSplits = true;
    /** Session drop tracker (not in the original). */
    public boolean dropTracker = false;
    /** Banner + ping on party invites (not in the original). */
    public boolean partyInviteAlert = false;
    /** All / Party / Guild / Private tabs above the chat input (not in the original). */
    public boolean chatTabs = true;
    /** In the Party / Guild / Private tab, typed chat goes to /pc, /gc, /msg (not in the original). */
    public boolean chatTabsSendInChannel = true;
    public java.util.Map<String, Long> splitBests = new java.util.HashMap<>();
    public boolean rarityBackground = true;
    /** Tooltip line "Reforge: Fabled (Dragon Claw)" (not in the original). */
    public boolean reforgeInfo = false;
    public boolean itemNumbers = true;
    /** Prices in item tooltips and the value panel (not in the original). */
    public boolean itemPrices = true;
    public boolean itemPricesAuctions = true;
    public boolean itemPricesCraft = true;
    public boolean itemPricesExtras = true;
    public boolean containerValue = true;
    public boolean itemObtained = false;
    public boolean tooltipScroll = true;
    public boolean inventoryFullAlert = false;
    public boolean storageSearch = true;
    public boolean protectItems = true;
    /** Million coins. */
    public int protectItemsFrom = 1;
    public boolean auctionWarning = true;
    /** Percent of the lowest BIN. */
    public int auctionWarningBelow = 80;
    public boolean missingEnchants = true;
    public boolean itemCompare = true;
    public boolean dropTrackerCoins = true;
    public boolean etherwarpPreview = true;
    public boolean springBoots = true;
    public boolean leapMenu = true;
    /** Locked slots of chests and other menus, "menu title#slot" (not in the original). */
    public java.util.List<String> lockedMenuSlots = new java.util.ArrayList<>();
    public boolean inventorySearch = true;
    public boolean itemList = true;
    public boolean noFog = false;
    public boolean noWeather = false;
    public boolean noFire = false;
    public boolean noHurtCam = false;
    public boolean noViewBobbing = false;
    public boolean infiniteChat = true;
    public boolean chatTimestamps = false;
    public boolean compactChat = true;
    public boolean copyChat = true;
    public int zoomFactor = 4;
    public boolean hideOwnArmor = false;
    public boolean abilityCooldownHud = true;
    public boolean heldItemCustom = false;
    public int heldItemX = 0;
    public int heldItemY = 0;
    public int heldItemZ = 0;
    public int heldItemScale = 100;
    public int swingSpeed = 100;
    public boolean partyFinderList = true;
    public String hypixelApiKey = "";
    public boolean npcLabels = false;
    public boolean hideTia = false;
    public boolean crimsonQuestHud = true;
    public boolean crimsonQuestWaypoints = true;
    public boolean crimsonRescueAlways = false;
    public int crimsonRescueVariant = 1;
    public boolean kuudraHelper = true;
    public boolean partyCommands = true;
    public String petLast = "";
    public String petLastXp = "";
    public boolean slayerMinibossOnlyMine = true;
    public int slayerMinibossOwnRange = 12;
    public int renderOpacity = 200;
    public int dungeonMapHiddenBrightness = 85;
    public java.util.Map<String, Integer> hudScales = new java.util.HashMap<>();
    public java.util.Map<Integer, Integer> slotBinds = new java.util.HashMap<>();
    public boolean slotBindsEnabled = true;
    public boolean terminalCustomGui = true;
    public int terminalSize = 150;
    public boolean terminalBlockWrongClicks = true;
    public boolean terminalWaypoints = true;
    public boolean arrowAlignSolver = true;
    public boolean arrowAlignBlockWrong = true;
    public boolean sharpShooterSolver = true;
    public boolean lightsDeviceSolver = true;
    public boolean dungeonMapPlayerHeads = true;
    public java.util.List<Integer> lockedSlots = new java.util.ArrayList<>();
    /** Locked slots of your own inventory outside the hotbar (Inventory container slot, 39 = head). */
    public java.util.List<Integer> lockedInvSlots = new java.util.ArrayList<>();
    public boolean petHud = true;
    public boolean pingTpsHud = false;
    public java.util.Map<String, String> commandAliases = new java.util.LinkedHashMap<>();
    public String dungeonMapBorderColor = "#00FF00";
    public String autoSellExtraItems = "";
    public String autoSellDisabledDefaults = "";
    public boolean enableAutoMelody = false;
    public boolean drSolverEnabled = false;
    public boolean riftAutomationHudEnabled = true;
    public int melodyClickDelayMs = 150;
    public boolean secretWaypointsEnabled = false;
    public boolean bloodCampHelperEnabled = false;
    public String bloodCampBoxColor = "#FF5555";
    public String bloodCampTimerColor = "#55FF55";
    public boolean secretWaypointsThroughWalls = true;
    public String secretWaypointGreenColor = "#78FF68";
    public String secretWaypointBlueColor = "#668CFF";
    public String secretWaypointCyanColor = "#65FFF1";
    public String secretWaypointPurpleColor = "#DC75FF";
    public boolean witherDoorHighlightAllDoors = false;
    public boolean dungeonESPEnabled = false;
    public String dungeonESPStarColor = "#FF0000";
    public String dungeonESPSAColor = "#9d4ee6";
    public String dungeonESPBatColor = "#00fc2a";
    public int dungeonESPOpacityPct = 30;
    public boolean dungeonESPThroughWalls = false;
    public boolean dungeonESPPerfMode = false;
    public int terminatorClickerCps = 5;
    public boolean autoConversationSelectFirst = false;
    public boolean dojoClickerEnabled = false;
    public int dojoClickerCps = 10;
    public boolean autoExperiments = false;
    public int autoExperimentsTickDelay = 2;
    public boolean minionAutoClaim = false;
    public boolean healingWandEnabled = false;
    public int healingWandHealth = 80;
    public int healingWandCooldown = 4;
    public boolean healingSwordEnabled = false;
    public int healingSwordHealth = 40;
    public int healingSwordCooldown = 2;
    public boolean healingGloomlockEnabled = false;
    public int healingGloomlockHealth = 20;
    public int healingGloomlockCooldown = 5;
    public boolean jerryESPEnabled = false;
    public boolean jerryTracerEnabled = false;
    public boolean jerryESPIgnorePlayerNames = false;
    public boolean jerryAlertEnabled = true;
    public boolean jerryAlertSoundEnabled = true;
    public boolean jerryBoxOpenerEnabled = false;
    public boolean mayorDisplayEnabled = false;
    public String perkpocalypseMayor = "";
    public long perkpocalypseExpiresAt = 0L;
    /**
     * "UI Features Only" master switch (not in the original): while on, every toggle that acts for the
     * player is forced off. {@link #uiOnlyRestore} remembers what was on so switching it off restores it.
     */
    public boolean uiOnlyMode = false;
    /** HUD offsets from the HUD editor: id -> "dx,dy". */
    /** File name in config/cleansky-skins, empty = real skin (features/CustomSkin). */
    public String customSkin = "";
    /** auto, slim or wide. */
    public String customSkinArms = "auto";
    /** Extra turn of .glb models in degrees, if one faces the wrong way. */
    public int customModelTurn = 0;
    /** Most triangles of a .glb model, in thousands. */
    public int customModelDetail = 60;
    /** Moves legs and head of upright .glb models without a skeleton. */
    public boolean customModelAutoMove = true;
    /** features/ModelSpin: own model spins, only on this screen. */
    public boolean modelSpin = false;
    public int modelSpinSpeed = 1080;
    public boolean modelSpinJitter = false;
    public boolean modelSpinLookDown = false;
    public boolean autoWalk = false;
    public boolean autoWalkShowPath = true;
    public java.util.Map<String, String> hudOffsets = new java.util.HashMap<>();
    public java.util.List<String> uiOnlyRestore = new java.util.ArrayList<>();

    public boolean emotes = true;
    public String emoteLast = "DAB";
    public boolean emoteCamera = true;
    public boolean emoteStopOnMove = true;
    public boolean modelSwap = false;
    public String swapParty = "";
    public String swapPlayers = "";
    public String swapMobs = "";
    public String swapPet = "";
    public String swapMobNames = "Necron";
    /** Thousand triangles for everyone but you. */
    public int swapDetail = 15;
    public int swapPetSize = 45;
    /** file@turn -> shoulder and hand of both arms, see gui/ArmScreen */
    public java.util.Map<String, float[]> modelArms = new java.util.HashMap<>();
    public boolean killEffects = false;
    public boolean killAll = false;
    public boolean killLightning = true;
    public boolean killConfetti = true;
    public boolean killPlusOne = true;
    public String killSound = "minecraft:entity.experience_orb.pickup";
    public String hitSound = "";
    public boolean ragdolls = false;
    public int ragdollForce = 100;
    public String dropSound = "";
    public boolean dropJackpot = false;
    public int dropJackpotMillions = 10;
    public boolean trailRainbow = false;
    public boolean trailFlames = false;
    public boolean trailHearts = false;
    public boolean aura = false;
    public boolean halo = false;
    public boolean wings = false;
    public String wingColor = "#9B5CFF";
    public boolean timerHud = false;
    public boolean timerEvents = true;
    public boolean timerAlerts = false;
    public java.util.Map<String, Long> timerEnds = new java.util.TreeMap<>();
    public boolean teamSummary = true;
    public boolean controlAdaptiveLead = true;
    public boolean runStats = false;
    public boolean runStatsHud = false;
    public boolean splitPace = true;
    public String[] wheel = {"/warp hub", "/pets", "/wardrobe", "/ec", "/warp dungeon_hub", "/storage", "/bz", "/ah"};
    public boolean waypoints = true;
    public boolean waypointsChat = false;
    public boolean chatAlarms = true;
    public String alarmSound = "minecraft:block.bell.use";
    public boolean dailyHud = false;
    public String dailyItems = "Experiments, Commissions, Crimson quests, Fetchur, Puzzler";
    public int dailyResetHour = 0;
    public boolean achievements = true;
    public boolean sessionHud = false;
    public boolean planHud = false;
    public boolean minionIncome = false;
    public boolean orderWatch = true;
    public boolean collectionLists = true;
    public boolean pestHud = false;
    public boolean pestAlert = false;
    public boolean contestHud = false;
    public boolean powderHud = false;
    public boolean corpseHud = false;
    public boolean creatureHud = false;
    public boolean creatureAlert = false;
    public boolean m7Dragons = false;
    public String m7DragonOrder = "ORBPG";
    public boolean routes = false;
    public boolean runReview = true;
    public boolean soulWaypoints = false;
    public boolean relicWaypoints = false;
    public boolean eggWaypoints = false;
    public boolean eggHud = false;
    public boolean eggAlert = false;
    public boolean swiftnessGhost = true;
    public boolean dianaHelper = false;
    public boolean dianaWarp = true;
    public boolean dianaStats = true;
    public boolean dianaRare = true;
    public boolean dianaShare = false;
    public java.util.Set<String> dianaLockedWarps = new java.util.HashSet<>();
    public boolean commissionHud = false;
    public boolean commissionWaypoints = false;
    public boolean commissionAlert = false;
    public boolean crystalHollowsMap = false;
    public boolean crystalHollowsWaypoints = true;
    public boolean farmingHud = false;
    public boolean farmingCoins = true;
    public boolean farmingAngle = true;
    public boolean visitorHelper = false;
    public boolean visitorList = false;
    public boolean profilesAuto = false;
    public String profile = "Default";
    public java.util.Map<String, dev.cleansky.features.Profiles.Saved> profiles = new java.util.HashMap<>();

    private Config() {}

    public static Config get() {
        return instance;
    }

    public static void load() {
        if (Files.exists(FILE)) {
            try {
                Config loaded = GSON.fromJson(Files.readString(FILE), Config.class);
                if (loaded != null) {
                    instance = loaded;
                }
            } catch (Exception e) {
                CleanSkyClient.LOGGER.warn("Could not read {}, using defaults.", FILE, e);
            }
        }
        instance.wardrobeClickDelayTicks = Math.max(0, Math.min(40, instance.wardrobeClickDelayTicks));
        instance.autoFusionDelayMs = Math.max(50, Math.min(500, instance.autoFusionDelayMs));
        instance.autoRuneCombineExtraDelayMs = Math.max(0, Math.min(200, instance.autoRuneCombineExtraDelayMs));
        instance.autoBookCombineDelayMs = Math.max(0, Math.min(200, instance.autoBookCombineDelayMs));
        if (instance.blockHighlightPositions == null) {
            instance.blockHighlightPositions = new java.util.ArrayList<>();
        }
        if (instance.slayerCounterMode == null) {
            instance.slayerCounterMode = "off";
        }
        if (instance.hidePlayersWhitelist == null) {
            instance.hidePlayersWhitelist = "";
        }
        if (instance.wheel == null || instance.wheel.length != 8) {
            instance.wheel = java.util.Arrays.copyOf(instance.wheel == null ? new String[8] : instance.wheel, 8);
        }
        for (int i = 0; i < 8; i++) {
            instance.wheel[i] = instance.wheel[i] == null ? "" : instance.wheel[i];
        }
        if (instance.dianaLockedWarps == null) {
            instance.dianaLockedWarps = new java.util.HashSet<>();
        }
        if (instance.splitBests == null) {
            instance.splitBests = new java.util.HashMap<>();
        }
        if (instance.hudScales == null) {
            instance.hudScales = new java.util.HashMap<>();
        }
        if (instance.slotBinds == null) {
            instance.slotBinds = new java.util.HashMap<>();
        }
        if (instance.lockedInvSlots == null) {
            instance.lockedInvSlots = new java.util.ArrayList<>();
        }
        if (instance.lockedMenuSlots == null) {
            instance.lockedMenuSlots = new java.util.ArrayList<>();
        }
        if (instance.lockedSlots == null) {
            instance.lockedSlots = new java.util.ArrayList<>();
        }
        if (instance.commandAliases == null) {
            instance.commandAliases = new java.util.LinkedHashMap<>();
        }
        if (instance.particlesCustom == null) {
            instance.particlesCustom = "";
        }
        if (instance.chatFilterCustom == null) {
            instance.chatFilterCustom = "";
        }
        if (instance.hudOffsets == null) {
            instance.hudOffsets = new java.util.HashMap<>();
        }
        if (instance.customSkin == null) {
            instance.customSkin = "";
        }
        if (instance.customSkinArms == null) {
            instance.customSkinArms = "auto";
        }
        if (instance.modelArms == null) {
            instance.modelArms = new java.util.HashMap<>();
        }
        if (instance.timerEnds == null) {
            instance.timerEnds = new java.util.TreeMap<>();
        }
        if (instance.profiles == null) {
            instance.profiles = new java.util.HashMap<>();
        }
        if (instance.uiOnlyRestore == null) {
            instance.uiOnlyRestore = new java.util.ArrayList<>();
        }
        save();
    }

    /** File name without .png, .geo.json, .json or .glb; unchanged if it is none of them. */
    public static String skinBase(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        for (String end : new String[] {".png", ".geo.json", ".json", ".glb"}) {
            if (lower.endsWith(end) && name.length() > end.length()) {
                return name.substring(0, name.length() - end.length());
            }
        }
        return name;
    }

    /** Skin files in config/cleansky-skins (features/CustomSkin). */
    public static java.util.List<String> skins() {
        try {
            Files.createDirectories(SKINS);
            try (var files = Files.list(SKINS)) {
                return files.filter(Files::isRegularFile).map(f -> f.getFileName().toString())
                        .filter(n -> !skinBase(n).equals(n)).sorted(String.CASE_INSENSITIVE_ORDER).toList();
            }
        } catch (IOException e) {
            CleanSkyClient.LOGGER.warn("Could not list {}.", SKINS, e);
            return java.util.List.of();
        }
    }

    private static long maxSkinBytes(String name) {
        return name.toLowerCase(java.util.Locale.ROOT).endsWith(".glb") ? MAX_GLB_BYTES : MAX_SKIN_BYTES;
    }

    public static byte[] readSkin(String name) throws IOException {
        Path file = SKINS.resolve(Path.of(name).getFileName());
        if (Files.size(file) > maxSkinBytes(name)) {
            throw new IOException("file too big");
        }
        return Files.readAllBytes(file);
    }

    /** Copies a PNG or 3D model the user dropped on the skin screen; an existing file with that name is kept. Returns the name, or null. */
    public static String addSkin(Path source) {
        try {
            String name = source.getFileName().toString();
            String base = skinBase(name);
            if (base.equals(name) || Files.size(source) > maxSkinBytes(name)) {
                return null;
            }
            Files.createDirectories(SKINS);
            Path to = SKINS.resolve(name);
            for (int i = 2; Files.exists(to); i++) {
                if (Files.mismatch(source, to) < 0) {
                    return to.getFileName().toString(); // already there
                }
                to = SKINS.resolve(base + " (" + i + ")" + name.substring(base.length()));
            }
            Files.copy(source, to);
            return to.getFileName().toString();
        } catch (IOException e) {
            CleanSkyClient.LOGGER.warn("Could not add skin {}.", source, e);
            return null;
        }
    }

    /** Remembered storage contents (features/inventory/StorageSearch): container -> items. Own file, it can get big. */
    public static java.util.Map<String, java.util.List<StoredItem>> loadStorage() {
        if (Files.exists(STORAGE_FILE)) {
            try {
                StorageFile f = GSON.fromJson(Files.readString(STORAGE_FILE), StorageFile.class);
                if (f != null && f.containers != null) {
                    f.containers.values().removeIf(java.util.Objects::isNull);
                    return f.containers;
                }
            } catch (IOException | RuntimeException e) {
                CleanSkyClient.LOGGER.warn("Could not read {}.", STORAGE_FILE, e);
            }
        }
        return new java.util.TreeMap<>();
    }

    public static void saveStorage(java.util.Map<String, java.util.List<StoredItem>> storage) {
        try {
            StorageFile f = new StorageFile();
            f.containers.putAll(storage);
            Files.writeString(STORAGE_FILE, GSON.toJson(f));
        } catch (IOException e) {
            CleanSkyClient.LOGGER.warn("Could not write {}.", STORAGE_FILE, e);
        }
    }

    /** Finished runs (features/RunStats), oldest first. */
    public static java.util.List<dev.cleansky.features.RunStats.Run> loadRuns() {
        if (Files.exists(RUNS_FILE)) {
            try {
                var read = GSON.fromJson(Files.readString(RUNS_FILE), dev.cleansky.features.RunStats.Run[].class);
                if (read != null) {
                    var list = new java.util.ArrayList<>(java.util.Arrays.asList(read));
                    list.removeIf(r -> r == null || r.floor == null || r.splits == null);
                    return list;
                }
            } catch (IOException | RuntimeException e) {
                CleanSkyClient.LOGGER.warn("Could not read {}.", RUNS_FILE, e);
            }
        }
        return new java.util.ArrayList<>();
    }

    public static void saveRuns(java.util.List<dev.cleansky.features.RunStats.Run> runs) {
        try {
            Files.writeString(RUNS_FILE, GSON.toJson(runs));
        } catch (IOException e) {
            CleanSkyClient.LOGGER.warn("Could not write {}.", RUNS_FILE, e);
        }
    }

    /** Waypoints, routes, alarms, found things ... (features/Extras). A file that can't be read is kept as .broken. */
    public static dev.cleansky.features.Extras loadExtras() {
        if (Files.exists(EXTRAS_FILE)) {
            try {
                var read = GSON.fromJson(Files.readString(EXTRAS_FILE), dev.cleansky.features.Extras.class);
                if (read != null) {
                    return read;
                }
            } catch (IOException | RuntimeException e) {
                CleanSkyClient.LOGGER.warn("Could not read {}.", EXTRAS_FILE, e);
                try {
                    Files.move(EXTRAS_FILE, EXTRAS_FILE.resolveSibling("cleansky-extras.json.broken"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e2) {
                    CleanSkyClient.LOGGER.warn("Could not keep {}.", EXTRAS_FILE, e2);
                }
            }
        }
        return new dev.cleansky.features.Extras();
    }

    public static void saveExtras(dev.cleansky.features.Extras extras) {
        try {
            Files.writeString(EXTRAS_FILE, GSON.toJson(extras));
        } catch (IOException e) {
            CleanSkyClient.LOGGER.warn("Could not write {}.", EXTRAS_FILE, e);
        }
    }

    /** @param value estimated worth when last seen, 0 = unknown */
    public record StoredItem(int slot, String id, String name, int count, double value) {}

    public static void save() {
        try {
            Files.writeString(FILE, GSON.toJson(instance));
        } catch (IOException e) {
            CleanSkyClient.LOGGER.warn("Could not write {}.", FILE, e);
        }
    }
}
