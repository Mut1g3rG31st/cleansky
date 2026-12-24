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
 * Settings screen in two levels: the home page shows one tile per group (General, Chat, Visuals, Inventory,
 * Dungeons, Combat, Islands); a group opens with its categories on the left ("« Back" or a click on the "CleanSky" title returns home) and the selected
 * category's settings on the right. Flat, themed look.
 * The panel grows with the window (clamped to a min/max size and always inside the window) and the
 * settings list and the category sidebar scroll row by row with the mouse wheel; only visible rows get widgets.
 * The search field (top right, like SkyHanni's config search) lists matching settings from every category
 * (name or description); the category is shown in the description line.
 */
public final class CleanSkyScreen extends Screen {
    private static final int MIN_W = 360, MAX_W = 560;
    private static final int MIN_H = 220, MAX_H = 420;
    private static final int ROW_H = 26;
    private static final int SIDEBAR_W = 110;
    private static final int CONTENT_TOP = 34;     // offset of the first row from the panel top
    private static final int FOOTER_H = 62;        // description (2 lines) + Done button

    private record HoverArea(int x, int y, int w, int h, String text) {}

    private record Row(String category, Settings.Setting setting) {}

    /** Search text; static so it survives the rebuilds while typing. */
    private static String query = "";
    private boolean needsRebuild;
    private EditBox searchBox;

    /** Group name -> its categories (in this order). Categories not listed land in "Other". */
    private static final java.util.LinkedHashMap<String, List<String>> GROUPS = new java.util.LinkedHashMap<>();

    static {
        GROUPS.put("General", List.of("General", "Settings", "Profiles", "Timers", "Auto Walk", "Skyblock Pack"));
        GROUPS.put("Chat", List.of("Chat", "Chat Filter"));
        GROUPS.put("Visuals", List.of("Particles", "Held Item", "Players", "Block Highlight", "Custom Mob ESP"));
        GROUPS.put("Skins & Camo", List.of("Player Model", "Emotes", "Model Swap", "Kill Effects", "Trails & Aura"));
        GROUPS.put("Inventory", List.of("Inventory", "Menus", "Bazaar"));
        GROUPS.put("Dungeons", List.of("Dungeons", "Dungeon Map", "Terminals", "Puzzles"));
        GROUPS.put("Combat", List.of("Slayer", "Healing"));
        GROUPS.put("Islands", List.of("Crimson Isle", "Rift", "Jerry", "Dojo", "Carnival", "Events", "Fishing"));
    }

    private record Tile(int x, int y, int w, int h, String group, String sub) {}

    private final List<String> categoryNames;
    /** Selected category, or -1 for the home page with the group tiles. */
    private final int categoryIndex;
    private final List<Tile> tiles = new ArrayList<>();
    private final List<HoverArea> hoverAreas = new ArrayList<>();
    private int scroll;
    /** Sidebar scroll position; static so it survives switching categories (each switch is a new screen). */
    private static int sidebarScroll;

    public CleanSkyScreen(int categoryIndex) {
        super(Component.literal("CleanSky"));
        this.categoryNames = new ArrayList<>(Settings.categories().keySet());
        this.categoryIndex = categoryIndex < 0 ? -1 : Math.max(0, Math.min(categoryIndex, Math.max(0, categoryNames.size() - 1)));
    }

    /** The home page with one tile per group. */
    public static CleanSkyScreen home() {
        return new CleanSkyScreen(-1);
    }

    private boolean isHome() {
        return categoryIndex < 0 || categoryNames.isEmpty();
    }

    /** Groups with the categories that really exist (in registration order); leftovers go to "Other". */
    private List<java.util.Map.Entry<String, List<String>>> groups() {
        List<java.util.Map.Entry<String, List<String>>> out = new ArrayList<>();
        java.util.Set<String> used = new java.util.HashSet<>();
        for (var g : GROUPS.entrySet()) {
            List<String> cats = new ArrayList<>();
            for (String c : g.getValue()) {
                if (categoryNames.contains(c)) {
                    cats.add(c);
                    used.add(c);
                }
            }
            if (!cats.isEmpty()) {
                out.add(java.util.Map.entry(g.getKey(), cats));
            }
        }
        List<String> rest = new ArrayList<>();
        for (String c : categoryNames) {
            if (!used.contains(c)) {
                rest.add(c);
            }
        }
        if (!rest.isEmpty()) {
            out.add(java.util.Map.entry("Other", rest));
        }
        return out;
    }

    private String groupOf(String category) {
        for (var g : groups()) {
            if (g.getValue().contains(category)) {
                return g.getKey();
            }
        }
        return "Other";
    }

    /** The categories in the sidebar: those of the selected category's group. */
    private List<String> sidebarCategories() {
        if (isHome()) {
            return List.of();
        }
        String group = groupOf(categoryNames.get(categoryIndex));
        for (var g : groups()) {
            if (g.getKey().equals(group)) {
                return g.getValue();
            }
        }
        return List.of();
    }

    private int sidebarW() {
        return isHome() ? 0 : SIDEBAR_W;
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

    private boolean searching() {
        return !query.isBlank();
    }

    /** The rows on the right: the selected category, or every match of the search. */
    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        if (categoryNames.isEmpty()) {
            return out;
        }
        if (!searching()) {
            if (isHome()) {
                return out;
            }
            String cat = categoryNames.get(categoryIndex);
            for (Settings.Setting s : Settings.categories().get(cat)) {
                out.add(new Row(cat, s));
            }
            return out;
        }
        String q = query.trim().toLowerCase(java.util.Locale.ROOT);
        for (var e : Settings.categories().entrySet()) {
            for (Settings.Setting s : e.getValue()) {
                if (s.name().toLowerCase(java.util.Locale.ROOT).contains(q)
                        || s.description().toLowerCase(java.util.Locale.ROOT).contains(q)
                        || e.getKey().toLowerCase(java.util.Locale.ROOT).contains(q)) {
                    out.add(new Row(e.getKey(), s));
                }
            }
        }
        return out;
    }

    private int maxSidebarScroll() {
        return Math.max(0, sidebarCategories().size() + 1 - visibleRows());
    }

    private int maxScroll() {
        return Math.max(0, rows().size() - visibleRows());
    }

    private static String hoverText(Settings.Setting setting) {
        return (setting.risky() ? "\u26a0 UAYOR \u2014 " : "") + setting.description();
    }

    @Override
    protected void init() {
        super.init();
        hoverAreas.clear();
        tiles.clear();

        int left = panelLeft();
        int top = panelTop();
        int panelW = panelW();
        scroll = Math.max(0, Math.min(scroll, maxScroll()));

        // Sidebar (inside a group only, never on the home page): "« Back", then the group's categories.
        List<String> side = sidebarCategories();
        sidebarScroll = Math.max(0, Math.min(sidebarScroll, maxSidebarScroll()));
        int sidebarEnd = side.isEmpty() ? 0 : Math.min(side.size() + 1, sidebarScroll + visibleRows());
        for (int i = sidebarScroll; i < sidebarEnd; i++) {
            int by = top + CONTENT_TOP + (i - sidebarScroll) * ROW_H;
            if (i == 0) {
                this.addRenderableWidget(ThemedButton.of(left + 10, by, SIDEBAR_W - 20, 22, "\u00ab Back", btn -> goHome()));
                continue;
            }
            final int target = categoryNames.indexOf(side.get(i - 1));
            ThemedButton button = ThemedButton.of(left + 10, by, SIDEBAR_W - 20, 22,
                    side.get(i - 1), btn -> {
                        if ((target != categoryIndex || searching()) && this.minecraft != null) {
                            query = "";
                            this.minecraft.gui.setScreen(new CleanSkyScreen(target));
                        }
                    });
            if (target == categoryIndex && !searching()) {
                button.asToggle(true);
            }
            this.addRenderableWidget(button);
        }

        // Home page: one tile per group (title + its categories), click opens the group's first category.
        if (isHome() && !searching()) {
            var groups = groups();
            int cols = panelW >= 480 ? 3 : 2;
            int gap = 8;
            int tileW = (panelW - 24 - (cols - 1) * gap) / cols;
            int tileH = 40;
            int availH = panelH() - CONTENT_TOP - FOOTER_H;
            int rowsFit = Math.max(1, (availH + gap) / (tileH + gap));
            if ((groups.size() + cols - 1) / cols > rowsFit) {
                tileH = Math.max(26, (availH + gap) / ((groups.size() + cols - 1) / cols) - gap);
            }
            for (int i = 0; i < groups.size(); i++) {
                var g = groups.get(i);
                int tx = left + 12 + (i % cols) * (tileW + gap);
                int ty = top + CONTENT_TOP + (i / cols) * (tileH + gap);
                final int target = categoryNames.indexOf(g.getValue().get(0));
                this.addRenderableWidget(ThemedButton.of(tx, ty, tileW, tileH, "", btn -> {
                    if (this.minecraft != null) {
                        sidebarScroll = 0;
                        this.minecraft.gui.setScreen(new CleanSkyScreen(target));
                    }
                }));
                String sub = String.join(", ", g.getValue());
                tiles.add(new Tile(tx, ty, tileW, tileH, g.getKey(), sub));
                hoverAreas.add(new HoverArea(tx, ty, tileW, tileH, g.getKey() + ": " + sub));
            }
        }

        // Content: the visible window of the selected category's settings (scrolled by whole rows).
        int cx = left + sidebarW() + 12;
        int cw = panelW - sidebarW() - 30;           // leaves room for the scrollbar on the right
        int y = top + CONTENT_TOP;
        List<Row> settings = rows();
        int end = Math.min(settings.size(), scroll + visibleRows());
        for (Row row : settings.subList(scroll, end)) {
            Settings.Setting setting = row.setting();
            String category = row.category();
            String where = searching() ? "\u00a78[" + category + "] \u00a77" : "";
            if (setting instanceof Settings.Toggle toggle) {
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
                        (locked ? "\u00a7cLocked: \"UI Features Only\" is on (Settings). \u00a7r" : "") + where + hoverText(toggle)));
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
                hoverAreas.add(new HoverArea(cx, y, cw, 22, where + hoverText(value)));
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
                hoverAreas.add(new HoverArea(cx, y, cw, 22, where + hoverText(text)));
            } else if (setting instanceof Settings.Action action) {
                ThemedButton button = ThemedButton.of(cx, y, cw, 22, action.name(), btn -> action.run().run());
                if (action.risky()) {
                    button.risky();
                }
                this.addRenderableWidget(button);
                hoverAreas.add(new HoverArea(cx, y, cw, 22, where + hoverText(action)));
            }
            y += ROW_H;
        }

        if (settings.isEmpty() && searching()) {
            hoverAreas.add(new HoverArea(cx, top + CONTENT_TOP, cw, 22, "No setting matches \"" + query.trim() + "\"."));
        }

        // Search field (top right of the panel).
        int searchW = Math.min(170, panelW - 110);
        boolean hadFocus = searchBox != null && searchBox.isFocused();
        searchBox = new EditBox(this.font, left + panelW - searchW - 10, top + 7, searchW, 16, Component.literal("Search"));
        searchBox.setMaxLength(40);
        searchBox.setHint(Component.literal("\u00a78Search all settings..."));
        searchBox.setValue(query);
        searchBox.setResponder(v -> {
            if (!v.equals(query)) {
                query = v;
                scroll = 0;
                needsRebuild = true;
            }
        });
        this.addRenderableWidget(searchBox);
        if (hadFocus || searching()) {
            this.setFocused(searchBox);
            searchBox.setFocused(true);
            searchBox.moveCursorToEnd(false);
        }

        // Done button.
        this.addRenderableWidget(ThemedButton.of(this.width / 2 - 55, top + panelH() - 28, 110, 22,
                "Done", btn -> this.onClose()));
    }

    @Override
    public void tick() {
        super.tick();
        if (needsRebuild) {
            needsRebuild = false;
            this.rebuildWidgets();
        }
    }

    private void goHome() {
        if (this.minecraft != null) {
            query = "";
            sidebarScroll = 0;
            this.minecraft.gui.setScreen(home());
        }
    }

    /** The "CleanSky" title leads back to the home page. */
    private boolean overTitle(double mouseX, double mouseY) {
        return (!isHome() || searching()) && mouseX >= panelLeft() + 8 && mouseX < panelLeft() + 16 + this.font.width("\u00a7lCleanSky")
                && mouseY >= panelTop() + 5 && mouseY < panelTop() + 24;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean handled) {
        if (event.button() == 0 && overTitle(event.x(), event.y())) {
            goHome();
            return true;
        }
        return super.mouseClicked(event, handled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0 && !isHome() && mouseX < panelLeft() + SIDEBAR_W) {
            int next = Math.max(0, Math.min(maxSidebarScroll(), sidebarScroll - (int) Math.signum(scrollY)));
            if (next != sidebarScroll) {
                sidebarScroll = next;
                this.rebuildWidgets();
            }
            return true;
        }
        if (scrollY != 0 && maxScroll() > 0 && mouseX >= panelLeft() + sidebarW()) {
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
        if (!isHome()) {
            context.fill(divider, top + 28, divider + 1, contentBottom, Theme.SIDEBAR_BG);
        }

        // Scrollbar (only when the category has more rows than fit).
        int total = rows().size();
        if (total > visibleRows()) {
            int trackX = left + panelW - 12;
            int trackTop = top + CONTENT_TOP;
            int trackH = contentBottom - trackTop;
            int thumbH = Math.max(12, trackH * visibleRows() / total);
            int thumbY = trackTop + (trackH - thumbH) * scroll / maxScroll();
            context.fill(trackX, trackTop, trackX + 4, contentBottom, Theme.SIDEBAR_BG);
            context.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, Theme.ACCENT);
        }

        String title = searching() ? "\u00a7a\u00a7lCleanSky \u00a77\u00bb \u00a7fSearch"
                : isHome() ? "\u00a7a\u00a7lCleanSky"
                : "\u00a7a\u00a7lCleanSky \u00a77\u00bb \u00a7f" + groupOf(categoryNames.get(categoryIndex))
                        + " \u00a77\u00bb \u00a7f" + categoryNames.get(categoryIndex);
        if (overTitle(mouseX, mouseY)) {
            title = title.replaceFirst("\u00a7a\u00a7l", "\u00a7f\u00a7l");
        }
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

        // Tile texts on top of the tile buttons: group name, its categories below (cut to the tile width).
        for (Tile t : tiles) {
            boolean twoLines = t.h() >= 34;
            int ty = twoLines ? t.y() + t.h() / 2 - this.font.lineHeight - 1 : t.y() + (t.h() - this.font.lineHeight) / 2;
            String name = "\u00a7a\u00a7l" + t.group();
            context.text(this.font, name, t.x() + t.w() / 2 - this.font.width(name) / 2, ty, Theme.TEXT);
            if (twoLines) {
                String sub = this.font.plainSubstrByWidth(t.sub(), t.w() - 10);
                if (sub.length() < t.sub().length()) {
                    sub = this.font.plainSubstrByWidth(t.sub(), t.w() - 10 - this.font.width("...")) + "...";
                }
                context.text(this.font, sub, t.x() + t.w() / 2 - this.font.width(sub) / 2, ty + this.font.lineHeight + 3, Theme.TEXT_MUTED);
            }
        }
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
