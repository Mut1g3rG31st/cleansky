package dev.cleansky.features.carnival;

import dev.cleansky.Config;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Set;

/**
 * Automatically Accept Carnival Games (port of the reference mod's AutoCarnivalGames): clicks the
 * "[Sure thing, partner!]" / "[Aye sure do!]" / "[You guessed it!]" chat option that starts one of the
 * three Carnival mini-games, by running the option's own command (the same thing a click does).
 * The same command is handled at most once per 20 ticks (the original's message gate).
 */
public final class AutoCarnivalGames {
    private static final Set<String> ACCEPTED = Set.of("[Sure thing, partner!]", "[Aye sure do!]", "[You guessed it!]");
    private static long clientTick;
    private static String lastCommand;
    private static long lastCommandTick = Long.MIN_VALUE;
    private static String pending;

    private AutoCarnivalGames() {}

    public static void init() {
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> onMessage(message));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                onMessage(message);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            clientTick++;
            if (pending != null && mc.getConnection() != null && Config.get().autoAcceptCarnivalGames) {
                mc.getConnection().sendCommand(pending);
            }
            pending = null;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> {
            pending = null;
            lastCommand = null;
            clientTick = 0;
        });
    }

    private static boolean accepted(String label) {
        String clean = CarnivalRules.clean(label);
        for (String a : ACCEPTED) {
            if (clean.contains(a)) {
                return true;
            }
        }
        return false;
    }

    private static void onMessage(Component message) {
        if (!Config.get().autoAcceptCarnivalGames || !ScoreboardUtil.inSkyblock() || !accepted(message.getString())) {
            return;
        }
        String command = null;
        for (Component c : collect(message, new java.util.ArrayList<>())) {
            if (accepted(c.getString()) && c.getStyle().getClickEvent() instanceof ClickEvent.RunCommand run) {
                String cmd = run.command().startsWith("/") ? run.command().substring(1) : run.command();
                if (!cmd.isBlank()) {
                    command = cmd;
                    break;
                }
            }
        }
        if (command == null || (command.equals(lastCommand) && clientTick - lastCommandTick < 20)) {
            return;
        }
        lastCommand = command;
        lastCommandTick = clientTick;
        pending = command;
    }

    private static List<Component> collect(Component c, List<Component> out) {
        if (c.getStyle().getClickEvent() instanceof ClickEvent.RunCommand) {
            out.add(c);
        }
        for (Component s : c.getSiblings()) {
            collect(s, out);
        }
        return out;
    }
}
