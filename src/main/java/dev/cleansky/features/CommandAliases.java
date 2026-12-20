package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;

import java.util.Locale;
import java.util.Map;

/**
 * Command aliases (user request, <b>not in the original</b>): {@code /cs alias add is warp island} makes
 * {@code /is} send {@code /warp island}. Only rewrites the first word of a command you type yourself (Fabric's
 * MODIFY_COMMAND); extra arguments are kept ({@code /is x} → {@code /warp island x}). Nothing is sent on its own.
 */
public final class CommandAliases {
    private CommandAliases() {}

    public static void init() {
        ClientSendMessageEvents.MODIFY_COMMAND.register(command -> {
            Map<String, String> aliases = Config.get().commandAliases;
            if (aliases == null || aliases.isEmpty()) {
                return command;
            }
            int space = command.indexOf(' ');
            String first = (space < 0 ? command : command.substring(0, space)).toLowerCase(Locale.ROOT);
            String target = aliases.get(first);
            if (target == null) {
                return command;
            }
            return target + (space < 0 ? "" : command.substring(space));
        });
    }

    public static void add(String alias, String target) {
        alias = alias.toLowerCase(Locale.ROOT).replaceFirst("^/", "");
        target = target.trim().replaceFirst("^/", "");
        if (alias.equals("cs") || alias.equals("cleansky") || target.isEmpty()) {
            Chat.info("\u00a7cThat alias isn't allowed.");
            return;
        }
        Config.get().commandAliases.put(alias, target);
        Config.save();
        Chat.info("\u00a7a/" + alias + " \u00a77\u2192 \u00a7f/" + target);
    }

    public static void remove(String alias) {
        alias = alias.toLowerCase(Locale.ROOT).replaceFirst("^/", "");
        Chat.info(Config.get().commandAliases.remove(alias) != null ? "\u00a77Alias /" + alias + " removed." : "\u00a7cNo alias /" + alias + ".");
        Config.save();
    }

    public static void list() {
        Map<String, String> a = Config.get().commandAliases;
        if (a.isEmpty()) {
            Chat.info("\u00a77No aliases. \u00a7a/cs alias add <alias> <command>");
            return;
        }
        a.forEach((k, v) -> Chat.info("\u00a7a/" + k + " \u00a77\u2192 \u00a7f/" + v));
    }
}
