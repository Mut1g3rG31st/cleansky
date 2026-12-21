package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Drop tracker (user request, <b>not in the original</b>): counts the rare-drop chat lines of this session
 * ("RARE DROP!", "VERY RARE DROP!", "CRAZY RARE DROP!", "INSANE DROP!", "PRAY TO RNGESUS DROP!",
 * "PET DROP!") per item, and shows them in a movable HUD. No prices (CleanSky has no network access for
 * that). Reset with /cs drops reset; resets on game start. Message format checked against the SkyHanni and
 * Skyblocker repos (only the texts, no code). Read-only, sends nothing.
 */
public final class DropTracker {
    private static final Pattern DROP = Pattern.compile(
            "^(RARE DROP!|VERY RARE DROP!|CRAZY RARE DROP!|INSANE DROP!|PRAY TO RNGESUS DROP!|PET DROP!)\\s+(.+?)"
                    + "(?:\\s+\\(\\+[\\d,.]+%?[^)]*\\))?$");
    private static final Pattern AMOUNT_PREFIX = Pattern.compile("^(\\d+)x\\s+(.+)$");
    private static final Pattern AMOUNT_SUFFIX = Pattern.compile("^(.+?)\\s+x(\\d+)$");

    /** Item → {count, best tier index}. Tier index into TIERS for the colour. */
    private static final Map<String, int[]> drops = new LinkedHashMap<>();
    private static final String[] TIERS = {"RARE DROP!", "VERY RARE DROP!", "CRAZY RARE DROP!", "INSANE DROP!",
            "PRAY TO RNGESUS DROP!", "PET DROP!"};
    private static final String[] COLOURS = {"\u00a79", "\u00a75", "\u00a7d", "\u00a7c", "\u00a76", "\u00a76"};
    private static long since = System.currentTimeMillis();

    private DropTracker() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && Config.get().dropTracker) {
                onMessage(message.getString().replaceAll("\u00a7.", "").trim());
            }
        });
        MovableHud.register("drop_tracker", "Drop Tracker", (gw, gh) -> new int[] {gw - 154, gh / 2 - 60, 150, 120}, (ctx, delta) -> {
            if (!Config.get().dropTracker || drops.isEmpty()) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int x = ctx.guiWidth() - 154;
            int y = ctx.guiHeight() / 2 - 60;
            long minutes = Math.max(1, (System.currentTimeMillis() - since) / 60_000);
            ctx.text(font, "\u00a76\u00a7lDrops \u00a77(" + minutes + " min)", x, y, 0xFFFFFFFF);
            y += 11;
            List<Map.Entry<String, int[]>> list = new ArrayList<>(drops.entrySet());
            list.sort((a, b) -> b.getValue()[0] - a.getValue()[0]);
            int shown = 0;
            for (Map.Entry<String, int[]> e : list) {
                if (shown++ >= 12) {
                    ctx.text(font, "\u00a78+" + (list.size() - 12) + " more", x, y, 0xFFFFFFFF);
                    break;
                }
                ctx.text(font, "\u00a7f" + e.getValue()[0] + "x " + COLOURS[e.getValue()[1]] + e.getKey(), x, y, 0xFFFFFFFF);
                y += 10;
            }
        });
    }

    static void onMessage(String text) {
        Matcher m = DROP.matcher(text);
        if (!m.matches()) {
            return;
        }
        int tier = java.util.Arrays.asList(TIERS).indexOf(m.group(1));
        String item = m.group(2).trim();
        if (item.startsWith("(") && item.endsWith(")")) {
            item = item.substring(1, item.length() - 1).trim();
        }
        int amount = 1;
        Matcher a = AMOUNT_PREFIX.matcher(item);
        if (a.matches()) {
            amount = Integer.parseInt(a.group(1));
            item = a.group(2);
        } else if ((a = AMOUNT_SUFFIX.matcher(item)).matches()) {
            amount = Integer.parseInt(a.group(2));
            item = a.group(1);
        }
        int[] entry = drops.computeIfAbsent(item, k -> new int[] {0, 0});
        entry[0] += amount;
        entry[1] = Math.max(entry[1], tier);
    }

    public static void reset() {
        drops.clear();
        since = System.currentTimeMillis();
        Chat.info("Drop tracker reset.");
    }

    /** Only for the unit tests. */
    static Map<String, int[]> drops() {
        return drops;
    }
}
