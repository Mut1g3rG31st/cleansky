package dev.cleansky.features.jerry;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jerry Alert: when the chat says a Green/Blue/Purple/Golden Jerry appeared, plays a ping and shows
 * "JERRY! <type>" above the hotbar. Same chat pattern and same sound (note block pling, pitch 2.0)
 * as the reference mod's JerryAlert. Note: the reference mod tries to show this as a screen title, but
 * its title helper does nothing in 26.2, so in practice only the sound played there; this version
 * shows the text in the action bar instead.
 */
public final class JerryAlert {
    private static final Pattern JERRY = Pattern.compile(
            "\u263a\\s*(?:You found a|Some|A wild|A|There is a|You located a hidden)\\s+(\\w+)\\s+Jerry!?");
    private static final Pattern COLOR = Pattern.compile("\u00a7[0-9a-fk-or]");

    private JerryAlert() {}

    public static void init() {
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> handle(message.getString()));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                handle(message.getString());
            }
        });
    }

    private static void handle(String raw) {
        if (!Config.get().jerryAlertEnabled) {
            return;
        }
        Matcher m = JERRY.matcher(COLOR.matcher(raw).replaceAll(""));
        if (!m.find()) {
            return;
        }
        String color;
        switch (m.group(1).trim().toLowerCase(Locale.ROOT)) {
            case "green" -> color = "\u00a7aGreen Jerry";
            case "blue" -> color = "\u00a79Blue Jerry";
            case "purple" -> color = "\u00a75Purple Jerry";
            case "golden" -> color = "\u00a76Golden Jerry";
            default -> {
                return;
            }
        }
        Minecraft mc = Minecraft.getInstance();
        if (Config.get().jerryAlertSoundEnabled) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 2.0F));
        }
        if (mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("\u00a7a\u00a7lJERRY! " + color));
        }
    }
}
