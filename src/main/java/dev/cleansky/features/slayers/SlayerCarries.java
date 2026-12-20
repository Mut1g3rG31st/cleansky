package dev.cleansky.features.slayers;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.AlertBanner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Carry customer list (user request, <b>not in the original</b>): {@code /cs carry add <player> <n>} for each
 * customer, {@code remove <player>}, {@code list}, {@code clear}. When a boss spawned by a customer dies
 * (owner from its "Spawned by" name tag, see {@link SlayerFocus}), that customer has one boss less; at 0 a
 * "carry done" alert. Saved in the config. Customers stay visible with Hide other players.
 */
public final class SlayerCarries {
    private SlayerCarries() {}

    public static void init() {
        MovableHud.register("slayer_carries", "Carries", (gw, gh) -> new int[] {4, 275, 130, 40},
                (ctx, delta) -> render(ctx));
    }

    private static Map<String, Integer> carries() {
        Config cfg = Config.get();
        if (cfg.slayerCarries == null) {
            cfg.slayerCarries = new LinkedHashMap<>();
        }
        return cfg.slayerCarries;
    }

    /** The stored spelling of a customer name, or null. */
    private static String key(String player) {
        if (player == null) {
            return null;
        }
        for (String k : carries().keySet()) {
            if (k.equalsIgnoreCase(player)) {
                return k;
            }
        }
        return null;
    }

    public static boolean isCustomer(String player) {
        return key(player) != null;
    }

    public static List<String> customers() {
        return new ArrayList<>(carries().keySet());
    }

    public static void add(String player, int n) {
        String k = key(player);
        int now = (k == null ? 0 : carries().remove(k)) + n;
        carries().put(k == null ? player : k, now);
        Config.save();
        Chat.info("\u00a7aCarry: \u00a7f" + (k == null ? player : k) + "\u00a7a has \u00a7f" + now + "\u00a7a bosses to go.");
    }

    public static void remove(String player) {
        String k = key(player);
        if (k == null) {
            Chat.info("\u00a77" + player + " is not on the carry list.");
            return;
        }
        carries().remove(k);
        Config.save();
        Chat.info("\u00a77Removed " + k + " from the carry list.");
    }

    public static void clear() {
        carries().clear();
        Config.save();
        Chat.info("\u00a77Carry list cleared.");
    }

    public static void list() {
        if (carries().isEmpty()) {
            Chat.info("\u00a77No carries. \u00a7a/cs carry add <player> <bosses>");
            return;
        }
        for (Map.Entry<String, Integer> e : carries().entrySet()) {
            Chat.info("\u00a7f " + e.getKey() + "\u00a77: \u00a7f" + e.getValue() + "\u00a77 left");
        }
    }

    /** A boss spawned by {@code owner} died. */
    static void bossDied(String owner) {
        String k = key(owner);
        if (k == null) {
            return;
        }
        int left = carries().get(k) - 1;
        if (left <= 0) {
            carries().remove(k);
            Chat.info("\u00a76\u00a7lCarry for " + k + " done!");
            AlertBanner.show("\u00a76Carry done!", "\u00a7f" + k, 1.5F);
        } else {
            carries().put(k, left);
            Chat.info("\u00a7aCarry: \u00a7f" + k + "\u00a7a " + left + " bosses left.");
        }
        Config.save();
    }

    private static void render(GuiGraphicsExtractor ctx) {
        if (!Config.get().slayerCarryHud || carries().isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        List<String> lines = new ArrayList<>();
        lines.add("\u00a76Carries");
        for (Map.Entry<String, Integer> e : carries().entrySet()) {
            lines.add("\u00a7f" + e.getKey() + "\u00a77: \u00a7e" + e.getValue() + " \u00a77left");
        }
        int w = 0;
        for (String l : lines) {
            w = Math.max(w, font.width(l));
        }
        w += 8;
        int h = lines.size() * (font.lineHeight + 1) + 5;
        ctx.fill(4, 275, 4 + w, 275 + h, 0xA0000000);
        int y = 278;
        for (String l : lines) {
            ctx.text(font, l, 8, y, 0xFFFFFFFF);
            y += font.lineHeight + 1;
        }
    }
}
