package dev.cleansky.features.chat;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.Extras;
import dev.cleansky.features.camo.KillEffects;
import dev.cleansky.util.AlertBanner;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;

import java.util.List;
import java.util.Locale;

/**
 * Own alarms (user request, <b>not in the original</b>): when a chat line contains your text, show a banner and play your sound.
 * {@code /cs alarm add <text> | <banner>}, {@code /cs alarm remove <number>}, {@code /cs alarm list}. Reads only.
 */
public final class ChatAlarms {
    private static long last;

    private ChatAlarms() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                onChat(message.getString());
            }
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, type, time) -> onChat(message.getString()));
    }

    static void onChat(String raw) {
        if (!Config.get().chatAlarms || System.currentTimeMillis() - last < 500) {
            return;
        }
        String text = raw.replaceAll("\u00a7.", "").toLowerCase(Locale.ROOT);
        for (Extras.Alarm a : Extras.get().alarms) {
            if (text.contains(a.text.toLowerCase(Locale.ROOT))) {
                last = System.currentTimeMillis();
                AlertBanner.show("\u00a7e" + a.banner, "", 1.4F);
                KillEffects.sound(Config.get().alarmSound, 1);
                return;
            }
        }
    }

    public static void add(String input) {
        String[] parts = input.split("\\|", 2);
        Extras.Alarm a = new Extras.Alarm();
        a.text = parts[0].trim();
        a.banner = parts.length > 1 && !parts[1].isBlank() ? parts[1].trim() : a.text;
        if (a.text.length() < 2) {
            Chat.info("\u00a7cThe text is too short. \u00a77/cs alarm add <text in chat> | <banner>");
            return;
        }
        Extras.get().alarms.add(a);
        Extras.changed();
        Chat.info("\u00a7aAlarm added: \u00a7f" + a.text + " \u00a77-> \u00a7e" + a.banner + (Config.get().chatAlarms ? "" : " \u00a77(turn on \"Own alarms\")"));
    }

    public static void remove(int number) {
        List<Extras.Alarm> all = Extras.get().alarms;
        if (number < 1 || number > all.size()) {
            Chat.info("\u00a7cThere is no alarm " + number + ".");
            return;
        }
        Chat.info("\u00a77Removed alarm \u00a7f" + all.remove(number - 1).text);
        Extras.changed();
    }

    public static void list() {
        List<Extras.Alarm> all = Extras.get().alarms;
        Chat.info(all.isEmpty() ? "\u00a77No alarms yet. \u00a7f/cs alarm add <text> | <banner>" : "\u00a77Alarms:");
        for (int i = 0; i < all.size(); i++) {
            Chat.info("\u00a7a" + (i + 1) + ". \u00a7f" + all.get(i).text + " \u00a77-> \u00a7e" + all.get(i).banner);
        }
    }
}
