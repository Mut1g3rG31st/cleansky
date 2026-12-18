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

    /** Toggles the Jerry Box Opener. J by default, like the reference mod. */
    public static final KeyMapping JERRY_BOX_OPENER = new KeyMapping(
            "key." + CleanSkyClient.MOD_ID + ".jerry_box_opener",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J,
            CATEGORY,
            140);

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
        for (KeyMapping mapping : WARDROBE) {
            KeyMappingHelper.registerKeyMapping(mapping);
        }
    }
}
