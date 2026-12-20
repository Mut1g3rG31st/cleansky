package dev.cleansky.util;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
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

    /**
     * Draws the tooltip right now, on top of everything drawn so far. Needed in Fabric's {@code afterExtract}:
     * it runs after the screen has already drawn its deferred tooltip, so setComponentTooltipForNextFrame there
     * is lost. Same frame and placement as an inventory tooltip.
     */
    public static void drawNow(GuiGraphicsExtractor g, Font font, List<Component> lines, int mx, int my) {
        if (lines.isEmpty()) {
            return;
        }
        List<ClientTooltipComponent> comps = new ArrayList<>();
        for (Component c : lines) {
            comps.add(ClientTooltipComponent.create(c.getVisualOrderText()));
        }
        g.nextStratum();
        g.tooltip(font, comps, mx, my, DefaultTooltipPositioner.INSTANCE, null);
    }

    /** Left edge of the tooltip box the way DefaultTooltipPositioner places it (right of the mouse, else left). */
    public static int boxLeft(Font font, List<Component> lines, int mx, int screenWidth) {
        int w = 0;
        for (Component c : lines) {
            w = Math.max(w, font.width(c));
        }
        int x = mx + 12;
        return x + w + 4 > screenWidth ? Math.max(mx - 24 - w, 4) : x;
    }
}
