package dev.cleansky.features;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Implosion damage display (user request, <b>not in the original</b>): hides Hypixel's chat line
 * "Your Implosion hit 3 enemies for 1,234,567.8 damage." and shows it under the crosshair instead
 * ("Implosion 1.23M (3)"), fading out after 2 seconds. Several casts within that time add up to a combo
 * line. Purely visual: the message is only kept out of your own chat.
 */
public final class ImplosionDisplay {
    private static final Pattern IMPLOSION = Pattern.compile(
            "^Your Implosion hit (\\d+) enem(?:y|ies) for ([\\d,.]+) damage\\.?$");
    private static final long SHOW_MS = 2_000L;
    private static final long FADE_MS = 500L;

    private static double lastDamage;
    private static int lastHits;
    private static double comboDamage;
    private static int comboCasts;
    private static long lastAt;

    private ImplosionDisplay() {}

    public static void init() {
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (overlay || !Config.get().implosionDisplay) {
                return true;
            }
            Matcher m = IMPLOSION.matcher(message.getString().replaceAll("\u00a7.", "").trim());
            if (!m.matches()) {
                return true;
            }
            onImplosion(Integer.parseInt(m.group(1)), parse(m.group(2)));
            return false; // keep it out of the chat
        });
        dev.cleansky.gui.MovableHud.register("implosion", "Implosion damage", (gw, gh) -> new int[] {gw / 2 - 50, gh / 2 + 10, 100, 20}, ImplosionDisplay::render);
    }

    private static void onImplosion(int hits, double damage) {
        long now = System.currentTimeMillis();
        if (now - lastAt > SHOW_MS) {
            comboDamage = 0;
            comboCasts = 0;
        }
        lastDamage = damage;
        lastHits = hits;
        comboDamage += damage;
        comboCasts++;
        lastAt = now;
    }

    private static double parse(String s) {
        try {
            return Double.parseDouble(s.replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker delta) {
        if (!Config.get().implosionDisplay || lastAt == 0) {
            return;
        }
        long age = System.currentTimeMillis() - lastAt;
        if (age > SHOW_MS + FADE_MS) {
            return;
        }
        int alpha = age <= SHOW_MS ? 255 : (int) (255 * (1 - (age - SHOW_MS) / (double) FADE_MS));
        if (alpha < 8) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        String main = "\u00a75Implosion \u00a7d" + short_(lastDamage) + " \u00a77(" + lastHits + ")";
        int color = (alpha << 24) | 0xFFFFFF;
        int y = ctx.guiHeight() / 2 + 10;
        ctx.text(font, main, ctx.guiWidth() / 2 - font.width(main) / 2, y, color);
        if (comboCasts > 1) {
            String combo = "\u00a78x" + comboCasts + " \u00a77" + short_(comboDamage);
            ctx.text(font, combo, ctx.guiWidth() / 2 - font.width(combo) / 2, y + font.lineHeight + 1, color);
        }
    }

    private static String short_(double v) {
        if (v >= 1e9) {
            return String.format(Locale.ROOT, "%.2fB", v / 1e9);
        }
        if (v >= 1e6) {
            return String.format(Locale.ROOT, "%.2fM", v / 1e6);
        }
        if (v >= 1e3) {
            return String.format(Locale.ROOT, "%.1fk", v / 1e3);
        }
        return String.format(Locale.ROOT, "%.0f", v);
    }
}
