package dev.cleansky.util;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.ArrayList;
import java.util.List;

/**
 * Gives a display-only stack SkyBlock's name and lore, so the game draws its normal item tooltip (same frame and
 * look as an item in your inventory). Vanilla extras that SkyBlock hides (attack damage, dye colour, enchantments)
 * are hidden here too. Nothing is sent anywhere; the stack only exists for drawing.
 */
public final class ItemTooltips {
    private ItemTooltips() {}

    public static ItemStack withTooltip(ItemStack base, Component name, List<String> lore) {
        List<Component> lines = new ArrayList<>();
        for (String l : lore) {
            lines.add(Component.literal(l));
        }
        return withLines(base, name, lines);
    }

    public static ItemStack withLines(ItemStack base, Component name, List<Component> lore) {
        ItemStack st = base.copy();
        st.set(DataComponents.CUSTOM_NAME, Component.empty().withStyle(s -> s.withItalic(false)).append(name));
        List<Component> lines = new ArrayList<>();
        for (Component l : lore) {
            lines.add(Component.empty().withStyle(s -> s.withItalic(false).withColor(0xAAAAAA)).append(l));
        }
        st.set(DataComponents.LORE, new ItemLore(lines));
        TooltipDisplay hide = TooltipDisplay.DEFAULT
                .withHidden(DataComponents.ATTRIBUTE_MODIFIERS, true)
                .withHidden(DataComponents.DYED_COLOR, true)
                .withHidden(DataComponents.ENCHANTMENTS, true)
                .withHidden(DataComponents.UNBREAKABLE, true)
                .withHidden(DataComponents.TRIM, true);
        st.set(DataComponents.TOOLTIP_DISPLAY, hide);
        return st;
    }
}
