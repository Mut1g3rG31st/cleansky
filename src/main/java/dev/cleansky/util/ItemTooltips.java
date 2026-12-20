package dev.cleansky.util;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds tooltip lines for a SkyBlock item (name + lore) the way the game does for an inventory item, so the list
 * and the Profile Viewer show the same tooltip as your inventory. Drawing only.
 */
public final class ItemTooltips {
    private ItemTooltips() {}

    /**
     * Tooltip lines exactly as the game builds them for an item with a custom name and lore (name not italic,
     * lore grey and not italic). Drawn with setComponentTooltipForNextFrame = the same frame as an inventory item.
     */
    public static List<Component> lines(Component name, List<Component> lore) {
        List<Component> out = new ArrayList<>();
        out.add(Component.empty().withStyle(s -> s.withItalic(false)).append(name));
        for (Component l : lore) {
            out.add(Component.empty().withStyle(s -> s.withItalic(false).withColor(0xAAAAAA)).append(l));
        }
        return out;
    }

    public static List<Component> linesFromText(String name, List<String> lore) {
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(Component.literal(s));
        }
        return lines(Component.literal(name), l);
    }
}
