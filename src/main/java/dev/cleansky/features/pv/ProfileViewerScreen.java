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

/** The /pv window: profile tabs on top, then General, Skills, Dungeons and Slayers columns. */
final class ProfileViewerScreen extends Screen {
    private final String player;
    private final List<ProfileViewer.Profile> profiles;
    private final ItemStack head;
    private int index;

    ProfileViewerScreen(String player, String uuid, List<ProfileViewer.Profile> profiles) {
        super(Component.literal("Profile Viewer"));
        this.player = player;
        this.profiles = profiles;
        this.head = new ItemStack(Items.PLAYER_HEAD);
        // the game itself loads the skin for this name (vanilla skin loading), CleanSky sends nothing here
        head.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(player));
    }

    private int panelW() {
        return Math.min(this.width - 20, 460);
    }

    private int panelH() {
        return Math.min(this.height - 20, 250);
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
            ThemedButton b = ThemedButton.of(x, top + 26, w, 16, label, btn -> {
                index = target;
                rebuildWidgets();
            });
            b.asToggle(i == index);
            this.addRenderableWidget(b);
            x += w + 4;
        }
        this.addRenderableWidget(ThemedButton.of(this.width / 2 - 40, top + panelH() - 22, 80, 16, "Close", b -> onClose()));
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
        ProfileViewer.Profile p = profiles.get(Math.min(index, profiles.size() - 1));
        g.text(this.font, "\u00a7a\u00a7l" + player + " \u00a77\u2013 " + p.name() + (p.selected() ? " \u00a78(selected)" : ""),
                left + 30, top + 10, Theme.TEXT);

        int colW = (pw - 20) / 4;
        int y0 = top + 50;
        int x = left + 10;
        // General
        String[] general = {
                "\u00a7e\u00a7lGeneral",
                "\u00a77SkyBlock Level: \u00a7b" + (int) p.sbLevel(),
                "\u00a77Purse: \u00a76" + coins(p.purse()),
                "\u00a77Bank: \u00a76" + coins(p.bank()),
                "\u00a77Fairy Souls: \u00a7d" + p.fairySouls(),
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
        super.extractRenderState(g, mouseX, mouseY, delta);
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
