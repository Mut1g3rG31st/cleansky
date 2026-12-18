package dev.cleansky.gui;

import dev.cleansky.Config;
import dev.cleansky.Settings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Settings screen: category list on the left, that category's settings on the right. Flat, themed look. */
public final class CleanSkyScreen extends Screen {
    private static final int PANEL_W = 360;
    private static final int PANEL_H = 260;
    private static final int ROW_H = 26;
    private static final int SIDEBAR_W = 100;

    private record HoverArea(int x, int y, int w, int h, String text) {}

    private final List<String> categoryNames;
    private final int categoryIndex;
    private final List<HoverArea> hoverAreas = new ArrayList<>();

    public CleanSkyScreen(int categoryIndex) {
        super(Component.literal("CleanSky"));
        this.categoryNames = new ArrayList<>(Settings.categories().keySet());
        this.categoryIndex = Math.max(0, Math.min(categoryIndex, Math.max(0, categoryNames.size() - 1)));
    }

    private int panelLeft() {
        return this.width / 2 - PANEL_W / 2;
    }

    private int panelTop() {
        return this.height / 2 - PANEL_H / 2;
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

        // Sidebar: one themed button per category, highlighted when selected.
        for (int i = 0; i < categoryNames.size(); i++) {
            final int target = i;
            ThemedButton button = ThemedButton.of(left + 10, top + 34 + i * ROW_H, SIDEBAR_W - 20, 22,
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

        // Content: the selected category's settings.
        int cx = left + SIDEBAR_W + 12;
        int cw = PANEL_W - SIDEBAR_W - 24;
        int y = top + 34;
        for (Settings.Setting setting : Settings.categories().get(categoryNames.get(categoryIndex))) {
            if (setting instanceof Settings.Toggle toggle) {
                ThemedButton button = ThemedButton.of(cx, y, cw, 22, toggle.name(), btn -> {
                    toggle.set().accept(!toggle.get().getAsBoolean());
                    Config.save();
                    btn.setToggled(toggle.get().getAsBoolean());
                });
                button.asToggle(toggle.get().getAsBoolean());
                if (toggle.risky()) {
                    button.risky();
                }
                this.addRenderableWidget(button);
                hoverAreas.add(new HoverArea(cx, y, cw, 22, hoverText(toggle)));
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
        this.addRenderableWidget(ThemedButton.of(this.width / 2 - 55, top + PANEL_H - 32, 110, 22,
                "Done", btn -> this.onClose()));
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

        // Panel.
        context.fill(left, top, left + PANEL_W, top + PANEL_H, Theme.PANEL_BG);
        Jooon26Outline.draw(context, left, top, PANEL_W, PANEL_H, Theme.PANEL_BORDER);
        context.fill(left, top, left + PANEL_W, top + 2, Theme.ACCENT);

        // Sidebar / content divider.
        int divider = left + SIDEBAR_W;
        context.fill(divider, top + 28, divider + 1, top + PANEL_H - 36, Theme.SIDEBAR_BG);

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
        context.text(this.font, description, this.width / 2 - this.font.width(description) / 2,
                top + PANEL_H - 48, Theme.TEXT_MUTED);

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
