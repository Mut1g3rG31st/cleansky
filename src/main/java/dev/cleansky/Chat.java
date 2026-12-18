package dev.cleansky;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Client-side chat output (never sent to the server). */
public final class Chat {
    private static final String PREFIX = "\u00a7a\u00a7lCS \u00a77\u00bb ";
    private static final String WARN_PREFIX = "\u00a7c\u00a7lCS \u00a77\u00bb ";

    private Chat() {}

    public static void info(String message) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.sendSystemMessage(Component.literal(PREFIX + message));
        }
    }

    public static void warn(String message) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.sendSystemMessage(Component.literal(WARN_PREFIX + message));
        }
    }
}
