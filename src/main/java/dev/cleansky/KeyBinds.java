package dev.cleansky;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/** Rebindable keys (Options > Controls > CleanSky). All unbound by default. */
public final class KeyBinds {
    public static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(CleanSkyClient.MOD_ID, "controls"));

    /** Opens the CleanSky screen. Right Shift by default. */
    public static final KeyMapping OPEN_GUI = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".open_gui",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_RIGHT_SHIFT,
            CATEGORY,
            99);

    /** Locks/unlocks the held hotbar slot (Slot lock). Unbound by default. */
    public static final KeyMapping LOCK_SLOT = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".lock_slot",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY,
            150);

    /** Zoom while held (C by default, like OptiFine). */
    public static final KeyMapping ZOOM = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".zoom",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            CATEGORY,
            152);

    /** Slot binds: press over an inventory slot, then a hotbar slot (only in the inventory). Unbound by default. */
    public static final KeyMapping SLOT_BIND = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".slot_bind",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY,
            151);

    /** Over an item in a menu: looks it up in the bazaar or auction house. B by default, does nothing outside menus. */
    public static final KeyMapping PRICE_LOOKUP = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".price_lookup",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            CATEGORY,
            153);

    /** Held over an item in a menu: compares it with what you wear or hold. V by default, does nothing outside menus. */
    public static final KeyMapping COMPARE_ITEM = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".compare_item",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            CATEGORY,
            154);

    /** Toggles the spinning own model (only visible to you). Unbound by default. */
    public static final KeyMapping MODEL_SPIN = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".model_spin",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY,
            155);

    /** Plays the last emote again or stops it (only visible to you). Unbound by default. */
    public static final KeyMapping EMOTE = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".emote",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY,
            156);

    /** Toggles the Jerry Box Opener. J by default, like the reference mod. */
    public static final KeyMapping JERRY_BOX_OPENER = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".jerry_box_opener",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J,
            CATEGORY,
            140);

    /** Toggles the Auto Cake Eater (Year 500 event). Unbound by default, like the reference mod. */
    public static final KeyMapping AUTO_CAKE_EATER = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".auto_cake_eater",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY,
            150);

    /** Toggles/restarts Auto Claim Raffles (Year 500 event). Unbound by default, like the reference mod. */
    public static final KeyMapping AUTO_RAFFLE_CLAIMER = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".auto_raffle_claimer",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY,
            151);

    /** Starts/stops Auto Fishing ("Start Jyn Fisher" in the reference mod). Unbound by default. */
    public static final KeyMapping AUTO_FISHING = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".auto_fishing",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY,
            160);

    /** Starts/stops the Stridersurfer Fishing Macro ("Start Jyn Strider Fisher"). Unbound by default. */
    public static final KeyMapping STRIDERSURFER_MACRO = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".stridersurfer_macro",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY,
            161);

    /** Toggles the Automatic Beach Baller ("Toggle Automatic Beach Baller"). Unbound by default. */
    public static final KeyMapping BEACH_BALLER = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".beach_baller",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY,
            152);

    /** Diana helper: /warp to the suggested point. Unbound by default. */
    public static final KeyMapping DIANA_WARP = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".diana_warp",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY,
            157);

    /** Quick wheel (hold) and dungeon route point. Unbound by default. */
    public static final KeyMapping WHEEL = new KeyMapping("key." + CleanSkyClient.MOD_ID + ".wheel", InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(), CATEGORY, 158);
    public static final KeyMapping ROUTE_POINT = new KeyMapping("key." + CleanSkyClient.MOD_ID + ".route_point", InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(), CATEGORY, 159);

    public static final KeyMapping[] WARDROBE = new KeyMapping[9];

    static {
        for (int i = 0; i < WARDROBE.length; i++) {
            WARDROBE[i] = new KeyMapping(
                    "key." + CleanSkyClient.MOD_ID + ".wardrobe_" + (i + 1),
                    InputConstants.Type.KEYSYM,
                    InputConstants.UNKNOWN.getValue(),
                    CATEGORY,
                    100 + i);
        }
    }

    private KeyBinds() {}

    public static void init() {
        KeyMappingHelper.registerKeyMapping(OPEN_GUI);
        KeyMappingHelper.registerKeyMapping(JERRY_BOX_OPENER);
        KeyMappingHelper.registerKeyMapping(AUTO_CAKE_EATER);
        KeyMappingHelper.registerKeyMapping(AUTO_RAFFLE_CLAIMER);
        KeyMappingHelper.registerKeyMapping(AUTO_FISHING);
        KeyMappingHelper.registerKeyMapping(STRIDERSURFER_MACRO);
        KeyMappingHelper.registerKeyMapping(BEACH_BALLER);
        KeyMappingHelper.registerKeyMapping(LOCK_SLOT);
        KeyMappingHelper.registerKeyMapping(SLOT_BIND);
        KeyMappingHelper.registerKeyMapping(ZOOM);
        KeyMappingHelper.registerKeyMapping(PRICE_LOOKUP);
        KeyMappingHelper.registerKeyMapping(COMPARE_ITEM);
        KeyMappingHelper.registerKeyMapping(MODEL_SPIN);
        KeyMappingHelper.registerKeyMapping(EMOTE);
        KeyMappingHelper.registerKeyMapping(DIANA_WARP);
        KeyMappingHelper.registerKeyMapping(WHEEL);
        KeyMappingHelper.registerKeyMapping(ROUTE_POINT);
        for (KeyMapping mapping : WARDROBE) {
            KeyMappingHelper.registerKeyMapping(mapping);
        }
    }
}
