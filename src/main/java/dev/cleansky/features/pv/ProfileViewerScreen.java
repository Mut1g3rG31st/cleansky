package dev.cleansky.features.pv;

import dev.cleansky.gui.Jooon26Outline;
import dev.cleansky.gui.Theme;
import dev.cleansky.gui.ThemedButton;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The /pv window: profile buttons, then tabs Overview (General/Skills/Dungeons/Slayers), Inventory (all
 * containers, hover for the real tooltip), Pets, Dungeons (floors), Mining &amp; Slayer. Not in the original.
 */
final class ProfileViewerScreen extends Screen {
    private final String player;
    private final List<ProfileViewer.Profile> profiles;
    private final ItemStack head;
    private int index;
    private int tab;
    private int container;
    private int page;
    private static final String[] TABS = {"Overview", "Inventory", "Pets", "Dungeons", "Mining & Slayer"};
    private static final int CELL = 18;

    ProfileViewerScreen(String player, String uuid, List<ProfileViewer.Profile> profiles) {
        super(Component.literal("Profile Viewer"));
        this.player = player;
        this.profiles = profiles;
        this.head = new ItemStack(Items.PLAYER_HEAD);
        // the game itself loads the skin for this name (vanilla skin loading), CleanSky sends nothing here
        head.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(player));
    }

    private int panelW() {
        return Math.min(this.width - 20, 500);
    }

    private int panelH() {
        return Math.min(this.height - 20, 290);
    }

    @Override
    protected void init() {
        int left = this.width / 2 - panelW() / 2;
        int top = this.height / 2 - panelH() / 2;
        int x = left + 10;
        for (int i = 0; i < profiles.size(); i++) {
            final int target = i;
            ProfileViewer.Profile p = profiles.get(i);
            String label = p.name() + (p.gameMode().isEmpty() ? "" : " \u267b");
            int w = this.font.width(label) + 14;
            ThemedButton b = ThemedButton.of(x, top + 24, w, 16, label, btn -> {
                index = target;
                container = 0;
                page = 0;
                rebuildWidgets();
            });
            b.asToggle(i == index);
            this.addRenderableWidget(b);
            x += w + 4;
        }
        x = left + 10;
        for (int i = 0; i < TABS.length; i++) {
            final int target = i;
            int w = this.font.width(TABS[i]) + 14;
            ThemedButton b = ThemedButton.of(x, top + 44, w, 16, TABS[i], btn -> {
                tab = target;
                page = 0;
                rebuildWidgets();
            });
            b.asToggle(i == tab);
            this.addRenderableWidget(b);
            x += w + 4;
        }
        if (tab == 1) {
            List<PvData.Container> cs = profile().data().containers();
            int y = top + 66;
            for (int i = 0; i < cs.size() && y < top + panelH() - 40; i++) {
                final int target = i;
                ThemedButton b = ThemedButton.of(left + 10, y, 108, 13, cs.get(i).name(), btn -> {
                    container = target;
                    page = 0;
                    rebuildWidgets();
                });
                b.asToggle(i == container);
                this.addRenderableWidget(b);
                y += 15;
            }
            if (container < cs.size() && pageCount(cs.get(container)) > 1) {
                int gx = left + 130;
                int gy = top + 66 + 6 * CELL + 6;
                this.addRenderableWidget(ThemedButton.of(gx, gy, 20, 14, "<", b -> {
                    page = Math.floorMod(page - 1, pageCount(cs.get(container)));
                }));
                this.addRenderableWidget(ThemedButton.of(gx + 9 * CELL - 20, gy, 20, 14, ">", b -> {
                    page = Math.floorMod(page + 1, pageCount(cs.get(container)));
                }));
            }
        }
        this.addRenderableWidget(ThemedButton.of(this.width / 2 - 40, top + panelH() - 22, 80, 16, "Close", b -> onClose()));
    }

    private ProfileViewer.Profile profile() {
        return profiles.get(Math.min(index, profiles.size() - 1));
    }

    private static int pageCount(PvData.Container c) {
        return Math.max(1, (c.items().size() + 53) / 54);
    }

    private static String time(long ms) {
        if (ms <= 0) {
            return "\u00a78-";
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

    private void bar(GuiGraphicsExtractor g, int x, int y, int w, double level) {
        double frac = level - Math.floor(level);
        g.fill(x, y, x + w, y + 2, 0xFF303030);
        g.fill(x, y, x + (int) (w * frac), y + 2, Theme.ACCENT);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, this.width, this.height, 0x90000000);
        int pw = panelW();
        int ph = panelH();
        int left = this.width / 2 - pw / 2;
        int top = this.height / 2 - ph / 2;
        g.fill(left, top, left + pw, top + ph, Theme.PANEL_BG);
        Jooon26Outline.draw(g, left, top, pw, ph, Theme.PANEL_BORDER);
        g.fill(left, top, left + pw, top + 2, Theme.ACCENT);
        g.item(head, left + 10, top + 6);
        ProfileViewer.Profile p = profile();
        g.text(this.font, "\u00a7a\u00a7l" + player + " \u00a77\u2013 " + p.name() + (p.selected() ? " \u00a78(selected)" : "")
                + " \u00a77\u2013 SkyBlock Level \u00a7b" + (int) p.sbLevel(), left + 30, top + 10, Theme.TEXT);
        int y0 = top + 68;
        List<Component> tip = switch (tab) {
            case 1 -> inventory(g, p, left, y0, mouseX, mouseY);
            case 2 -> pets(g, p, left, y0, pw, ph, mouseX, mouseY);
            case 3 -> {
                dungeons(g, p, left, y0, pw);
                yield null;
            }
            case 4 -> {
                miningSlayer(g, p, left, y0, pw);
                yield null;
            }
            default -> {
                overview(g, p, left, y0, pw);
                yield null;
            }
        };
        super.extractRenderState(g, mouseX, mouseY, delta);
        if (tip != null && tip.isEmpty() && tipStack != null) {
            g.setTooltipForNextFrame(this.font, tipStack, mouseX, mouseY); // the game's own item tooltip
        } else if (tip != null && !tip.isEmpty()) {
            g.setComponentTooltipForNextFrame(this.font, tip, mouseX, mouseY);
        }
    }

    private void overview(GuiGraphicsExtractor g, ProfileViewer.Profile p, int left, int y0, int pw) {
        int colW = (pw - 20) / 4;
        int x = left + 10;
        // General
        String[] general = {
                "\u00a7e\u00a7lGeneral",
                "\u00a77SkyBlock Level: \u00a7b" + (int) p.sbLevel(),
                "\u00a77Purse: \u00a76" + coins(p.purse()),
                "\u00a77Bank: \u00a76" + coins(p.bank()),
                "\u00a77Fairy Souls: \u00a7d" + p.fairySouls(),
                "\u00a77Magical Power: \u00a7b" + p.data().magicalPower(),
                p.gameMode().isEmpty() ? "" : "\u00a77Mode: \u00a7f" + cap(p.gameMode())};
        int y = y0;
        for (String l : general) {
            g.text(this.font, l, x, y, Theme.TEXT);
            y += 11;
        }
        // Skills
        x += colW;
        y = y0;
        g.text(this.font, "\u00a7e\u00a7lSkills", x, y, Theme.TEXT);
        y += 11;
        double sum = 0;
        int n = 0;
        for (Map.Entry<String, Double> e : p.skills().entrySet()) {
            g.text(this.font, "\u00a77" + cap(e.getKey()) + ": \u00a7f" + (int) Math.floor(e.getValue()), x, y, Theme.TEXT);
            bar(g, x, y + 9, colW - 12, e.getValue());
            if (!e.getKey().equals("runecrafting") && !e.getKey().equals("social") && !e.getKey().equals("carpentry")
                    && !e.getKey().equals("hunting")) {
                sum += e.getValue();
                n++;
            }
            y += 12;
        }
        g.text(this.font, String.format(Locale.ROOT, "\u00a77Average: \u00a7a%.1f", n == 0 ? 0 : sum / n), x, y + 2, Theme.TEXT);
        // Dungeons
        x += colW;
        y = y0;
        g.text(this.font, "\u00a7e\u00a7lDungeons", x, y, Theme.TEXT);
        y += 11;
        g.text(this.font, String.format(Locale.ROOT, "\u00a77Catacombs: \u00a7c%.1f", p.catacombs()), x, y, Theme.TEXT);
        bar(g, x, y + 9, colW - 12, p.catacombs());
        y += 14;
        for (Map.Entry<String, Double> e : p.classes().entrySet()) {
            boolean sel = e.getKey().equalsIgnoreCase(p.selectedClass());
            g.text(this.font, (sel ? "\u00a7a\u25b6 " : "\u00a77") + cap(e.getKey()) + ": \u00a7f"
                    + String.format(Locale.ROOT, "%.1f", e.getValue()), x, y, Theme.TEXT);
            bar(g, x, y + 9, colW - 12, e.getValue());
            y += 12;
        }
        // Slayers
        x += colW;
        y = y0;
        g.text(this.font, "\u00a7e\u00a7lSlayers", x, y, Theme.TEXT);
        y += 11;
        int i = 0;
        for (Map.Entry<String, double[]> e : p.slayers().entrySet()) {
            g.text(this.font, "\u00a77" + ProfileViewer.SLAYER_NAMES[i++] + ": \u00a7f" + (int) e.getValue()[0]
                    + " \u00a78(" + coins(e.getValue()[1]) + " XP)", x, y, Theme.TEXT);
            y += 11;
        }
    }

    private ItemStack tipStack;

    private List<Component> grid(GuiGraphicsExtractor g, List<ItemData.PvItem> items, int from, int gx, int gy, int mx, int my) {
        List<Component> tip = null;
        for (int r = 0; r < 6; r++) {
            for (int c = 0; c < 9; c++) {
                int x = gx + c * CELL;
                int y = gy + r * CELL;
                g.fill(x, y, x + CELL - 1, y + CELL - 1, 0xFF2A2D35);
                int i = from + r * 9 + c;
                if (i >= items.size() || items.get(i) == null) {
                    continue;
                }
                ItemData.PvItem it = items.get(i);
                g.item(it.stack(), x + 1, y + 1);
                g.itemDecorations(this.font, it.stack(), x + 1, y + 1);
                if (mx >= x && mx < x + CELL - 1 && my >= y && my < y + CELL - 1) {
                    g.fill(x, y, x + CELL - 1, y + CELL - 1, 0x60FFFFFF);
                    tipStack = it.stack();
                    tip = List.of();
                }
            }
        }
        return tip;
    }

    private List<Component> inventory(GuiGraphicsExtractor g, ProfileViewer.Profile p, int left, int y0, int mx, int my) {
        List<PvData.Container> cs = p.data().containers();
        if (cs.isEmpty()) {
            g.text(this.font, p.data().inventoryApi() ? "\u00a77Nothing stored." : "\u00a7cThis player's Inventory API is off "
                    + "\u00a77(SkyBlock Menu \u2192 Settings \u2192 API Settings).", left + 10, y0, Theme.TEXT);
            return null;
        }
        PvData.Container c = cs.get(Math.min(container, cs.size() - 1));
        int pages = pageCount(c);
        page = Math.min(page, pages - 1);
        int gx = left + 130;
        g.text(this.font, "\u00a7e" + c.name() + (pages > 1 ? " \u00a78(" + (page + 1) + "/" + pages + ")" : ""), gx, y0 - 2, Theme.TEXT);
        return grid(g, c.items(), page * 54, gx, y0 + 8, mx, my);
    }

    private List<Component> pets(GuiGraphicsExtractor g, ProfileViewer.Profile p, int left, int y0, int pw, int ph, int mx, int my) {
        List<PvData.Pet> list = p.data().pets();
        if (list.isEmpty()) {
            g.text(this.font, "\u00a77No pets.", left + 10, y0, Theme.TEXT);
            return null;
        }
        int cols = (pw - 20) / 22;
        int rows = Math.max(1, (ph - 100) / 22);
        List<Component> tip = null;
        for (int i = 0; i < Math.min(list.size(), cols * rows); i++) {
            PvData.Pet pet = list.get(i);
            int x = left + 10 + (i % cols) * 22;
            int y = y0 + (i / cols) * 22;
            g.fill(x, y, x + 20, y + 20, pet.active() ? 0xFF2F5A2F : 0xFF2A2D35);
            g.item(pet.icon(), x + 2, y + 2);
            g.text(this.font, String.valueOf(pet.level()), x + 20 - this.font.width(String.valueOf(pet.level())), y + 12, 0xFFFFFFFF);
            if (mx >= x && mx < x + 20 && my >= y && my < y + 20) {
                tip = new java.util.ArrayList<>();
                tip.add(Component.literal("\u00a77[Lvl " + pet.level() + "] " + PvData.color(pet.tier()) + pet.name()));
                tip.add(Component.literal(PvData.color(pet.tier()) + "\u00a7l" + pet.tier()));
                tip.add(Component.literal("\u00a77Total XP: \u00a7f" + coins(pet.exp())));
                if (pet.toNext() > 0) {
                    tip.add(Component.literal("\u00a77To next level: \u00a7e" + coins(pet.toNext())));
                } else {
                    tip.add(Component.literal("\u00a7bMAX LEVEL"));
                }
                if (!pet.held().isEmpty()) {
                    tip.add(Component.literal("\u00a77Held item: \u00a7a" + pet.held()));
                }
                if (pet.active()) {
                    tip.add(Component.literal("\u00a7aActive"));
                }
            }
        }
        g.text(this.font, "\u00a78" + list.size() + " pets" + (list.size() > cols * rows ? " (first " + cols * rows + " shown)" : ""),
                left + 10, y0 + rows * 22 + 2, Theme.TEXT);
        return tip;
    }

    private void floorTable(GuiGraphicsExtractor g, List<PvData.Floor> floors, String title, int x, int y) {
        g.text(this.font, "\u00a7e\u00a7l" + title, x, y, Theme.TEXT);
        y += 12;
        g.text(this.font, "\u00a78Floor   Runs   Best    S+      S", x, y, Theme.TEXT);
        y += 11;
        for (PvData.Floor f : floors) {
            g.text(this.font, "\u00a77" + f.name(), x, y, Theme.TEXT);
            g.text(this.font, "\u00a7f" + f.runs(), x + 42, y, Theme.TEXT);
            g.text(this.font, f.best() > 0 ? "\u00a7a" + f.best() : "\u00a78-", x + 76, y, Theme.TEXT);
            g.text(this.font, "\u00a76" + time(f.sPlus()), x + 108, y, Theme.TEXT);
            g.text(this.font, "\u00a7e" + time(f.s()), x + 146, y, Theme.TEXT);
            y += 11;
        }
    }

    private void dungeons(GuiGraphicsExtractor g, ProfileViewer.Profile p, int left, int y0, int pw) {
        int x = left + 10;
        int y = y0;
        g.text(this.font, String.format(Locale.ROOT, "\u00a77Catacombs: \u00a7c%.2f", p.catacombs()), x, y, Theme.TEXT);
        bar(g, x, y + 9, 100, p.catacombs());
        y += 14;
        for (Map.Entry<String, Double> e : p.classes().entrySet()) {
            boolean sel = e.getKey().equalsIgnoreCase(p.selectedClass());
            g.text(this.font, (sel ? "\u00a7a\u25b6 " : "\u00a77") + cap(e.getKey()) + ": \u00a7f"
                    + String.format(Locale.ROOT, "%.1f", e.getValue()), x, y, Theme.TEXT);
            bar(g, x, y + 9, 100, e.getValue());
            y += 12;
        }
        double avg = p.classes().values().stream().mapToDouble(Double::doubleValue).average().orElse(0);
        g.text(this.font, String.format(Locale.ROOT, "\u00a77Class average: \u00a7a%.1f", avg), x, y + 2, Theme.TEXT);
        g.text(this.font, "\u00a77Secrets: \u00a7b" + p.data().secrets(), x, y + 14, Theme.TEXT);
        int tx = left + 130;
        floorTable(g, p.data().floors(false), "Catacombs", tx, y0);
        floorTable(g, p.data().floors(true), "Master Mode", tx + Math.max(180, (pw - 140) / 2), y0);
    }

    private void miningSlayer(GuiGraphicsExtractor g, ProfileViewer.Profile p, int left, int y0, int pw) {
        int x = left + 10;
        int y = y0;
        double[] mining = p.data().mining();
        String[] lines = {"\u00a7e\u00a7lMining",
                "\u00a77Heart of the Mountain: \u00a7f" + (int) mining[0],
                "\u00a77Mithril Powder: \u00a72" + coins(mining[1]),
                "\u00a77Gemstone Powder: \u00a7d" + coins(mining[2]),
                "\u00a77Glacite Powder: \u00a7b" + coins(mining[3]),
                "",
                "\u00a7e\u00a7lMisc",
                "\u00a77Magical Power: \u00a7b" + p.data().magicalPower(),
                "\u00a77Fairy Souls: \u00a7d" + p.fairySouls()};
        for (String l : lines) {
            g.text(this.font, l, x, y, Theme.TEXT);
            y += 11;
        }
        int sx = left + 170;
        y = y0;
        g.text(this.font, "\u00a7e\u00a7lSlayers", sx, y, Theme.TEXT);
        y += 12;
        g.text(this.font, "\u00a78Boss          Lvl  XP        T1   T2   T3   T4   T5", sx, y, Theme.TEXT);
        y += 11;
        int i = 0;
        for (Map.Entry<String, double[]> e : p.slayers().entrySet()) {
            int[] k = p.data().slayerKills(e.getKey());
            g.text(this.font, "\u00a77" + ProfileViewer.SLAYER_NAMES[i++], sx, y, Theme.TEXT);
            g.text(this.font, "\u00a7f" + (int) e.getValue()[0], sx + 70, y, Theme.TEXT);
            g.text(this.font, "\u00a76" + coins(e.getValue()[1]), sx + 92, y, Theme.TEXT);
            for (int t = 0; t < 5; t++) {
                g.text(this.font, (k[t] > 0 ? "\u00a7f" : "\u00a78") + k[t], sx + 140 + t * 26, y, Theme.TEXT);
            }
            y += 11;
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
