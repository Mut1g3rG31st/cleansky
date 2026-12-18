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
    private static Config instance = new Config();

    public boolean fullbright = false;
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
    public boolean jerryAlertEnabled = true;
    public boolean jerryAlertSoundEnabled = true;
    public boolean jerryBoxOpenerEnabled = false;
    public boolean mayorDisplayEnabled = false;
    public String perkpocalypseMayor = "";
    public long perkpocalypseExpiresAt = 0L;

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
        save();
    }

    public static void save() {
        try {
            Files.writeString(FILE, GSON.toJson(instance));
        } catch (IOException e) {
            CleanSkyClient.LOGGER.warn("Could not write {}.", FILE, e);
        }
    }
}
