package dev.cleansky.gui;

import dev.cleansky.Config;
import dev.cleansky.Settings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings screen: category list on the left, that category's settings on the right. Flat, themed look.
 * The panel grows with the window (clamped to a min/max size and always inside the window) and the
 * settings list and the category sidebar scroll row by row with the mouse wheel; only visible rows get widgets.
 */
public final class CleanSkyScreen extends Screen {
    private static final int MIN_W = 360, MAX_W = 560;
    private static final int MIN_H = 220, MAX_H = 420;
    private static final int ROW_H = 26;
    private static final int SIDEBAR_W = 110;
    private static final int CONTENT_TOP = 34;     // offset of the first row from the panel top
    private static final int FOOTER_H = 62;        // description (2 lines) + Done button

    private record HoverArea(int x, int y, int w, int h, String text) {}

    private final List<String> categoryNames;
    private final int categoryIndex;
    private final List<HoverArea> hoverAreas = new ArrayList<>();
    private int scroll;
    /** Sidebar scroll position; static so it survives switching categories (each switch is a new screen). */
    private static int sidebarScroll;

    public CleanSkyScreen(int categoryIndex) {
        super(Component.literal("CleanSky"));
        this.categoryNames = new ArrayList<>(Settings.categories().keySet());
        this.categoryIndex = Math.max(0, Math.min(categoryIndex, Math.max(0, categoryNames.size() - 1)));
    }

    private int panelW() {
        return Math.max(1, Math.min(this.width - 20, Math.max(MIN_W, Math.min(MAX_W, this.width - 80))));
    }

    private int panelH() {
        return Math.max(1, Math.min(this.height - 20, Math.max(MIN_H, Math.min(MAX_H, this.height - 60))));
    }

    private int panelLeft() {
        return this.width / 2 - panelW() / 2;
    }

    private int panelTop() {
        return this.height / 2 - panelH() / 2;
    }

    private int visibleRows() {
        return Math.max(1, (panelH() - CONTENT_TOP - FOOTER_H) / ROW_H);
    }

    private List<Settings.Setting> currentSettings() {
        return categoryNames.isEmpty() ? List.of() : Settings.categories().get(categoryNames.get(categoryIndex));
    }

    private int maxSidebarScroll() {
        return Math.max(0, categoryNames.size() - visibleRows());
    }

    private int maxScroll() {
        return Math.max(0, currentSettings().size() - visibleRows());
    }

    private static String hoverText(Settings.Setting setting) {
        return (setting.risky() ? "\u26a0 UAYOR \u2014 " : "") + setting.description();
    }

    @Override
    protected void init() {
        super.init();
        hoverAreas.clear();
        if (categoryNames.isEmpty()) {
            return;
        }

        int left = panelLeft();
        int top = panelTop();
        int panelW = panelW();
        scroll = Math.max(0, Math.min(scroll, maxScroll()));

        // Sidebar: one themed button per visible category (scrolls like the content), selected one highlighted.
        sidebarScroll = Math.max(0, Math.min(sidebarScroll, maxSidebarScroll()));
        int sidebarEnd = Math.min(categoryNames.size(), sidebarScroll + visibleRows());
        for (int i = sidebarScroll; i < sidebarEnd; i++) {
            final int target = i;
            ThemedButton button = ThemedButton.of(left + 10, top + CONTENT_TOP + (i - sidebarScroll) * ROW_H, SIDEBAR_W - 20, 22,
                    categoryNames.get(i), btn -> {
                        if (target != categoryIndex && this.minecraft != null) {
                            this.minecraft.gui.setScreen(new CleanSkyScreen(target));
                        }
                    });
            if (i == categoryIndex) {
                button.asToggle(true);
            }
            this.addRenderableWidget(button);
        }

        // Content: the visible window of the selected category's settings (scrolled by whole rows).
        int cx = left + SIDEBAR_W + 12;
        int cw = panelW - SIDEBAR_W - 30;           // leaves room for the scrollbar on the right
        int y = top + CONTENT_TOP;
        List<Settings.Setting> settings = currentSettings();
        int end = Math.min(settings.size(), scroll + visibleRows());
        for (Settings.Setting setting : settings.subList(scroll, end)) {
            if (setting instanceof Settings.Toggle toggle) {
                String category = categoryNames.get(categoryIndex);
                boolean locked = Settings.locked(category, toggle);
                ThemedButton button = ThemedButton.of(cx, y, cw, 22, toggle.name(), btn -> {
                    if (Settings.locked(category, toggle)) {
                        return;
                    }
                    boolean wasUiOnly = Settings.uiOnly();
                    toggle.set().accept(!toggle.get().getAsBoolean());
                    Config.save();
                    btn.setToggled(toggle.get().getAsBoolean());
                    if (wasUiOnly != Settings.uiOnly() && this.minecraft != null) {
                        // Rebuild so every other toggle shows its new locked/unlocked state.
                        this.minecraft.gui.setScreen(new CleanSkyScreen(categoryIndex));
                    }
                });
                button.asToggle(toggle.get().getAsBoolean());
                button.active = !locked;
                if (toggle.risky()) {
                    button.risky();
                }
                this.addRenderableWidget(button);
                hoverAreas.add(new HoverArea(cx, y, cw, 22,
                        (locked ? "\u00a7cLocked: \"UI Features Only\" is on (Settings). \u00a7r" : "") + hoverText(toggle)));
            } else if (setting instanceof Settings.IntValue value) {
                ThemedButton label = ThemedButton.of(cx + 26, y, cw - 52, 22, intLabel(value), btn -> {});
                label.active = false;
                if (value.risky()) {
                    label.risky();
                }
                this.addRenderableWidget(label);
                this.addRenderableWidget(ThemedButton.of(cx, y, 22, 22, "-", btn -> {
                    step(value, -1);
                    label.setMessage(Component.literal(intLabel(value)));
                }));
                this.addRenderableWidget(ThemedButton.of(cx + cw - 22, y, 22, 22, "+", btn -> {
                    step(value, 1);
                    label.setMessage(Component.literal(intLabel(value)));
                }));
                hoverAreas.add(new HoverArea(cx, y, cw, 22, hoverText(value)));
            } else if (setting instanceof Settings.Text text) {
                int fieldW = Math.min(90, cw / 2);
                ThemedButton label = ThemedButton.of(cx, y, cw - fieldW - 4, 22, text.name(), btn -> {});
                label.active = false;
                if (text.risky()) {
                    label.risky();
                }
                this.addRenderableWidget(label);
                EditBox field = new EditBox(this.font, cx + cw - fieldW + 1, y + 1, fieldW - 2, 20, Component.literal(text.name()));
                field.setMaxLength(text.maxLength());
                field.setValue(text.get().get());
                field.setResponder(v -> {
                    if (text.valid().test(v)) {
                        text.set().accept(v.trim());
                        Config.save();
                    }
                });
                this.addRenderableWidget(field);
                hoverAreas.add(new HoverArea(cx, y, cw, 22, hoverText(text)));
            } else if (setting instanceof Settings.Action action) {
                ThemedButton button = ThemedButton.of(cx, y, cw, 22, action.name(), btn -> action.run().run());
                if (action.risky()) {
                    button.risky();
                }
                this.addRenderableWidget(button);
                hoverAreas.add(new HoverArea(cx, y, cw, 22, hoverText(action)));
            }
            y += ROW_H;
        }

        // Done button.
        this.addRenderableWidget(ThemedButton.of(this.width / 2 - 55, top + panelH() - 28, 110, 22,
                "Done", btn -> this.onClose()));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0 && mouseX < panelLeft() + SIDEBAR_W) {
            int next = Math.max(0, Math.min(maxSidebarScroll(), sidebarScroll - (int) Math.signum(scrollY)));
            if (next != sidebarScroll) {
                sidebarScroll = next;
                this.rebuildWidgets();
            }
            return true;
        }
        if (scrollY != 0 && maxScroll() > 0 && mouseX >= panelLeft() + SIDEBAR_W) {
            int next = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(scrollY)));
            if (next != scroll) {
                scroll = next;
                this.rebuildWidgets();
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** Word-wraps {@code text} to {@code maxWidth}, at most {@code maxLines} lines (last one ellipsized). */
    private List<String> wrap(String text, int maxWidth, int maxLines) {
        List<String> lines = new ArrayList<>();
        String prefix = text.startsWith("\u00a7") && text.length() >= 2 ? text.substring(0, 2) : "";
        StringBuilder line = new StringBuilder(prefix);
        for (String word : text.substring(prefix.length()).split(" ")) {
            String candidate = line.length() > prefix.length() ? line + " " + word : line + word;
            if (this.font.width(candidate) <= maxWidth || line.length() == prefix.length()) {
                line = new StringBuilder(candidate);
            } else {
                lines.add(line.toString());
                line = new StringBuilder(prefix + word);
            }
        }
        lines.add(line.toString());
        if (lines.size() > maxLines) {
            lines = new ArrayList<>(lines.subList(0, maxLines));
            String last = lines.get(maxLines - 1);
            while (last.length() > prefix.length() && this.font.width(last + "...") > maxWidth) {
                last = last.substring(0, last.length() - 1);
            }
            lines.set(maxLines - 1, last + "...");
        }
        return lines;
    }

    private static String intLabel(Settings.IntValue value) {
        return value.name() + ": " + value.get().getAsInt() + " " + value.unit();
    }

    private static void step(Settings.IntValue value, int direction) {
        int next = value.get().getAsInt() + direction * value.step();
        next = Math.max(value.min(), Math.min(value.max(), next));
        value.set().accept(next);
        Config.save();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, 0x90000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        this.extractBackground(context, mouseX, mouseY, delta);

        int left = panelLeft();
        int top = panelTop();
        int panelW = panelW();
        int panelH = panelH();

        // Panel.
        context.fill(left, top, left + panelW, top + panelH, Theme.PANEL_BG);
        Jooon26Outline.draw(context, left, top, panelW, panelH, Theme.PANEL_BORDER);
        context.fill(left, top, left + panelW, top + 2, Theme.ACCENT);

        // Sidebar / content divider.
        int divider = left + SIDEBAR_W;
        int contentBottom = top + CONTENT_TOP + visibleRows() * ROW_H - 4;
        context.fill(divider, top + 28, divider + 1, contentBottom, Theme.SIDEBAR_BG);

        // Scrollbar (only when the category has more rows than fit).
        int total = currentSettings().size();
        if (total > visibleRows()) {
            int trackX = left + panelW - 12;
            int trackTop = top + CONTENT_TOP;
            int trackH = contentBottom - trackTop;
            int thumbH = Math.max(12, trackH * visibleRows() / total);
            int thumbY = trackTop + (trackH - thumbH) * scroll / maxScroll();
            context.fill(trackX, trackTop, trackX + 4, contentBottom, Theme.SIDEBAR_BG);
            context.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, Theme.ACCENT);
        }

        String title = "\u00a7a\u00a7lCleanSky";
        context.text(this.font, title, left + 12, top + 10, Theme.TEXT);

        String description = "\u00a78Keys: Options > Controls > CleanSky";
        for (HoverArea area : hoverAreas) {
            if (mouseX >= area.x() && mouseX < area.x() + area.w()
                    && mouseY >= area.y() && mouseY < area.y() + area.h()) {
                description = "\u00a77" + area.text();
                break;
            }
        }
        List<String> lines = wrap(description, panelW - 24, 2);
        int lineY = top + panelH - 56 + (lines.size() == 1 ? this.font.lineHeight / 2 + 1 : 0);
        for (String line : lines) {
            context.text(this.font, line, this.width / 2 - this.font.width(line) / 2, lineY, Theme.TEXT_MUTED);
            lineY += this.font.lineHeight + 2;
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(null);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
