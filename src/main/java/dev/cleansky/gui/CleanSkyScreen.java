package dev.cleansky.gui;

import dev.cleansky.Config;
import dev.cleansky.Settings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Settings screen: everything on one page to scroll through (user request, no submenus). Each category has a heading;
 * the list on the left shows all categories by group and jumps to them. It opens where you left it.
 * The panel grows with the window; with enough room the settings stand in two columns. The mouse wheel moves whole
 * lines, the scrollbar can be dragged, and only visible lines get widgets.
 * The search field (top right, like SkyHanni's config search) leaves only matching settings (name, description or category).
 */
public final class CleanSkyScreen extends Screen {
    private static final int MIN_W = 360, MAX_W = 760;
    private static final int MIN_H = 220, MAX_H = 560;
    private static final int ROW_H = 24;
    private static final int BUTTON_H = 20;
    private static final int SIDEBAR_W = 116;
    private static final int SIDE_H = 15;
    private static final int CONTENT_TOP = 32;     // offset of the first line from the panel top
    private static final int FOOTER_H = 58;        // description (2 lines) + Done button
    private static final int LINES_PER_NOTCH = 2;

    private record HoverArea(int x, int y, int w, int h, String text) {}

    /** A line of the page: a category heading ({@code left} is null) or one or two settings. */
    private record Line(String category, Settings.Setting left, Settings.Setting right) {}

    /** Search text; static so it survives the rebuilds while typing. */
    private static String query = "";
    /** First visible line; static, so the menu opens where it was closed. */
    private static int scroll;
    private static int sideScroll;

    private boolean needsRebuild;
    private boolean draggingBar;
    private EditBox searchBox;
    /** Category to jump to once the size of the window is known. */
    private String jumpTo;
    private List<Line> lines = List.of();
    private final List<HoverArea> hoverAreas = new ArrayList<>();

    /** Group name -> its categories (in this order). Categories not listed land in "Other". */
    private static final Map<String, List<String>> GROUPS = new LinkedHashMap<>();

    static {
        GROUPS.put("Dungeons", List.of("Dungeons", "Dungeon Map", "Terminals", "Puzzles"));
        GROUPS.put("Combat", List.of("Slayer", "Healing"));
        GROUPS.put("Islands", List.of("Garden", "Mining", "Diana", "Fishing", "Crimson Isle", "Rift", "Dojo", "Jerry", "Events", "Carnival"));
        GROUPS.put("Inventory", List.of("Inventory", "Menus", "Bazaar"));
        GROUPS.put("General", List.of("General", "Quick Wheel", "Waypoints", "Tracker", "Timers", "Auto Walk", "Chat", "Chat Filter"));
        GROUPS.put("Visuals", List.of("Particles", "Held Item", "Players", "Block Highlight", "Custom Mob ESP", "Skyblock Pack"));
        GROUPS.put("Skins & Camo", List.of("Player Model", "Model Swap", "Emotes", "Kill Effects", "Trails & Aura"));
        GROUPS.put("CleanSky", List.of("Settings", "Profiles"));
    }

    /** @param categoryIndex category to jump to (order of {@link Settings#categories()}), or -1 for the last position */
    public CleanSkyScreen(int categoryIndex) {
        super(Component.literal("CleanSky"));
        List<String> names = new ArrayList<>(Settings.categories().keySet());
        if (categoryIndex >= 0 && categoryIndex < names.size()) {
            jumpTo = names.get(categoryIndex);
            query = "";
        }
    }

    public static CleanSkyScreen home() {
        return new CleanSkyScreen(-1);
    }

    /** Groups with the categories that really exist; leftovers go to "Other". */
    private static Map<String, List<String>> groups() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        List<String> rest = new ArrayList<>(Settings.categories().keySet());
        GROUPS.forEach((group, cats) -> {
            List<String> there = cats.stream().filter(rest::contains).toList();
            rest.removeAll(there);
            if (!there.isEmpty()) {
                out.put(group, there);
            }
        });
        if (!rest.isEmpty()) {
            out.put("Other", rest);
        }
        return out;
    }

    private int panelW() {
        return Math.max(1, Math.min(this.width - 20, Math.max(MIN_W, Math.min(MAX_W, this.width - 60))));
    }

    private int panelH() {
        return Math.max(1, Math.min(this.height - 16, Math.max(MIN_H, Math.min(MAX_H, this.height - 40))));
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

    private int contentBottom() {
        return panelTop() + CONTENT_TOP + visibleRows() * ROW_H;
    }

    private int contentW() {
        return panelW() - SIDEBAR_W - 30; // leaves room for the scrollbar on the right
    }

    private static boolean searching() {
        return !query.isBlank();
    }

    private int maxScroll() {
        return Math.max(0, lines.size() - visibleRows());
    }

    private static boolean matches(String category, Settings.Setting s, String q) {
        return s.name().toLowerCase(Locale.ROOT).contains(q) || s.description().toLowerCase(Locale.ROOT).contains(q)
                || category.toLowerCase(Locale.ROOT).contains(q);
    }

    private List<Line> buildLines() {
        boolean two = contentW() >= 440;
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Line> out = new ArrayList<>();
        groups().values().forEach(cats -> cats.forEach(cat -> {
            List<Settings.Setting> found = Settings.categories().get(cat).stream().filter(s -> q.isEmpty() || matches(cat, s, q)).toList();
            if (found.isEmpty()) {
                return;
            }
            out.add(new Line(cat, null, null));
            for (int i = 0; i < found.size(); i += two ? 2 : 1) {
                out.add(new Line(cat, found.get(i), two && i + 1 < found.size() ? found.get(i + 1) : null));
            }
        }));
        return out;
    }

    private void jump(String category) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).left() == null && lines.get(i).category().equals(category)) {
                scroll = Math.min(i, maxScroll());
                return;
            }
        }
    }

    /** The category you are reading: that of the first visible line. */
    private String current() {
        return lines.isEmpty() ? "" : lines.get(Math.min(scroll, lines.size() - 1)).category();
    }

    private int sideRows() {
        return Math.max(1, visibleRows() * ROW_H / SIDE_H);
    }

    /** Group names (with a leading space) and categories, top to bottom. */
    private static List<String> sideEntries() {
        List<String> out = new ArrayList<>();
        groups().forEach((group, cats) -> {
            out.add(" " + group);
            out.addAll(cats);
        });
        return out;
    }

    private static String hoverText(Settings.Setting setting) {
        return (setting.risky() ? "\u26a0 UAYOR \u2014 " : "") + setting.description();
    }

    @Override
    protected void init() {
        super.init();
        hoverAreas.clear();
        lines = buildLines();
        if (jumpTo != null) {
            jump(jumpTo);
            jumpTo = null;
            followSide();
        }
        scroll = Math.max(0, Math.min(scroll, maxScroll()));

        int left = panelLeft();
        int top = panelTop();
        int panelW = panelW();
        addSidebar(left + 8, top + CONTENT_TOP);

        int cx = left + SIDEBAR_W + 12;
        int cw = contentW();
        boolean two = cw >= 440;
        int half = two ? (cw - 6) / 2 : cw;
        for (int i = scroll; i < Math.min(lines.size(), scroll + visibleRows()); i++) {
            Line line = lines.get(i);
            int y = top + CONTENT_TOP + (i - scroll) * ROW_H;
            if (line.left() != null) {
                addSetting(line.category(), line.left(), cx, y, half);
            }
            if (line.right() != null) {
                addSetting(line.category(), line.right(), cx + half + 6, y, half);
            }
        }
        if (lines.isEmpty()) {
            hoverAreas.add(new HoverArea(left, top, panelW, panelH(), "No setting matches \"" + query.trim() + "\"."));
        }
        addSearch(left, top, panelW);
        this.addRenderableWidget(ThemedButton.of(this.width / 2 - 55, top + panelH() - 25, 110, 20, "Done", btn -> this.onClose()));
    }

    private void addSidebar(int x, int y) {
        List<String> side = sideEntries();
        sideScroll = Math.max(0, Math.min(sideScroll, side.size() - sideRows()));
        String current = current();
        for (int i = sideScroll; i < Math.min(side.size(), sideScroll + sideRows()); i++) {
            String name = side.get(i);
            if (name.startsWith(" ")) {
                continue; // drawn as text
            }
            ThemedButton button = ThemedButton.of(x, y + (i - sideScroll) * SIDE_H, SIDEBAR_W - 14, SIDE_H - 1,
                    (name.equals(current) && !searching() ? "\u00a7a" : "") + name, btn -> {
                        query = "";
                        jumpTo = name;
                        this.rebuildWidgets();
                    });
            this.addRenderableWidget(button.mouseOnly());
        }
    }

    /** Keeps the current category visible on the left. */
    private void followSide() {
        int at = sideEntries().indexOf(current());
        if (at >= 0 && (at <= sideScroll || at >= sideScroll + sideRows() - 1)) {
            sideScroll = Math.max(0, at - sideRows() / 2);
        }
    }

    private void addSetting(String category, Settings.Setting setting, int x, int y, int w) {
        String hint = hoverText(setting);
        ThemedButton main;
        if (setting instanceof Settings.Toggle toggle) {
            boolean locked = Settings.locked(category, toggle);
            main = ThemedButton.of(x, y, w, BUTTON_H, toggle.name(), btn -> {
                if (Settings.locked(category, toggle)) {
                    return;
                }
                boolean wasUiOnly = Settings.uiOnly();
                toggle.set().accept(!toggle.get().getAsBoolean());
                Config.save();
                btn.setToggled(toggle.get().getAsBoolean());
                if (wasUiOnly != Settings.uiOnly()) {
                    needsRebuild = true; // every other switch shows its new locked state
                }
            }).asToggle(toggle.get().getAsBoolean());
            main.active = !locked;
            hint = (locked ? "\u00a7cLocked: \"UI Features Only\" is on (Settings). \u00a7r" : "") + hint;
        } else if (setting instanceof Settings.IntValue value) {
            main = ThemedButton.of(x + BUTTON_H + 3, y, w - 2 * BUTTON_H - 6, BUTTON_H, intLabel(value), btn -> {});
            main.active = false;
            ThemedButton label = main;
            this.addRenderableWidget(ThemedButton.of(x, y, BUTTON_H, BUTTON_H, "-", btn -> {
                step(value, -1);
                label.setMessage(Component.literal(intLabel(value)));
            }));
            this.addRenderableWidget(ThemedButton.of(x + w - BUTTON_H, y, BUTTON_H, BUTTON_H, "+", btn -> {
                step(value, 1);
                label.setMessage(Component.literal(intLabel(value)));
            }));
        } else if (setting instanceof Settings.Text text) {
            int fieldW = Math.min(90, w / 2);
            main = ThemedButton.of(x, y, w - fieldW - 4, BUTTON_H, text.name(), btn -> {});
            main.active = false;
            EditBox field = new EditBox(this.font, x + w - fieldW + 1, y + 1, fieldW - 2, BUTTON_H - 2, Component.literal(text.name()));
            field.setMaxLength(text.maxLength());
            field.setValue(text.get().get());
            field.setResponder(v -> {
                if (text.valid().test(v)) {
                    text.set().accept(v.trim());
                    Config.save();
                }
            });
            this.addRenderableWidget(field);
        } else if (setting instanceof Settings.Action action) {
            main = ThemedButton.of(x, y, w, BUTTON_H, "\u00a7a\u25b6 \u00a7r" + action.name(), btn -> action.run().run());
        } else {
            return;
        }
        if (setting.risky()) {
            main.risky();
        }
        this.addRenderableWidget(main);
        hoverAreas.add(new HoverArea(x, y, w, BUTTON_H, hint));
    }

    private void addSearch(int left, int top, int panelW) {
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
    }

    @Override
    public void tick() {
        super.tick();
        if (needsRebuild) {
            needsRebuild = false;
            this.rebuildWidgets();
        }
    }

    private void scrollTo(int line) {
        int next = Math.max(0, Math.min(maxScroll(), line));
        if (next != scroll) {
            scroll = next;
            followSide();
            this.rebuildWidgets();
        }
    }

    private int barX() {
        return panelLeft() + panelW() - 13;
    }

    private void dragBar(double mouseY) {
        int trackTop = panelTop() + CONTENT_TOP;
        double at = (mouseY - trackTop) / Math.max(1, contentBottom() - 4 - trackTop);
        scrollTo((int) Math.round(at * lines.size() - visibleRows() / 2.0));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean handled) {
        if (event.button() == 0 && maxScroll() > 0 && event.x() >= barX() - 2 && event.x() < barX() + 8
                && event.y() >= panelTop() + CONTENT_TOP && event.y() < contentBottom()) {
            draggingBar = true;
            dragBar(event.y());
            return true;
        }
        return super.mouseClicked(event, handled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (draggingBar) {
            dragBar(event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        draggingBar = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        int step = -(int) Math.signum(scrollY) * LINES_PER_NOTCH;
        if (mouseX < panelLeft() + SIDEBAR_W) {
            sideScroll += step;
            this.rebuildWidgets();
        } else {
            scrollTo(scroll + step);
        }
        return true;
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
        int contentBottom = contentBottom() - 4;

        context.fill(left, top, left + panelW, top + panelH, Theme.PANEL_BG);
        Jooon26Outline.draw(context, left, top, panelW, panelH, Theme.PANEL_BORDER);
        context.fill(left, top, left + panelW, top + 2, Theme.ACCENT);
        context.fill(left + SIDEBAR_W, top + 28, left + SIDEBAR_W + 1, contentBottom, Theme.SIDEBAR_BG);

        List<String> side = sideEntries();
        for (int i = sideScroll; i < Math.min(side.size(), sideScroll + sideRows()); i++) {
            if (side.get(i).startsWith(" ")) {
                context.text(this.font, "\u00a7l" + side.get(i).trim(), left + 9, top + CONTENT_TOP + (i - sideScroll) * SIDE_H + 4, Theme.ACCENT);
            }
        }

        int cx = left + SIDEBAR_W + 12;
        for (int i = scroll; i < Math.min(lines.size(), scroll + visibleRows()); i++) {
            if (lines.get(i).left() == null) {
                String name = "\u00a7l" + lines.get(i).category();
                int y = top + CONTENT_TOP + (i - scroll) * ROW_H + 8;
                context.text(this.font, name, cx, y, Theme.ACCENT);
                context.fill(cx + this.font.width(name) + 6, y + 4, cx + contentW(), y + 5, 0x6057C94B);
            }
        }

        if (maxScroll() > 0) {
            int trackTop = top + CONTENT_TOP;
            int trackH = contentBottom - trackTop;
            int thumbH = Math.max(14, trackH * visibleRows() / lines.size());
            int thumbY = trackTop + (trackH - thumbH) * scroll / maxScroll();
            context.fill(barX(), trackTop, barX() + 5, contentBottom, Theme.SIDEBAR_BG);
            context.fill(barX(), thumbY, barX() + 5, thumbY + thumbH, Theme.ACCENT);
        }

        context.text(this.font, "\u00a7a\u00a7lCleanSky" + (searching() ? " \u00a77\u00bb \u00a7fSearch" : ""), left + 12, top + 10, Theme.TEXT);

        String description = "\u00a78Keys: Options > Controls > CleanSky";
        for (HoverArea area : hoverAreas) {
            if (mouseX >= area.x() && mouseX < area.x() + area.w() && mouseY >= area.y() && mouseY < area.y() + area.h()) {
                description = "\u00a77" + area.text();
                break;
            }
        }
        List<String> text = wrap(description, panelW - 24, 2);
        int lineY = top + panelH - 51 + (text.size() == 1 ? this.font.lineHeight / 2 + 1 : 0);
        for (String line : text) {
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
