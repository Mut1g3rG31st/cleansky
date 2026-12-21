package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.util.TabList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spirit Leap overlay (user request, <b>not in the original</b>): in the Spirit Leap / Infinileap menu, each
 * player head gets the colour of that player's dungeon class (from the tab list, e.g. "(Mage XL)") and the
 * class letter: Healer pink, Mage aqua, Berserk red, Archer gold, Tank green; dead players grey. Drawn by
 * {@code mixin/AbstractContainerScreenMixin}; clicking stays your own.
 */
public final class LeapOverlay {
    private static final Pattern PLAYER = Pattern.compile(
            "^\\[\\d+]\\s+(?:\\[[^]]+]\\s+)?([A-Za-z0-9_]{1,16})\\b.*\\((Healer|Mage|Berserk|Archer|Tank|DEAD|EMPTY)");
    private static Map<String, String> classes = Map.of();
    private static long readAt;

    private LeapOverlay() {}

    private static boolean leapMenu(Screen screen) {
        if (!Config.get().leapOverlay || screen == null) {
            return false;
        }
        String title = screen.getTitle().getString();
        return title.contains("Spirit Leap") || title.contains("Infinileap");
    }

    private static String classOf(ItemStack stack) {
        if (!stack.is(Items.PLAYER_HEAD)) {
            return null;
        }
        String name = stack.getHoverName().getString().replaceAll("\u00a7.", "").trim().toLowerCase();
        return classes().get(name);
    }

    /** Lower-case player name -> dungeon class ("Healer", ..., "DEAD") from the tab list, cached 500 ms. */
    public static Map<String, String> classes() {
        long now = System.currentTimeMillis();
        if (now - readAt > 500) {
            readAt = now;
            Map<String, String> map = new HashMap<>();
            for (String line : TabList.lines()) {
                Matcher m = PLAYER.matcher(line);
                if (m.find()) {
                    map.put(m.group(1).toLowerCase(), m.group(2));
                }
            }
            classes = map;
        }
        return classes;
    }

    /** RGB colour of a dungeon class, grey for dead/unknown. */
    public static int classColor(String c) {
        return switch (c) {
            case "Healer" -> 0xFF55FF;
            case "Mage" -> 0x55FFFF;
            case "Berserk" -> 0xFF5555;
            case "Archer" -> 0xFFAA00;
            case "Tank" -> 0x55FF55;
            default -> 0x555555;
        };
    }

    /** Background colour (RGB) for a slot in the leap menu, or -1. */
    public static int slotColor(Screen screen, ItemStack stack) {
        if (!leapMenu(screen)) {
            return -1;
        }
        String c = classOf(stack);
        if (c == null) {
            return -1;
        }
        return classColor(c);
    }

    /** Class letter for a slot in the leap menu, or null. */
    public static String slotLabel(Screen screen, ItemStack stack) {
        if (!leapMenu(screen)) {
            return null;
        }
        String c = classOf(stack);
        return c == null ? null : c.equals("DEAD") || c.equals("EMPTY") ? "\u00a77\u2620" : "\u00a7l" + c.charAt(0);
    }
}
