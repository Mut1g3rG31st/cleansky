package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Auto Conversation: when an NPC dialogue line ("[NPC] ...") or a "Select an option:" message
 * arrives in SkyBlock, collects the clickable commands in it. If there is exactly one (or "pick first
 * option" is on), it runs that command one tick later, as if you had clicked it.
 * Same rules as the reference mod's AutoConversation / AutoConversationRules / MessageGate
 * (the same command is handled at most once per tick).
 *
 * <p>Not ported: the original skips Carnival game offers when its "auto accept Carnival games" is
 * on. CleanSky has no Carnival features yet, so that exception doesn't apply.
 */
public final class AutoConversation {
    private record Pending(String command, long dueTick) {}

    private static final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private static final Set<String> seenThisTick = new HashSet<>();
    private static long seenTick = Long.MIN_VALUE;
    private static long clientTick;

    private AutoConversation() {}

    public static void init() {
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> onMessage(message));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                onMessage(message);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(AutoConversation::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> reset());
    }

    private static boolean enabled() {
        return Config.get().autoConversationEnabled && ScoreboardUtil.inSkyblock();
    }

    static boolean isConversationMessage(String text) {
        String clean = text.trim();
        return clean.startsWith("[NPC]") || clean.startsWith("Select an option:");
    }

    static String commandToRun(List<String> commands, boolean selectFirst) {
        if (commands.isEmpty() || (commands.size() > 1 && !selectFirst)) {
            return null;
        }
        String c = commands.get(0);
        c = c.startsWith("/") ? c.substring(1) : c;
        return c.isBlank() ? null : c;
    }

    private static void onMessage(Component message) {
        if (!enabled() || !isConversationMessage(message.getString())) {
            return;
        }
        String command = commandToRun(collectRunCommands(message, new ArrayList<>()),
                Config.get().autoConversationSelectFirst);
        if (command == null) {
            return;
        }
        if (seenTick != clientTick) {
            seenThisTick.clear();
            seenTick = clientTick;
        }
        if (seenThisTick.add(command)) {
            pending.addLast(new Pending(command, clientTick + 1));
        }
    }

    private static List<String> collectRunCommands(Component component, List<String> out) {
        if (component.getStyle().getClickEvent() instanceof ClickEvent.RunCommand run) {
            out.add(run.command());
        }
        for (Component sibling : component.getSiblings()) {
            collectRunCommands(sibling, out);
        }
        return out;
    }

    private static void tick(Minecraft mc) {
        clientTick++;
        if (!enabled()) {
            pending.clear();
            return;
        }
        while (!pending.isEmpty() && pending.peekFirst().dueTick() <= clientTick) {
            Pending p = pending.pollFirst();
            if (mc.getConnection() != null) {
                mc.getConnection().sendCommand(p.command());
            }
        }
    }

    private static void reset() {
        pending.clear();
        seenThisTick.clear();
        seenTick = Long.MIN_VALUE;
        clientTick = 0;
    }
}
