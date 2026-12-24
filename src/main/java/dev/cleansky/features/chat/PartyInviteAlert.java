package dev.cleansky.features.chat;

import dev.cleansky.Config;
import dev.cleansky.util.AlertBanner;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Party invite alert (user request, <b>not in the original</b>): when someone invites you to a party
 * ("[MVP+] Name has invited you to join their party!"), the alert banner shows who it was, with a ping, so
 * the invite isn't lost in a busy chat. Only reads the chat line; doesn't accept anything.
 */
public final class PartyInviteAlert {
    static final Pattern INVITE = Pattern.compile(
            "(?:\\[[^]]+]\\s*)?([A-Za-z0-9_]{1,16}) has invited you to join (?:their|(?:\\[[^]]+]\\s*)?[A-Za-z0-9_]{1,16}'s) party!");

    private PartyInviteAlert() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay || !Config.get().partyInviteAlert) {
                return;
            }
            String name = inviter(message.getString().replaceAll("\u00a7.", ""));
            if (name != null) {
                AlertBanner.show("\u00a7dParty invite", "\u00a7ffrom \u00a7b" + name, 1.5F);
            }
        });
    }

    /** Name of the player who invited you, or null if the line isn't an invite. */
    static String inviter(String text) {
        Matcher m = INVITE.matcher(text);
        return m.find() ? m.group(1) : null;
    }
}
