package dev.cleansky.features.chat;

import dev.cleansky.Config;
import dev.cleansky.gui.ThemedButton;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.chat.GuiMessage;

import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Chat tabs (user request, <b>not in the original</b>): All / Party / Guild / Private buttons above the chat
 * input. A tab only changes which messages your chat window shows (vanilla's own
 * ChatComponent.setVisibleMessageFilter); nothing is deleted, "All" shows everything again. A tab with new
 * messages you haven't seen gets a dot. Hypixel formats: "Party > ...", "Guild > ..." / "Officer > ...",
 * "From ..." / "To ..."; Party and Guild also take their system lines (invites, joins, leaves). Tabs change by mouse
 * click only; the arrow keys stay with the chat history.
 *
 * <p>"Send in tab channel" (on by default): a normal chat line typed while the Party / Guild / Private tab is
 * open is sent as /pc, /gc or /msg (last private partner, from the latest "From X:"/"To X:" line) instead of to
 * all chat. Commands (starting with "/") are left alone; with no private partner yet it goes to all chat.
 */
public final class ChatTabs {
    public enum Tab {
        ALL("All"), PARTY("Party"), GUILD("Guild"), PRIVATE("Private");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private static final Pattern DECORATION = Pattern.compile("^\\[\\d\\d:\\d\\d] |(?: \\(x\\d+\\))$");
    private static final Pattern PARTY = Pattern.compile("^(?:Party >|Party Finder >|P >) |"
            + "invited you to join (?:their|.+'s) party|has invited .+ to the party|joined the party|left the party|"
            + "has been removed from the party|The party was disbanded|You left the party|You have joined .+'s party|"
            + "Party Members \\(|Party Leader:|Party Moderators:|Party Members:|transferred to|has disbanded the party|"
            + "You are not currently in a party|kicked from the party");
    private static final Pattern GUILD = Pattern.compile("^(?:Guild >|Officer >|G >) |"
            + "invited you to join their guild|joined the guild|left the guild|was kicked from the guild|"
            + "Guild Name:|Guild MOTD|You have joined the guild");
    private static final Pattern PRIVATE = Pattern.compile("^(?:From|To) (?:\\[[^]]+] )?([A-Za-z0-9_]{1,16}): ");

    private static Tab current = Tab.ALL;
    private static String privatePartner;
    private static final boolean[] unread = new boolean[Tab.values().length];

    private ChatTabs() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof ChatScreen) || !Config.get().chatTabs) {
                return;
            }
            ThemedButton[] buttons = new ThemedButton[Tab.values().length];
            int x = 2;
            for (Tab tab : Tab.values()) {
                int width = mc.font.width(tab.label + " \u2022") + 10;
                buttons[tab.ordinal()] = ThemedButton.of(x, h - 28, width, 12, label(tab), btn -> {
                    select(tab);
                    relabel(buttons);
                }).mouseOnly();
                Screens.getWidgets(screen).add(buttons[tab.ordinal()]);
                x += width + 2;
            }
            ScreenEvents.afterTick(screen).register(s -> relabel(buttons));
        });
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> {
            String command = channelCommand(message);
            if (command == null) {
                return true;
            }
            var connection = Minecraft.getInstance().getConnection();
            if (connection == null) {
                return true;
            }
            connection.sendCommand(command);
            return false;
        });
    }

    private static String label(Tab tab) {
        if (tab == current) {
            return "\u00a7a\u00a7n" + tab.label;
        }
        return unread[tab.ordinal()] ? "\u00a7f" + tab.label + " \u00a7e\u2022" : "\u00a77" + tab.label;
    }

    private static void relabel(ThemedButton[] buttons) {
        for (Tab tab : Tab.values()) {
            buttons[tab.ordinal()].setMessage(net.minecraft.network.chat.Component.literal(label(tab)));
        }
    }

    private static void select(Tab tab) {
        current = tab;
        unread[tab.ordinal()] = false;
        apply();
    }

    /** Sets the vanilla filter for the current tab and redraws the chat lines. */
    private static void apply() {
        Tab tab = Config.get().chatTabs ? current : Tab.ALL;
        Predicate<GuiMessage> filter = tab == Tab.ALL ? m -> true : m -> tabOf(m) == tab;
        Minecraft.getInstance().gui.hud.getChat().setVisibleMessageFilter(filter);
    }

    /** Called (from the chat mixin) for every message added; marks other tabs as unread. */
    public static void added(GuiMessage message) {
        if (message == null || !Config.get().chatTabs) {
            return;
        }
        Tab tab = tabOf(message);
        if (tab == Tab.PRIVATE) {
            java.util.regex.Matcher m = PRIVATE.matcher(clean(message.content().getString()));
            if (m.find()) {
                privatePartner = m.group(1);
            }
        }
        if (tab != Tab.ALL && tab != current) {
            unread[tab.ordinal()] = true;
        }
    }

    /** The command a chat line becomes in the current tab ("pc hi"), or null = send it normally. */
    static String channelCommand(String message) {
        Config cfg = Config.get();
        if (!cfg.chatTabs || !cfg.chatTabsSendInChannel || message.isBlank()) {
            return null;
        }
        return switch (current) {
            case PARTY -> "pc " + message;
            case GUILD -> "gc " + message;
            case PRIVATE -> privatePartner == null ? null : "msg " + privatePartner + " " + message;
            case ALL -> null;
        };
    }

    /** Switches back to "All" when the setting is turned off. */
    public static void settingChanged() {
        if (!Config.get().chatTabs) {
            current = Tab.ALL;
        }
        apply();
    }

    static Tab tabOf(GuiMessage message) {
        return tabOf(message.content().getString());
    }

    private static String clean(String raw) {
        String text = DECORATION.matcher(raw.replaceAll("\u00a7.", "").trim()).replaceAll("");
        return DECORATION.matcher(text).replaceAll("").trim();
    }

    static Tab tabOf(String raw) {
        String text = clean(raw);
        if (PRIVATE.matcher(text).find()) {
            return Tab.PRIVATE;
        }
        if (PARTY.matcher(text).find()) {
            return Tab.PARTY;
        }
        if (GUILD.matcher(text).find()) {
            return Tab.GUILD;
        }
        return Tab.ALL;
    }
}
