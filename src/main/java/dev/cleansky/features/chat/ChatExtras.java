package dev.cleansky.features.chat;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.mixin.ChatComponentAccessor;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Chat extras (user requests, <b>not in the original</b>), all local:
 * <ul>
 *   <li><b>Chat timestamps:</b> "[21:42]" in dark grey before every message.</li>
 *   <li><b>Compact chat:</b> the same message again right after itself replaces the old line and gets "(x2)",
 *       "(x3)" ... (blank lines are never merged).</li>
 *   <li><b>Copy chat:</b> right-click a message in the open chat copies its text (without timestamp/counter) to
 *       the clipboard. The line under the mouse is found the same way Minecraft finds clickable chat links.</li>
 * </ul>
 * Fabric's chat events (and so every CleanSky feature) still see the original message.
 */
public final class ChatExtras {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern DECORATION = Pattern.compile("^\\[\\d\\d:\\d\\d] |(?: \\(x\\d+\\))$");

    private static String lastRaw;
    private static GuiMessage lastMessage;
    private static int count = 1;

    private ChatExtras() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof ChatScreen) {
                ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
                    if (event.button() != 1 || !Config.get().copyChat) {
                        return true;
                    }
                    return !copyAt(event.x(), event.y());
                });
            }
        });
    }

    /** Called (from the chat mixin) with every message before it is added. */
    public static Component decorate(Component message, List<GuiMessage> all, List<GuiMessage.Line> lines) {
        Config cfg = Config.get();
        String raw = message.getString();
        if (cfg.compactChat && !raw.isBlank() && raw.equals(lastRaw) && !all.isEmpty() && all.getFirst() == lastMessage) {
            count++;
            GuiMessage old = all.removeFirst();
            while (!lines.isEmpty() && lines.getFirst().parent() == old) {
                lines.removeFirst();
            }
        } else {
            count = 1;
        }
        lastRaw = raw;
        if (!cfg.chatTimestamps && count == 1) {
            return message;
        }
        Component out = Component.empty();
        if (cfg.chatTimestamps) {
            out = Component.empty().append(Component.literal("[" + LocalTime.now().format(TIME) + "] ").withColor(0x555555));
        }
        out = Component.empty().append(out).append(message);
        if (count > 1) {
            out = Component.empty().append(out).append(Component.literal(" (x" + count + ")").withColor(0xAAAAAA));
        }
        return out;
    }

    /** The message that was just added (for Compact chat). */
    public static void added(GuiMessage message) {
        lastMessage = message;
    }

    /** True = a message was under the mouse and was copied. */
    private static boolean copyAt(double mx, double my) {
        Minecraft mc = Minecraft.getInstance();
        ChatComponent chat = mc.gui.hud.getChat();
        FormattedCharSequence[] hit = new FormattedCharSequence[1];
        ActiveTextCollector finder = new ActiveTextCollector() {
            private Parameters params = new Parameters(new Matrix3x2f());

            @Override
            public Parameters defaultParameters() {
                return params;
            }

            @Override
            public void defaultParameters(Parameters p) {
                params = p;
            }

            @Override
            public void accept(TextAlignment align, int x, int y, Parameters p, FormattedCharSequence text) {
                Vector2f local = new Matrix3x2f(p.pose()).invert().transformPosition((float) mx, (float) my, new Vector2f());
                if (local.y >= y && local.y < y + mc.font.lineHeight && local.x >= x - 4
                        && local.x < x + Math.max(mc.font.width(text), 20) + 4) {
                    hit[0] = text;
                }
            }

            @Override
            public void acceptScrolling(Component c, int a, int b, int d, int e, int f, Parameters p) {}
        };
        chat.captureClickableText(finder, mc.getWindow().getGuiScaledHeight(), mc.gui.hud.getGuiTicks(),
                ChatComponent.DisplayMode.FOREGROUND);
        if (hit[0] == null) {
            return false;
        }
        for (GuiMessage.Line line : ((ChatComponentAccessor) chat).cleanSky$lines()) {
            if (line.content() == hit[0]) {
                String text = DECORATION.matcher(line.parent().content().getString()).replaceAll("");
                text = DECORATION.matcher(text).replaceAll("");
                mc.keyboardHandler.setClipboard(text);
                Chat.info("\u00a77Copied: \u00a7f" + (text.length() > 60 ? text.substring(0, 60) + "..." : text));
                return true;
            }
        }
        return false;
    }
}
