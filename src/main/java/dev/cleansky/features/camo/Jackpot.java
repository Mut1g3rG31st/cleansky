package dev.cleansky.features.camo;

import dev.cleansky.Config;
import dev.cleansky.features.DropTracker;
import dev.cleansky.features.prices.ItemPrices;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Drop sound and jackpot (user request, <b>not in the original</b>): a sound for rare drops, and for INSANE / RNGesus drops or ones worth
 * enough a screen full of confetti. Prices are only used if they are already loaded; nothing is requested for this. Fades slowly, no strobe.
 */
public final class Jackpot {
    private static final long SHOW_MS = 6000;
    private static final int INSANE = 3;
    private static String title = "";
    private static String text = "";
    private static long shownAt;
    private static int rockets;

    private Jackpot() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            Config c = Config.get();
            if (overlay || !c.dropJackpot && c.dropSound.isEmpty()) {
                return;
            }
            DropTracker.Drop d = DropTracker.parse(message.getString().replaceAll("\u00a7.", "").trim());
            if (d == null) {
                return;
            }
            KillEffects.sound(c.dropSound, 1);
            double worth = ItemPrices.byName(d.item(), message) * d.amount();
            if (c.dropJackpot && (d.tier() == INSANE || d.tier() == INSANE + 1 || worth >= c.dropJackpotMillions * 1_000_000.0)) {
                show(d.title(), d.item() + (worth > 0 ? " \u00a7e" + ItemPrices.coins(worth) : ""));
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (rockets > 0 && System.currentTimeMillis() - shownAt > (4 - rockets) * 700L) {
                rockets--;
                KillEffects.sound("minecraft:entity.firework_rocket.twinkle", 1);
            }
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("cleansky", "jackpot"), (g, delta) -> render(g));
    }

    public static void show(String newTitle, String newText) {
        title = newTitle;
        text = newText;
        shownAt = System.currentTimeMillis();
        rockets = 4;
    }

    private static void render(GuiGraphicsExtractor g) {
        long age = System.currentTimeMillis() - shownAt;
        if (shownAt == 0 || age > SHOW_MS) {
            return;
        }
        float fade = Math.min(1, Math.min(age / 400F, (SHOW_MS - age) / 1000F));
        int w = g.guiWidth();
        int h = g.guiHeight();
        int gold = (int) (fade * 110) << 24 | 0xFFC93C;
        g.fillGradient(0, 0, w, h / 4, gold, 0x00FFC93C);
        g.fillGradient(0, h - h / 4, w, h, 0x00FFC93C, gold);
        for (int i = 0; i < 160; i++) {
            float seed = i * 0.6180339F % 1;
            float fall = age / 1000F * (0.25F + i % 7 * 0.05F) - i % 13 * 0.09F;
            if (fall < 0) {
                continue;
            }
            int x = (int) (seed * w + Mth.sin(age / 300F + i) * 8);
            int y = (int) (fall * h);
            int size = 3 + i % 3;
            g.fill(x, y, x + size, y + 2 + (int) (Math.abs(Mth.sin(age / 200F + i)) * size), (int) (fade * 255) << 24
                    | Mth.hsvToRgb(i * 0.13F % 1, 0.75F, 1) & 0xFFFFFF);
        }
        if (fade < 0.05F) {
            return;
        }
        var font = Minecraft.getInstance().font;
        int white = (int) (fade * 255) << 24 | 0xFFFFFF;
        float scale = 3 + 0.25F * Mth.sin(age / 250F);
        g.pose().pushMatrix();
        g.pose().translate(w / 2F, h / 3F);
        g.pose().scale(scale, scale);
        g.text(font, "\u00a76\u00a7l" + title, -font.width("\u00a7l" + title) / 2, -4, white);
        g.pose().popMatrix();
        g.pose().pushMatrix();
        g.pose().translate(w / 2F, h / 3F + 26);
        g.pose().scale(1.5F, 1.5F);
        g.text(font, text, -font.width(text) / 2, 0, white);
        g.pose().popMatrix();
    }
}
