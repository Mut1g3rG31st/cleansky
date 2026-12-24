package dev.cleansky.features.pv;

import dev.cleansky.gui.Jooon26Outline;
import dev.cleansky.gui.Theme;
import dev.cleansky.gui.ThemedButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The /pv window (not in the original): a header with the player and their profiles, tabs with icons on the left and
 * cards on the right. Overview (player model with armor and equipment, stats, skills, slayers), Inventory (all
 * containers, hover for the real tooltip), Pets, Dungeons (classes, floors), Slayer &amp; Mining. Everything scales with
 * the window; containers and pets scroll with the mouse wheel.
 */
final class ProfileViewerScreen extends Screen {
    private static final int BG = 0xF2101310;
    private static final int HEADER = 0xFF181D18;
    private static final int CARD = 0xFF1D231D;
    private static final int CARD_LINE = 0xFF2C352C;
    private static final int SLOT = 0xFF2A312A;
    private static final int TRACK = 0xFF343D34;
    private static final int GOLD = 0xFFFFAA00;
    private static final int LABEL = 0xFF93A093;
    private static final int HEADER_H = 32;
    private static final int CELL = 18;
    private static final int GAP = 5;

    private static final String[] TABS = {"Overview", "Inventory", "Pets", "Dungeons", "Slayer & Mining"};
    private static final ItemStack[] TAB_ICONS = stacks(Items.PLAYER_HEAD, Items.CHEST, Items.BONE, Items.WITHER_SKELETON_SKULL, Items.DIAMOND_PICKAXE);
    /** Same order as {@link ProfileViewer#SKILLS}. */
    private static final ItemStack[] SKILL_ICONS = stacks(Items.STONE_SWORD, Items.STONE_PICKAXE, Items.GOLDEN_HOE, Items.JUNGLE_SAPLING,
            Items.FISHING_ROD, Items.ENCHANTING_TABLE, Items.BREWING_STAND, Items.WOLF_SPAWN_EGG, Items.CRAFTING_TABLE, Items.MAGMA_CREAM,
            Items.EMERALD, Items.LEAD);
    /** Same order as {@link ProfileViewer#CLASSES}. */
    private static final ItemStack[] CLASS_ICONS = stacks(Items.GOLDEN_APPLE, Items.BLAZE_ROD, Items.IRON_SWORD, Items.BOW, Items.LEATHER_CHESTPLATE);
    private static final int[] CLASS_COLORS = {0xFFFF77DD, 0xFF55FFFF, 0xFFFF5555, 0xFFFFAA00, 0xFF55FF55};
    /** Same order as {@link ProfileViewer#SLAYERS}. */
    private static final ItemStack[] SLAYER_ICONS = stacks(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.BONE, Items.ENDER_PEARL, Items.BLAZE_POWDER, Items.REDSTONE);
    private static final ItemStack[] STAT_ICONS = stacks(Items.GOLD_NUGGET, Items.GOLD_INGOT, Items.NETHER_STAR, Items.EXPERIENCE_BOTTLE,
            Items.WITHER_SKELETON_SKULL, Items.AMETHYST_SHARD);
    private static final ItemStack[] MINING_ICONS = stacks(Items.BEACON, Items.PRISMARINE_CRYSTALS, Items.AMETHYST_CLUSTER, Items.BLUE_ICE);

    private final String player;
    private final List<ProfileViewer.Profile> profiles;
    private final ResolvableProfile skin;
    private int index;
    private int tab;
    private int container;
    /** Page of the container, or first visible row of the pets. */
    private int page;
    private PlayerSkinWidget model;
    private List<Component> tip;

    ProfileViewerScreen(String player, String uuid, List<ProfileViewer.Profile> profiles) {
        super(Component.literal("Profile Viewer"));
        this.player = player;
        this.profiles = profiles;
        // the game itself loads the skin for this name (vanilla skin loading), CleanSky sends nothing here
        this.skin = ResolvableProfile.createUnresolved(player);
    }

    private static ItemStack[] stacks(Item... items) {
        ItemStack[] out = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            out[i] = new ItemStack(items[i]);
        }
        return out;
    }

    // ---- layout ----

    private int panelW() {
        return Math.min(this.width - 16, 580);
    }

    private int panelH() {
        return Math.min(this.height - 16, 320);
    }

    private int left() {
        return (this.width - panelW()) / 2;
    }

    private int top() {
        return (this.height - panelH()) / 2;
    }

    /** Tab bar: with names if there's room, else icons only. */
    private int navW() {
        return panelW() >= 500 ? 112 : 28;
    }

    private int contentX() {
        return left() + navW() + 8;
    }

    private int contentY() {
        return top() + HEADER_H + 8;
    }

    private int contentW() {
        return left() + panelW() - 8 - contentX();
    }

    private int contentH() {
        return top() + panelH() - 8 - contentY();
    }

    private int modelW() {
        return contentH() >= 220 ? 136 : 104;
    }

    @Override
    protected void init() {
        int left = left();
        int top = top();
        // profiles: right side of the header; one cycling button if they don't fit
        int nameEnd = left + 34 + this.font.width("\u00a7l" + player) + 10;
        int right = left + panelW() - 26;
        int total = 0;
        for (ProfileViewer.Profile p : profiles) {
            total += chipW(p) + 3;
        }
        if (right - total >= nameEnd) {
            int x = right - total;
            for (int i = 0; i < profiles.size(); i++) {
                final int target = i;
                int w = chipW(profiles.get(i));
                this.addRenderableWidget(new Tab(x, top + 8, w, 16, chip(profiles.get(i)), null, i == index, false, b -> show(target)));
                x += w + 3;
            }
        } else if (profiles.size() > 1) {
            String label = profile().name() + " " + (index + 1) + "/" + profiles.size() + " \u00bb";
            int w = this.font.width(label) + 12;
            this.addRenderableWidget(new Tab(right - w - 3, top + 8, w, 16, label, null, true, false, b -> show((index + 1) % profiles.size())));
        }
        this.addRenderableWidget(new Tab(left + panelW() - 24, top + 8, 16, 16, "\u2715", null, false, false, b -> onClose()));

        for (int i = 0; i < TABS.length; i++) {
            final int target = i;
            this.addRenderableWidget(new Tab(left + 4, contentY() + i * 26, navW() - 4, 23, navW() > 60 ? TABS[i] : "", TAB_ICONS[i], i == tab, true, b -> {
                tab = target;
                page = 0;
                rebuildWidgets();
            }));
        }

        model = null;
        if (tab == 0) {
            Minecraft mc = Minecraft.getInstance();
            int mw = modelW() - 2 * CELL - 14;
            int mh = Math.min(contentH() - 50, mw * 9 / 4); // taller would cut off the arms
            model = new PlayerSkinWidget(mw, mh, mc.getEntityModels(),
                    () -> mc.playerSkinRenderCache().getOrDefault(skin).playerSkin());
            model.setX(contentX() + CELL + 7);
            model.setY(contentY() + 4 + (contentH() - 50 - mh) / 2);
            this.addRenderableWidget(model);
        }
        if (tab == 1) {
            List<PvData.Container> cs = profile().data().containers();
            int cols = containerCols();
            for (int i = 0; i < cs.size(); i++) {
                final int target = i;
                this.addRenderableWidget(new Tab(contentX() + 6 + i % cols * 24, contentY() + 20 + i / cols * 24, 22, 22, "", cs.get(i).icon(),
                        i == container, false, b -> {
                    container = target;
                    page = 0;
                    rebuildWidgets();
                }));
            }
            if (container < cs.size() && pageCount(cs.get(container)) > 1) {
                int y = gridY() + 6 * cell() + 5;
                this.addRenderableWidget(new Tab(gridX(), y, 24, 14, "\u00ab", null, false, false, b -> turn(-1)));
                this.addRenderableWidget(new Tab(gridX() + 9 * cell() - 25, y, 24, 14, "\u00bb", null, false, false, b -> turn(1)));
            }
        }
    }

    private void show(int target) {
        index = target;
        container = 0;
        page = 0;
        rebuildWidgets();
    }

    private static String chip(ProfileViewer.Profile p) {
        return p.name() + (p.selected() ? " \u2605" : "");
    }

    private int chipW(ProfileViewer.Profile p) {
        return this.font.width(chip(p)) + 12;
    }

    private ProfileViewer.Profile profile() {
        return profiles.get(Math.min(index, profiles.size() - 1));
    }

    private static int pageCount(PvData.Container c) {
        return Math.max(1, (c.items().size() + 53) / 54);
    }

    private void turn(int by) {
        List<PvData.Container> cs = profile().data().containers();
        if (container < cs.size()) {
            page = Math.floorMod(page + by, pageCount(cs.get(container)));
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (dy != 0 && tab == 1) {
            turn(dy > 0 ? -1 : 1);
            return true;
        }
        if (dy != 0 && tab == 2) {
            page = Math.max(0, page + (dy > 0 ? -1 : 1)); // upper end: pets()
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    // ---- small parts ----

    /** Flat button: icon and/or text, a green edge when selected. */
    private static final class Tab extends ThemedButton {
        private final ItemStack icon;
        private final boolean selected;
        private final boolean nav;

        Tab(int x, int y, int w, int h, String label, ItemStack icon, boolean selected, boolean nav, java.util.function.Consumer<ThemedButton> press) {
            super(x, y, w, h, Component.literal(label), press);
            this.icon = icon;
            this.selected = selected;
            this.nav = nav;
        }

        @Override
        public void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            var font = Minecraft.getInstance().font;
            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();
            round(g, x, y, w, h, selected ? 0xFF2F4A2B : isHoveredOrFocused() ? 0xFF2C352C : nav ? 0 : CARD);
            if (selected) {
                g.fill(nav ? x : x + 1, nav ? y + 1 : y + h - 1, nav ? x + 2 : x + w - 1, nav ? y + h - 1 : y + h, Theme.ACCENT);
            }
            String text = getMessage().getString();
            int tx = x + (w - font.width(text)) / 2;
            if (icon != null) {
                int ix = text.isEmpty() ? x + (w - 16) / 2 : x + 5;
                g.item(icon, ix, y + (h - 16) / 2);
                g.itemDecorations(font, icon, ix, y + (h - 16) / 2);
                tx = x + 25;
            }
            g.text(font, text, tx, y + (h - 8) / 2, selected ? 0xFFFFFFFF : isHovered() ? Theme.TEXT : LABEL);
        }
    }

    /** Box with cut corners. */
    private static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        if ((color >>> 24) == 0) {
            return;
        }
        g.fill(x + 1, y, x + w - 1, y + 1, color);
        g.fill(x, y + 1, x + w, y + h - 1, color);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, color);
    }

    private void card(GuiGraphicsExtractor g, int x, int y, int w, int h, String title, String right) {
        round(g, x, y, w, h, CARD);
        if (title != null) {
            g.text(this.font, "\u00a7l" + title, x + 6, y + 5, Theme.ACCENT);
            if (right != null) {
                g.text(this.font, right, x + w - 6 - this.font.width(right), y + 5, LABEL);
            }
            g.fill(x + 6, y + 15, x + w - 6, y + 16, CARD_LINE);
        }
    }

    private static void bar(GuiGraphicsExtractor g, int x, int y, int w, double frac, int color) {
        g.fill(x, y, x + w, y + 3, TRACK);
        g.fill(x, y, x + (int) Math.round(w * Math.max(0, Math.min(1, frac))), y + 3, color);
    }

    /** Text cut to the width. */
    private void cut(GuiGraphicsExtractor g, String s, int x, int y, int w, int color) {
        g.text(this.font, this.font.width(s) <= w ? s : this.font.plainSubstrByWidth(s, Math.max(0, w - 4)) + "..", x, y, color);
    }

    private void rightText(GuiGraphicsExtractor g, String s, int right, int y, int color) {
        g.text(this.font, s, right - this.font.width(s), y, color);
    }

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** Icon, grey label, value. */
    private void stat(GuiGraphicsExtractor g, int x, int y, int w, int h, ItemStack icon, String label, String value, int color) {
        round(g, x, y, w, h, CARD);
        g.item(icon, x + 4, y + (h - 16) / 2);
        cut(g, label, x + 24, y + h / 2 - 9, w - 27, LABEL);
        cut(g, value, x + 24, y + h / 2 + 1, w - 27, color);
    }

    /** Icon, name and level with a progress bar; gold at the maximum. */
    private void level(GuiGraphicsExtractor g, int x, int y, int w, ItemStack icon, String name, double level, int cap, int color, int mx, int my) {
        boolean max = level >= cap;
        g.item(icon, x, y);
        String lv = String.valueOf((int) level);
        cut(g, name, x + 19, y + 1, w - 23 - this.font.width(lv), Theme.TEXT);
        rightText(g, lv, x + w, y + 1, max ? GOLD : 0xFFFFFFFF);
        double frac = level - Math.floor(level);
        bar(g, x + 19, y + 11, w - 19, max ? 1 : frac, max ? GOLD : color);
        if (in(mx, my, x, y, w, 16)) {
            tip = List.of(Component.literal("\u00a7f" + name + " \u00a7a" + lv + "\u00a77/" + cap),
                    Component.literal(max ? "\u00a76Max level" : String.format(Locale.ROOT, "\u00a77%.1f%% to level %d", frac * 100, (int) level + 1)));
        }
    }

    private void slot(GuiGraphicsExtractor g, ItemData.PvItem it, int x, int y, int mx, int my) {
        slot(g, it, x, y, CELL, mx, my);
    }

    private void slot(GuiGraphicsExtractor g, ItemData.PvItem it, int x, int y, int size, int mx, int my) {
        int rarity = it == null ? -1 : it.rarityColor();
        g.fill(x, y, x + size - 1, y + size - 1, SLOT);
        if (rarity >= 0) {
            g.fill(x, y, x + size - 1, y + size - 1, 0x38000000 | rarity);
            g.fill(x, y + size - 2, x + size - 1, y + size - 1, 0xC0000000 | rarity);
        }
        if (it == null) {
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(size / (float) CELL, size / (float) CELL);
        g.item(it.stack(), 1, 0);
        g.itemDecorations(this.font, it.stack(), 1, 0);
        g.pose().popMatrix();
        if (in(mx, my, x, y, size - 1, size - 1)) {
            g.fill(x, y, x + size - 1, y + size - 1, 0x40FFFFFF);
            tip = it.tooltip();
        }
    }

    private static String time(long ms) {
        if (ms <= 0) {
            return "-";
        }
        long sec = ms / 1000;
        return String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
    }

    private static String coins(double v) {
        if (v >= 1e9) {
            return String.format(Locale.ROOT, "%.2fB", v / 1e9);
        }
        if (v >= 1e6) {
            return String.format(Locale.ROOT, "%.2fM", v / 1e6);
        }
        if (v >= 1e3) {
            return String.format(Locale.ROOT, "%.1fk", v / 1e3);
        }
        return String.format(Locale.ROOT, "%.0f", v);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String mode(String mode) {
        return mode.equals("bingo") ? "Bingo" : mode.equals("island") ? "Stranded" : cap(mode);
    }

    /** Average of the skills that count for it (no Carpentry, Runecrafting, Social, Hunting). */
    private static double skillAverage(ProfileViewer.Profile p) {
        return p.skills().entrySet().stream().filter(e -> !List.of("runecrafting", "social", "carpentry", "hunting").contains(e.getKey()))
                .mapToDouble(Map.Entry::getValue).average().orElse(0);
    }

    // ---- drawing ----

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.fill(0, 0, this.width, this.height, 0x90000000);
        int left = left();
        int top = top();
        int pw = panelW();
        int ph = panelH();
        ProfileViewer.Profile p = profile();
        tip = null;
        g.fill(left, top, left + pw, top + ph, BG);
        g.fill(left, top, left + pw, top + HEADER_H, HEADER);
        g.fill(left, top + HEADER_H, left + navW() + 2, top + ph, 0x60000000);
        Jooon26Outline.draw(g, left - 1, top - 1, pw + 2, ph + 2, CARD_LINE);
        g.fill(left, top, left + pw, top + 2, Theme.ACCENT);
        PlayerFaceExtractor.extractRenderState(g, skin, left + 8, top + 7, 20);
        g.text(this.font, "\u00a7l" + player, left + 34, top + 8, 0xFFFFFFFF);
        g.text(this.font, p.name() + (p.gameMode().isEmpty() ? "" : " \u00b7 " + mode(p.gameMode())), left + 34, top + 19, LABEL);

        int x = contentX();
        int y = contentY();
        int w = contentW();
        int h = contentH();
        switch (tab) {
            case 1 -> inventory(g, p, x, y, w, h, mx, my);
            case 2 -> pets(g, p, x, y, w, h, mx, my);
            case 3 -> dungeons(g, p, x, y, w, h, mx, my);
            case 4 -> slayerMining(g, p, x, y, w, h, mx, my);
            default -> overview(g, p, x, y, w, h, mx, my);
        }
        if (navW() < 60) {
            for (int i = 0; i < TABS.length; i++) {
                if (in(mx, my, left + 4, y + i * 26, navW() - 4, 23)) {
                    tip = List.of(Component.literal(TABS[i]));
                }
            }
        }
        super.extractRenderState(g, mx, my, delta);
        if (tip != null && !tip.isEmpty()) {
            g.setComponentTooltipForNextFrame(this.font, tip, mx, my);
        }
    }

    private void overview(GuiGraphicsExtractor g, ProfileViewer.Profile p, int x, int y, int w, int h, int mx, int my) {
        // player model between armor (left) and equipment (right), SkyBlock level below
        int mw = modelW();
        round(g, x, y, mw, h, CARD);
        ItemData.PvItem[] gear = p.data().gear();
        int step = Math.min(40, (h - 58 - CELL) / 3);
        for (int i = 0; i < 4; i++) {
            slot(g, gear[i], x + 5, y + 8 + i * step, mx, my);
            slot(g, gear[4 + i], x + mw - 4 - CELL, y + 8 + i * step, mx, my);
        }
        int ly = y + h - 36;
        g.fill(x + 6, ly - 4, x + mw - 6, ly - 3, CARD_LINE);
        g.centeredText(this.font, "SkyBlock Level", x + mw / 2, ly + 1, LABEL);
        g.centeredText(this.font, "\u00a7l" + (int) p.sbLevel(), x + mw / 2, ly + 12, 0xFF55FFFF);
        bar(g, x + 8, ly + 25, mw - 16, p.sbLevel() - Math.floor(p.sbLevel()), 0xFF55FFFF);

        int rx = x + mw + GAP;
        int rw = w - mw - GAP;
        // stats 3 x 2
        int tile = h >= 220 ? 28 : 22;
        String[] labels = {"Purse", "Bank", "Magical Power", "Skill Average", "Catacombs", "Fairy Souls"};
        String[] small = {"Purse", "Bank", "Magic", "Skill Avg", "Cata", "Souls"};
        String[] values = {coins(p.purse()), coins(p.bank()), String.valueOf(p.data().magicalPower()),
                String.format(Locale.ROOT, "%.1f", skillAverage(p)), String.format(Locale.ROOT, "%.1f", p.catacombs()), String.valueOf(p.fairySouls())};
        int[] colors = {GOLD, GOLD, 0xFF55FFFF, 0xFF55FF55, 0xFFFF5555, 0xFFFF77DD};
        int tw = (rw - 2 * GAP) / 3;
        for (int i = 0; i < 6; i++) {
            String label = this.font.width(labels[i]) <= tw - 27 ? labels[i] : small[i];
            stat(g, rx + i % 3 * (tw + GAP), y + i / 3 * (tile + GAP), tw, tile, STAT_ICONS[i], label, values[i], colors[i]);
        }
        // slayers at the bottom, skills fill the rest
        int sh = h >= 220 ? 40 : 20;
        int sy = y + h - sh;
        int ky = y + 2 * (tile + GAP);
        int kh = sy - GAP - ky;
        boolean title = kh >= 90;
        card(g, rx, ky, rw, kh, title ? "Skills" : null, null);
        int head = title ? 20 : 4;
        double rowH = (kh - head - 2) / 4.0;
        int cw = (rw - 12 - 2 * 10) / 3;
        int i = 0;
        for (Map.Entry<String, Double> e : p.skills().entrySet()) {
            level(g, rx + 6 + i % 3 * (cw + 10), ky + head + (int) (i / 3 * rowH + (rowH - 16) / 2), cw, SKILL_ICONS[i], cap(e.getKey()),
                    e.getValue(), Leveling.cap(e.getKey()), Theme.ACCENT, mx, my);
            i++;
        }
        card(g, rx, sy, rw, sh, sh > 30 ? "Slayers" : null, null);
        int slotW = (rw - 12) / 6;
        i = 0;
        for (Map.Entry<String, double[]> e : p.slayers().entrySet()) {
            int sx = rx + 6 + i * slotW;
            int iy = sy + sh - 18;
            g.item(SLAYER_ICONS[i], sx, iy);
            g.text(this.font, String.valueOf((int) e.getValue()[0]), sx + 20, iy + 4, Leveling.slayerNext(e.getKey(), e.getValue()[1])[1] == 0 ? GOLD : 0xFFFFFFFF);
            if (in(mx, my, sx, iy, slotW - 2, 16)) {
                tip = List.of(Component.literal("\u00a7f" + ProfileViewer.SLAYER_NAMES[i] + " \u00a7a" + (int) e.getValue()[0]),
                        Component.literal("\u00a77" + coins(e.getValue()[1]) + " XP"));
            }
            i++;
        }
    }

    // ---- inventory ----

    /** Slot size of the container grid: 1.5 times as big if there's room. */
    private int cell() {
        return contentH() >= 220 && contentW() >= 420 ? CELL * 3 / 2 : CELL;
    }

    private int gridX() {
        return contentX() + contentW() - 9 * cell() - 7;
    }

    private int gridY() {
        return contentY() + 21;
    }

    private int containerCols() {
        return Math.max(1, (gridX() - 7 - GAP - contentX() - 10) / 24);
    }

    private void inventory(GuiGraphicsExtractor g, ProfileViewer.Profile p, int x, int y, int w, int h, int mx, int my) {
        List<PvData.Container> cs = p.data().containers();
        if (cs.isEmpty()) {
            card(g, x, y, w, 50, "Inventory", null);
            cut(g, p.data().inventoryApi() ? "Nothing stored." : "This player's Inventory API is off.", x + 6, y + 21, w - 12, Theme.TEXT);
            cut(g, p.data().inventoryApi() ? "" : "SkyBlock Menu > Settings > API Settings", x + 6, y + 33, w - 12, LABEL);
            return;
        }
        PvData.Container c = cs.get(Math.min(container, cs.size() - 1));
        int pages = pageCount(c);
        page = Math.min(page, pages - 1);
        int gx = gridX();
        card(g, x, y, gx - 7 - GAP - x, h, "Storage", null);
        int cols = containerCols();
        for (int i = 0; i < cs.size(); i++) {
            if (in(mx, my, x + 6 + i % cols * 24, y + 20 + i / cols * 24, 22, 22)) {
                tip = List.of(Component.literal(cs.get(i).name()));
            }
        }
        card(g, gx - 7, y, 9 * cell() + 14, h, c.name(), null);
        int from = page * 54;
        int rows = pages > 1 ? 6 : Math.max(1, Math.min(6, (c.items().size() + 8) / 9));
        for (int i = 0; i < rows * 9; i++) {
            slot(g, from + i < c.items().size() ? c.items().get(from + i) : null, gx + i % 9 * cell(), gridY() + i / 9 * cell(), cell(), mx, my);
        }
        if (pages > 1) {
            g.centeredText(this.font, (page + 1) + " / " + pages, gx + 9 * cell() / 2, gridY() + 6 * cell() + 8, LABEL);
        }
    }

    // ---- pets ----

    private static int rarity(String tier) {
        return switch (tier) {
            case "UNCOMMON" -> 0x55FF55;
            case "RARE" -> 0x5555FF;
            case "EPIC" -> 0xAA00AA;
            case "LEGENDARY" -> 0xFFAA00;
            case "MYTHIC" -> 0xFF55FF;
            default -> 0xAAAAAA;
        };
    }

    private void pets(GuiGraphicsExtractor g, ProfileViewer.Profile p, int x, int y, int w, int h, int mx, int my) {
        List<PvData.Pet> list = p.data().pets();
        if (list.isEmpty()) {
            card(g, x, y, w, 36, "Pets", null);
            g.text(this.font, "No pets.", x + 6, y + 21, LABEL);
            return;
        }
        // the active pet, large
        int aw = 112;
        card(g, x, y, aw, h, "Active pet", null);
        PvData.Pet a = list.get(0);
        if (a.active()) {
            int color = 0xFF000000 | rarity(a.tier());
            int size = h >= 200 ? 64 : 48;
            int ix = x + (aw - size) / 2;
            round(g, ix, y + 22, size, size, SLOT);
            round(g, ix, y + 22, size, size, 0x38000000 | rarity(a.tier()));
            g.pose().pushMatrix();
            g.pose().translate(ix + 4, y + 26);
            g.pose().scale((size - 8) / 16F, (size - 8) / 16F);
            g.item(a.icon(), 0, 0);
            g.pose().popMatrix();
            int ty = y + 28 + size;
            String name = this.font.plainSubstrByWidth(a.name(), aw - 8);
            g.centeredText(this.font, name, x + aw / 2, ty, color);
            g.centeredText(this.font, "Level " + a.level(), x + aw / 2, ty + 11, 0xFFFFFFFF);
            bar(g, x + 10, ty + 23, aw - 20, a.progress(), a.toNext() > 0 ? Theme.ACCENT : GOLD);
            g.centeredText(this.font, a.toNext() > 0 ? coins(a.toNext()) + " to next" : "Max level", x + aw / 2, ty + 30, LABEL);
            if (!a.held().isEmpty()) {
                g.centeredText(this.font, this.font.plainSubstrByWidth(a.held(), aw - 8), x + aw / 2, ty + 43, 0xFF55FF55);
            }
        } else {
            g.text(this.font, "None", x + 6, y + 21, LABEL);
        }
        // all pets
        int gx = x + aw + GAP;
        int gw = w - aw - GAP;
        card(g, gx, y, gw, h, "All pets", String.valueOf(list.size()));
        int cell = 24;
        int cols = Math.max(1, (gw - 16) / cell);
        int rows = Math.max(1, (h - 24) / cell);
        int allRows = (list.size() + cols - 1) / cols;
        page = Math.max(0, Math.min(page, allRows - rows));
        int ox = gx + 6;
        for (int i = page * cols; i < Math.min(list.size(), (page + rows) * cols); i++) {
            PvData.Pet pet = list.get(i);
            int px = ox + i % cols * cell;
            int py = y + 20 + (i / cols - page) * cell;
            round(g, px, py, cell - 2, cell - 2, SLOT);
            round(g, px, py, cell - 2, cell - 2, 0x48000000 | rarity(pet.tier()));
            if (pet.active()) {
                Jooon26Outline.draw(g, px, py, cell - 2, cell - 2, Theme.ACCENT);
            }
            g.item(pet.icon(), px + 3, py + 1);
            g.nextStratum(); // the number goes in front of the icon
            rightText(g, String.valueOf(pet.level()), px + cell - 3, py + cell - 11, pet.toNext() > 0 ? 0xFFFFFFFF : GOLD);
            if (in(mx, my, px, py, cell - 2, cell - 2)) {
                tip = petTip(pet);
            }
        }
        if (allRows > rows) {
            int track = rows * cell - 2;
            int thumb = Math.max(10, track * rows / allRows);
            int ty = y + 20 + (track - thumb) * page / (allRows - rows);
            g.fill(gx + gw - 7, y + 20, gx + gw - 4, y + 20 + track, TRACK);
            g.fill(gx + gw - 7, ty, gx + gw - 4, ty + thumb, Theme.ACCENT);
        }
    }

    private static List<Component> petTip(PvData.Pet pet) {
        List<Component> out = new ArrayList<>();
        out.add(Component.literal("\u00a77[Lvl " + pet.level() + "] " + PvData.color(pet.tier()) + pet.name()));
        out.add(Component.literal(PvData.color(pet.tier()) + "\u00a7l" + pet.tier()));
        out.add(Component.literal("\u00a77Total XP: \u00a7f" + coins(pet.exp())));
        out.add(Component.literal(pet.toNext() > 0 ? "\u00a77To next level: \u00a7e" + coins(pet.toNext()) : "\u00a76Max level"));
        if (!pet.held().isEmpty()) {
            out.add(Component.literal("\u00a77Held item: \u00a7a" + pet.held()));
        }
        if (pet.active()) {
            out.add(Component.literal("\u00a7aActive"));
        }
        return out;
    }

    // ---- dungeons ----

    private void dungeons(GuiGraphicsExtractor g, ProfileViewer.Profile p, int x, int y, int w, int h, int mx, int my) {
        int th = Math.min(8 * 16 + 34, h - 58 - GAP);
        int topH = h - th - GAP;
        // Catacombs, secrets
        int cw = Math.max(118, w / 3);
        card(g, x, y, cw, topH, null, null);
        level(g, x + 6, y + 6, cw - 12, STAT_ICONS[4], "Catacombs", p.catacombs(), Leveling.cap("catacombs"), 0xFFFF5555, mx, my);
        double avg = p.classes().values().stream().mapToDouble(Double::doubleValue).average().orElse(0);
        int runs = p.data().floors(false).stream().mapToInt(PvData.Floor::runs).sum() + p.data().floors(true).stream().mapToInt(PvData.Floor::runs).sum();
        String[][] info = {{"Class average", String.format(Locale.ROOT, "%.1f", avg)}, {"Secrets", String.format(Locale.ROOT, "%,d", p.data().secrets())},
                {"Secrets / run", runs == 0 ? "-" : String.format(Locale.ROOT, "%.1f", p.data().secrets() / (double) runs)}};
        int rowH = Math.min(18, (topH - 28) / 3);
        for (int i = 0; i < 3; i++) {
            cut(g, info[i][0], x + 6, y + 27 + i * rowH, cw - 14 - this.font.width(info[i][1]), LABEL);
            rightText(g, info[i][1], x + cw - 6, y + 27 + i * rowH, 0xFFFFFFFF);
        }
        // classes: 2 columns
        int kx = x + cw + GAP;
        int kw = w - cw - GAP;
        card(g, kx, y, kw, topH, null, null);
        int colW = (kw - 22) / 2;
        int i = 0;
        double step = (topH - 6) / 3.0;
        for (Map.Entry<String, Double> e : p.classes().entrySet()) {
            boolean sel = e.getKey().equalsIgnoreCase(p.selectedClass());
            level(g, kx + 6 + i % 2 * (colW + 10), y + 3 + (int) (i / 2 * step + (step - 16) / 2), colW, CLASS_ICONS[i], cap(e.getKey()) + (sel ? " \u2605" : ""),
                    e.getValue(), Leveling.cap("catacombs"), CLASS_COLORS[i], mx, my);
            i++;
        }
        int tw = (w - GAP) / 2;
        floors(g, p.data().floors(false), "Catacombs", x, y + topH + GAP, tw, th);
        floors(g, p.data().floors(true), "Master Mode", x + w - tw, y + topH + GAP, tw, th);
    }

    private void floors(GuiGraphicsExtractor g, List<PvData.Floor> floors, String title, int x, int y, int w, int h) {
        card(g, x, y, w, h, title, floors.stream().mapToInt(PvData.Floor::runs).sum() + " runs");
        int[] right = {x + w * 42 / 100, x + w * 61 / 100, x + w * 80 / 100, x + w - 6};
        String[] head = {"Runs", "Score", "S+", "S"};
        for (int i = 0; i < 4; i++) {
            rightText(g, head[i], right[i], y + 19, LABEL);
        }
        int row = Math.max(9, Math.min(16, (h - 31) / 8));
        int ry = y + 29;
        for (int i = 0; i < floors.size(); i++) {
            PvData.Floor f = floors.get(i);
            if (i % 2 == 0) {
                g.fill(x + 4, ry, x + w - 4, ry + row, 0x18FFFFFF);
            }
            int ty = ry + (row - 8) / 2;
            boolean none = f.runs() == 0;
            cut(g, f.name(), x + 7, ty, w * 42 / 100 - 34, none ? 0xFF606860 : Theme.TEXT);
            rightText(g, none ? "-" : String.valueOf(f.runs()), right[0], ty, none ? 0xFF606860 : 0xFFFFFFFF);
            rightText(g, f.best() > 0 ? String.valueOf(f.best()) : "-", right[1], ty, f.best() >= 300 ? GOLD : f.best() >= 270 ? 0xFFFFFF55 : f.best() > 0 ? Theme.TEXT : 0xFF606860);
            rightText(g, time(f.sPlus()), right[2], ty, f.sPlus() > 0 ? GOLD : 0xFF606860);
            rightText(g, time(f.s()), right[3], ty, f.s() > 0 ? 0xFFFFFF55 : 0xFF606860);
            ry += row;
        }
    }

    // ---- slayer, mining ----

    private void slayerMining(GuiGraphicsExtractor g, ProfileViewer.Profile p, int x, int y, int w, int h, int mx, int my) {
        int mh = h >= 220 ? 34 : 28;
        int ch = (h - mh - 2 * GAP) / 2;
        int cw = (w - 2 * GAP) / 3;
        int i = 0;
        for (Map.Entry<String, double[]> e : p.slayers().entrySet()) {
            int cx = x + i % 3 * (cw + GAP);
            int cy = y + i / 3 * (ch + GAP);
            double[] next = Leveling.slayerNext(e.getKey(), e.getValue()[1]);
            boolean max = next[1] == 0;
            String lv = String.valueOf((int) e.getValue()[0]);
            round(g, cx, cy, cw, ch, CARD);
            g.item(SLAYER_ICONS[i], cx + 5, cy + 5);
            cut(g, ProfileViewer.SLAYER_NAMES[i], cx + 25, cy + 5, cw - 34 - this.font.width(lv), Theme.TEXT);
            rightText(g, lv, cx + cw - 6, cy + 5, max ? GOLD : 0xFFFFFFFF);
            cut(g, coins(e.getValue()[1]) + (max || cw < 125 ? " XP" : " / " + coins(next[1]) + " XP"), cx + 25, cy + 15, cw - 29, LABEL);
            int by = cy + (ch >= 66 ? 29 : 25);
            bar(g, cx + 6, by, cw - 12, next[0], max ? GOLD : Theme.ACCENT);
            int[] kills = p.data().slayerKills(e.getKey());
            int kw = (cw - 8) / 5;
            int ky = by + (ch - (by - cy) - 18) / 2 + 2;
            for (int t = 0; t < 5; t++) {
                int kx = cx + 4 + t * kw + kw / 2;
                g.centeredText(this.font, "T" + (t + 1), kx, ky, LABEL);
                String n = kills[t] >= 1000 ? String.format(Locale.ROOT, kills[t] < 10000 && cw >= 125 ? "%.1fk" : "%.0fk", kills[t] / 1000.0) : String.valueOf(kills[t]);
                g.centeredText(this.font, n, kx, ky + 9, kills[t] > 0 ? 0xFFFFFFFF : 0xFF606860);
            }
            if (in(mx, my, cx, cy, cw, ch)) {
                tip = List.of(Component.literal("\u00a7f" + ProfileViewer.SLAYER_NAMES[i] + " \u00a7a" + lv),
                        Component.literal(max ? "\u00a76Max level" : "\u00a77" + coins(next[1] - e.getValue()[1]) + " XP to level " + ((int) e.getValue()[0] + 1)),
                        Component.literal(String.format(Locale.ROOT, "\u00a77Bosses killed: \u00a7f%,d", java.util.Arrays.stream(kills).sum())));
            }
            i++;
        }
        double[] mining = p.data().mining();
        String[] labels = {"HotM", "Mithril", "Gemstone", "Glacite"};
        int[] colors = {0xFFFFFFFF, 0xFF55FF55, 0xFFFF77DD, 0xFF55FFFF};
        int my0 = y + 2 * (ch + GAP);
        int tw = (w - 3 * GAP) / 4;
        for (int k = 0; k < 4; k++) {
            stat(g, x + k * (tw + GAP), my0, tw, mh, MINING_ICONS[k], labels[k], k == 0 ? "Level " + (int) mining[0] : coins(mining[k]), colors[k]);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // drawn in extractRenderState
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
