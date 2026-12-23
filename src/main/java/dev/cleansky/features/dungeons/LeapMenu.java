package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.gui.Theme;
import dev.cleansky.util.DungeonState;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Leap menu for boss rooms (user request, <b>not in the original</b>): where there is no map to click on, the Spirit Leap
 * window is replaced by up to four big cards (head, name, class). Click a card or press 1-4; either one sends exactly one
 * normal click on that player's head. The order goes by class and stays the same all run, also when someone dies.
 * For teammates in render distance the card also shows how far away they are and, in the F7 terminal phase, the section of
 * the nearest terminal, device or lever (so an estimate).
 */
public final class LeapMenu {
    private static final List<String> ORDER = List.of("Archer", "Berserk", "Mage", "Healer", "Tank");
    private static final int GAP = 12;

    private record Card(String name, String cls, boolean dead, int slot, PlayerInfo info) {}

    /** Last known class: the tab list only says DEAD for dead players. */
    private static final Map<String, String> known = new HashMap<>();
    private static Object world;

    private LeapMenu() {}

    static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> s) || !LeapOverlay.leapTitle(screen)) {
                return;
            }
            ScreenEvents.afterExtract(screen).register((x, g, mx, my, delta) -> {
                if (shown(screen)) {
                    draw(g, s, mx, my);
                }
            });
            ScreenMouseEvents.allowMouseClick(screen).register((x, event) -> {
                if (!shown(screen)) {
                    return true;
                }
                leap(s, cardAt(s, event.x(), event.y()));
                return false;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((x, event) -> !shown(screen));
            ScreenMouseEvents.allowMouseDrag(screen).register((x, event, dx, dy) -> !shown(screen));
            ScreenKeyboardEvents.allowKeyPress(screen).register((x, event) -> {
                int n = event.input() - GLFW.GLFW_KEY_1;
                if (n < 0 || n > 8 || !shown(screen)) {
                    return true;
                }
                leap(s, n);
                return false; // no hotbar swap
            });
        });
    }

    /** True while the cards replace this window. */
    public static boolean shown(Screen screen) {
        return Config.get().leapMenu && DungeonState.inBoss() && LeapOverlay.leapTitle(screen)
                && screen instanceof AbstractContainerScreen<?> s && !cards(s).isEmpty();
    }

    private static List<Card> cards(AbstractContainerScreen<?> s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return List.of();
        }
        if (world != mc.level) {
            world = mc.level;
            known.clear();
        }
        Map<String, Integer> heads = LeapOverlay.heads(s);
        List<Card> out = new ArrayList<>();
        String me = mc.player.getGameProfile().name();
        for (LeapOverlay.Member m : LeapOverlay.party()) {
            if (m.name().equalsIgnoreCase(me)) {
                continue;
            }
            boolean dead = m.cls().equals("DEAD");
            if (!dead && !m.cls().equals("EMPTY")) {
                known.put(m.name(), m.cls());
            }
            Integer slot = heads.remove(m.name().toLowerCase());
            out.add(new Card(m.name(), known.getOrDefault(m.name(), ""), dead, slot == null ? -1 : slot, m.info()));
        }
        // heads the tab list doesn't know: still clickable
        heads.forEach((name, slot) -> {
            if (!name.equalsIgnoreCase(me)) {
                PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfoIgnoreCase(name);
                out.add(new Card(info == null ? name : info.getProfile().name(), "", false, slot, info));
            }
        });
        out.sort(Comparator.comparingInt((Card c) -> ORDER.contains(c.cls) ? ORDER.indexOf(c.cls) : ORDER.size())
                .thenComparing(Card::name));
        return out.size() > 4 ? out.subList(0, 4) : out;
    }

    /** {x, y, width, height} of card {@code i}. */
    private static int[] rect(Screen s, int i) {
        int w = Math.min(230, (s.width - 3 * GAP) / 2);
        int h = Math.min(84, (s.height - 5 * GAP) / 2);
        return new int[] {i % 2 == 0 ? s.width / 2 - GAP / 2 - w : s.width / 2 + GAP / 2,
                i < 2 ? s.height / 2 - GAP / 2 - h : s.height / 2 + GAP / 2, w, h};
    }

    /** The whole quarter of the screen counts, so you don't have to aim. */
    private static int cardAt(Screen s, double x, double y) {
        return (x < s.width / 2.0 ? 0 : 1) + (y < s.height / 2.0 ? 0 : 2);
    }

    private static void leap(AbstractContainerScreen<?> s, int i) {
        List<Card> cards = cards(s);
        if (i < cards.size() && cards.get(i).slot >= 0 && !cards.get(i).dead) {
            LeapOverlay.click(s, cards.get(i).slot);
        }
    }

    private static void draw(GuiGraphicsExtractor g, AbstractContainerScreen<?> s, int mx, int my) {
        Minecraft mc = Minecraft.getInstance();
        List<Card> cards = cards(s);
        g.nextStratum();
        g.fill(0, 0, s.width, s.height, 0xE0101014);
        int hovered = cardAt(s, mx, my);
        for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            int[] r = rect(s, i);
            boolean can = c.slot >= 0 && !c.dead;
            int rgb = c.dead ? 0x666666 : c.cls.isEmpty() ? 0xDDDDDD : LeapOverlay.classColor(c.cls);
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], Theme.PANEL_BG);
            if (can) {
                g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], (i == hovered ? 0x60000000 : 0x25000000) | rgb);
            }
            g.fill(r[0], r[1], r[0] + 3, r[1] + r[3], 0xFF000000 | rgb);
            g.outline(r[0], r[1], r[2], r[3], i == hovered && can ? 0xFFFFFFFF : 0xFF000000 | rgb);
            int face = r[3] - 20;
            PlayerInfo own = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(c.name);
            PlayerInfo info = own != null ? own : c.info;
            if (info != null) {
                PlayerFaceExtractor.extractRenderState(g, info.getSkin(), r[0] + 12, r[1] + 10, face);
            }
            int tx = r[0] + 20 + face;
            int room = r[0] + r[2] - tx - 6;
            float scale = Math.min(1.6F, room / (float) Math.max(1, mc.font.width(c.name)));
            g.pose().pushMatrix();
            g.pose().translate(tx, r[1] + 14);
            g.pose().scale(scale, scale);
            g.text(mc.font, c.name, 0, 0, 0xFF000000 | rgb);
            g.pose().popMatrix();
            g.text(mc.font, c.dead ? "\u00a7cDEAD" : c.cls.isEmpty() ? "\u00a77?" : "\u00a7f" + c.cls, tx, r[1] + 32, 0xFFFFFFFF);
            String where = c.dead ? "" : c.slot < 0 ? "not available" : where(mc, c.name);
            g.text(mc.font, "\u00a77" + where, tx, r[1] + 44, 0xFFFFFFFF);
            String key = "\u00a78[" + (i + 1) + "]";
            g.text(mc.font, key, r[0] + r[2] - mc.font.width(key) - 5, r[1] + r[3] - 12, 0xFFFFFFFF);
        }
    }

    private static String where(Minecraft mc, String name) {
        for (Player p : mc.level.players()) {
            if (p.getGameProfile().name().equalsIgnoreCase(name)) {
                String section = F7Devices.sectionAt(p.position());
                return (section == null ? "" : section + ", ") + Math.round(p.distanceTo(mc.player)) + " m";
            }
        }
        return "";
    }
}
