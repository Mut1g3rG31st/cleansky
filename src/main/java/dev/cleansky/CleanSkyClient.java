package dev.cleansky;

import dev.cleansky.commands.CleanSkyCommand;
import dev.cleansky.features.BazaarAutoSell;
import dev.cleansky.features.AutoFusion;
import dev.cleansky.features.BazaarQuickTrade;
import dev.cleansky.features.FactoryHelper;
import dev.cleansky.features.AutoBookCombine;
import dev.cleansky.features.AutoExperiments;
import dev.cleansky.features.AutoMinion;
import dev.cleansky.features.jerry.JerryAlert;
import dev.cleansky.features.jerry.JerryBoxOpener;
import dev.cleansky.features.jerry.MayorDisplay;
import dev.cleansky.features.healing.AutoHealing;
import dev.cleansky.util.ActionBarStats;
import dev.cleansky.features.Fullbright;
import dev.cleansky.features.dojo.AutoDojo;
import dev.cleansky.features.dojo.AutomaticDiscipline;
import dev.cleansky.features.dojo.AutomaticForce;
import dev.cleansky.features.dojo.Discipline;
import dev.cleansky.features.dojo.Mastery;
import dev.cleansky.features.WitherShieldOverlay;
import dev.cleansky.features.AutoRuneCombine;
import dev.cleansky.features.LoadoutKeybinds;
import dev.cleansky.features.PetKeybinds;
import dev.cleansky.features.WardrobeKeybinds;
import dev.cleansky.gui.GuiOpener;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client entrypoint. Every feature registers itself via Fabric API events.
 * There is deliberately no networking code. As of milestone 11 there are two small mixins (see
 * dev.cleansky.mixin), used only to notice a vanilla sound being played; everything else still
 * works purely through Fabric API events and polling the open menu.
 */
public final class CleanSkyClient implements ClientModInitializer {
    public static final String MOD_ID = "cleansky";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitializeClient() {
        Config.load();
        Settings.init();
        KeyBinds.init();
        GuiOpener.init();
        Fullbright.init();
        PetKeybinds.init();
        WardrobeKeybinds.init();
        BazaarAutoSell.init();
        BazaarQuickTrade.init();
        AutoFusion.init();
        LoadoutKeybinds.init();
        AutoRuneCombine.init();
        FactoryHelper.init();
        AutoBookCombine.init();
        AutoExperiments.init();
        AutoMinion.init();
        ActionBarStats.init();
        AutoHealing.init();
        JerryAlert.init();
        JerryBoxOpener.init();
        MayorDisplay.init();
        WitherShieldOverlay.init();
        AutoDojo.init();
        Mastery.init();
        Discipline.init();
        AutomaticDiscipline.init();
        AutomaticForce.init();
        CleanSkyCommand.init();
        LOGGER.info("CleanSky loaded (milestone 16).");
    }
}
