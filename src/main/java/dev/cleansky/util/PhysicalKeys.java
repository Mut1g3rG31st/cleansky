package dev.cleansky.util;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Whether a key binding is physically held, also while a screen is open (key mappings don't update there). */
public final class PhysicalKeys {
    private PhysicalKeys() {}

    public static boolean down(KeyMapping mapping) {
        Minecraft mc = Minecraft.getInstance();
        InputConstants.Key key = InputConstants.getKey(mapping.saveString());
        if (key.getValue() < 0) {
            return false;
        }
        long window = mc.getWindow().handle();
        return key.getType() == InputConstants.Type.MOUSE
                ? GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS
                : GLFW.glfwGetKey(window, key.getValue()) == GLFW.GLFW_PRESS;
    }

    public static boolean sneak() {
        return down(Minecraft.getInstance().options.keyShift);
    }
}
