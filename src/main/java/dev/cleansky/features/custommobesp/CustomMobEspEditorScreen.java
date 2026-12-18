package dev.cleansky.features.custommobesp;

import dev.cleansky.Settings;
import dev.cleansky.gui.CleanSkyScreen;
import dev.cleansky.gui.Jooon26Outline;
import dev.cleansky.gui.Theme;
import dev.cleansky.gui.ThemedButton;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Editor for the Custom Mob ESP list: add a mob name, change an entry's color (#RRGGBB, applied
 * as soon as it is valid), remove entries. Same limits and messages as the reference mod's editor.
 *
 * <p>Simplification: the reference mod's editor (1,250 lines) also has a color picker, an undo for
 * removals and a separate guide screen; here colors are typed as hex and there is no undo.
 */
public final class CustomMobEspEditorScreen extends Screen {
    private static final int ROW_H = 24;

    private EditBox nameField;
    private String status = "";
    private int statusColor = Theme.TEXT_MUTED;
    private int scroll;

    public CustomMobEspEditorScreen() {
        super(Component.literal("Custom Mob ESP"));
    }

    private int panelW() { return Math.min(this.width - 20, 420); }
    private int panelH() { return Math.min(this.height - 20, 320); }
    private int left() { return (this.width - panelW()) / 2; }
    private int top() { return (this.height - panelH()) / 2; }
    private int listTop() { return top() + 66; }
    private int visibleRows() { return Math.max(1, (panelH() - 66 - 36) / ROW_H); }
    private int maxScroll() { return Math.max(0, CustomMobEspStore.snapshot().size() - visibleRows()); }

    @Override
    protected void init() {
        int left = left();
        int top = top();
        int w = panelW();
        String keep = nameField != null ? nameField.getValue() : "";
        nameField = new EditBox(this.font, left + 12, top + 28, w - 24 - 70, 20, Component.literal("Mob name"));
        nameField.setMaxLength(CustomMobEspStore.MAX_NAME_LENGTH + 16);
        nameField.setHint(Component.literal("Mob name, e.g. Zealot"));
        nameField.setValue(keep);
        this.addRenderableWidget(nameField);
        this.addRenderableWidget(ThemedButton.of(left + w - 12 - 64, top + 28, 64, 20, "Add", b -> addEntry()));

        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        List<CustomMobEspStore.Definition> defs = CustomMobEspStore.snapshot();
        int end = Math.min(defs.size(), scroll + visibleRows());
        for (int i = scroll; i < end; i++) {
            final int index = i;
            int y = listTop() + (i - scroll) * ROW_H;
            EditBox color = new EditBox(this.font, left + w - 12 - 64 - 6 - 76, y, 76, 20, Component.literal("Color"));
            color.setMaxLength(7);
            color.setValue(defs.get(i).color());
            color.setResponder(text -> {
                if (CustomMobEspStore.isValidColor(text)) {
                    CustomMobEspStore.updateColor(index, text);
                }
            });
            this.addRenderableWidget(color);
            this.addRenderableWidget(ThemedButton.of(left + w - 12 - 64, y, 64, 20, "Remove", b -> {
                CustomMobEspStore.Definition removed = CustomMobEspStore.removeAt(index);
                if (removed != null) {
                    setStatus("Removed " + removed.name() + ".", Theme.TEXT_MUTED);
                }
                this.rebuildWidgets();
            }));
        }
        this.addRenderableWidget(ThemedButton.of(left + w / 2 - 50, top + panelH() - 28, 100, 20, "Done", b -> this.onClose()));
    }

    private void addEntry() {
        switch (CustomMobEspStore.add(nameField.getValue())) {
            case ADDED -> {
                setStatus("Added " + CustomMobEspStore.normalizeName(nameField.getValue()) + ".", Theme.ACCENT);
                nameField.setValue("");
                scroll = maxScroll();
            }
            case EMPTY -> setStatus("Enter a mob name first.", 0xFFFF5555);
            case TOO_LONG -> setStatus("Names can be at most " + CustomMobEspStore.MAX_NAME_LENGTH + " characters.", 0xFFFF5555);
            case DUPLICATE -> setStatus("That mob is already in the list.", 0xFFFF5555);
            case FULL -> setStatus("The list is full (" + CustomMobEspStore.MAX_ENTRIES + " mobs).", 0xFFFF5555);
        }
        this.rebuildWidgets();
    }

    private void setStatus(String text, int color) {
        status = text;
        statusColor = color;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if ((event.key() == 257 || event.key() == 335) && nameField != null && nameField.isFocused()) { // Enter
            addEntry();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int next = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(scrollY)));
        if (next != scroll) {
            scroll = next;
            this.rebuildWidgets();
        }
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        int left = left();
        int top = top();
        int w = panelW();
        int h = panelH();
        ctx.fill(left, top, left + w, top + h, Theme.PANEL_BG);
        Jooon26Outline.draw(ctx, left, top, w, h, Theme.PANEL_BORDER);
        ctx.text(this.font, "Custom Mob ESP", left + 12, top + 10, Theme.ACCENT);
        String count = CustomMobEspStore.snapshot().size() + " / " + CustomMobEspStore.MAX_ENTRIES;
        ctx.text(this.font, count, left + w - 12 - this.font.width(count), top + 10, Theme.TEXT_MUTED);
        ctx.text(this.font, status, left + 12, top + 52, statusColor);

        List<CustomMobEspStore.Definition> defs = CustomMobEspStore.snapshot();
        if (defs.isEmpty()) {
            ctx.text(this.font, "No mobs yet. Names match if a mob's name contains them.", left + 12, listTop() + 6, Theme.TEXT_MUTED);
        }
        int end = Math.min(defs.size(), scroll + visibleRows());
        int nameW = w - 24 - 64 - 6 - 76 - 6 - 18;
        for (int i = scroll; i < end; i++) {
            int y = listTop() + (i - scroll) * ROW_H;
            int rgb = CustomMobEspStore.rgb(defs.get(i).color());
            ctx.fill(left + 12, y + 4, left + 24, y + 16, 0xFF000000 | rgb);
            String name = defs.get(i).name();
            while (this.font.width(name) > nameW && name.length() > 1) {
                name = name.substring(0, name.length() - 1);
            }
            if (!name.equals(defs.get(i).name())) {
                name = name.substring(0, Math.max(0, name.length() - 1)) + "\u2026";
            }
            ctx.text(this.font, name, left + 30, y + 6, Theme.TEXT);
        }
        if (maxScroll() > 0) {
            String hint = (scroll + 1) + "-" + end + " of " + defs.size() + " (scroll)";
            ctx.text(this.font, hint, left + 12, top + h - 22, Theme.TEXT_MUTED);
        }
        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            List<String> cats = new ArrayList<>(Settings.categories().keySet());
            this.minecraft.gui.setScreen(new CleanSkyScreen(Math.max(0, cats.indexOf("Custom Mob ESP"))));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
