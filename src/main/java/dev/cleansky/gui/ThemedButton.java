package dev.cleansky.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Flat, rounded-look button for the CleanSky GUI (no vanilla grey/blue 9-slice texture).
 * Colors come from {@link Theme} so every button in the mod looks the same.
 */
public class ThemedButton extends AbstractButton {
    protected final Consumer<ThemedButton> onPress;
    /** Null for a plain button; non-null draws a green/red ON-OFF pill on the right edge. */
    protected Boolean toggledOn;
    /** Shows a small "!" badge top-left. The actual "UAYOR" text is shown by the screen's hover area. */
    protected boolean risky;

    public ThemedButton(int x, int y, int width, int height, Component message, Consumer<ThemedButton> onPress) {
        super(x, y, width, height, message);
        this.onPress = onPress;
    }

    public static ThemedButton of(int x, int y, int width, int height, String message, Consumer<ThemedButton> onPress) {
        return new ThemedButton(x, y, width, height, Component.literal(message), onPress);
    }

    /** Shows a small ON/OFF pill on the right side and tints the whole button accordingly. */
    public ThemedButton asToggle(boolean on) {
        this.toggledOn = on;
        return this;
    }

    public void setToggled(boolean on) {
        this.toggledOn = on;
    }

    /** Marks this button as automating something beyond a 1:1 keypress-to-click substitute. */
    public ThemedButton risky() {
        this.risky = true;
        return this;
    }

    private boolean noFocus;

    /** Mouse only: arrow keys, Tab and Enter never reach this button and a click leaves the focus where it was. */
    public ThemedButton mouseOnly() {
        this.noFocus = true;
        return this;
    }

    @Override
    public net.minecraft.client.gui.ComponentPath nextFocusPath(net.minecraft.client.gui.navigation.FocusNavigationEvent event) {
        return noFocus ? null : super.nextFocusPath(event);
    }

    @Override
    public boolean shouldTakeFocusAfterInteraction() {
        return !noFocus && super.shouldTakeFocusAfterInteraction();
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        onPress.accept(this);
    }

    @Override
    public void extractContents(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        int x = this.getX();
        int y = this.getY();
        int w = this.getWidth();
        int h = this.getHeight();

        boolean hovered = this.isHoveredOrFocused() && this.active;
        int fill = Theme.buttonFill(this.active, hovered, toggledOn);
        int border = Theme.buttonBorder(this.active, hovered, toggledOn);

        context.fill(x, y, x + w, y + h, fill);
        Jooon26Outline.draw(context, x, y, w, h, border);

        int textColor = this.active ? Theme.TEXT : Theme.TEXT_DISABLED;
        int textX = x + 8;
        if (toggledOn != null) {
            // Reserve space on the right for the ON/OFF pill.
            int pillW = 30;
            int pillX = x + w - pillW - 4;
            int pillY = y + h / 2 - 5;
            int pillColor = toggledOn ? Theme.TOGGLE_ON : Theme.TOGGLE_OFF;
            context.fill(pillX, pillY, pillX + pillW, pillY + 10, pillColor);
            String pillText = toggledOn ? "ON" : "OFF";
            int tw = font().width(pillText);
            context.text(font(), pillText, pillX + pillW / 2 - tw / 2, pillY + 1, Theme.TEXT);

            String label = this.getMessage().getString();
            int maxTextW = pillX - textX - 6;
            label = trimToWidth(label, maxTextW);
            context.text(font(), label, textX, y + (h - font().lineHeight) / 2, textColor);
        } else {
            String label = trimToWidth(this.getMessage().getString(), w - 12);
            if (font().width(label) <= w - 12 && w > 40) {
                context.text(font(), label, textX, y + (h - font().lineHeight) / 2, textColor);
            } else {
                int tw = font().width(label);
                context.text(font(), label, x + (w - tw) / 2, y + (h - font().lineHeight) / 2, textColor);
            }
        }

        if (risky) {
            int badge = 9;
            context.fill(x - 3, y - 3, x - 3 + badge, y - 3 + badge, 0xFFB03030);
            Jooon26Outline.draw(context, x - 3, y - 3, badge, badge, 0xFFFFFFFF);
            context.text(font(), "!", x - 3 + badge / 2 - 1, y - 3 + 1, Theme.TEXT);
        }
    }

    private String trimToWidth(String text, int maxWidth) {
        if (font().width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        StringBuilder sb = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (font().width(sb.toString() + c + ellipsis) > maxWidth) {
                break;
            }
            sb.append(c);
        }
        return sb + ellipsis;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
