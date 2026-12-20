package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.util.ItemTooltips;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Party Finder list (user request, <b>not in the original</b>): while Hypixel's "Party Finder" menu is open, all
 * parties of the current page are shown as a clear list left of the menu: leader, floor, members with class and
 * level, missing classes, requirements and the note. Green bar = you can join, red = you can't ("Requires ...").
 * Hover a row for the party's real tooltip; a click clicks that party's slot in the menu (the same single click you'd
 * do yourself, nothing more). Paging, filters and refresh stay in Hypixel's menu. Read-only parsing of the item lore,
 * lore formats like SkyHanni's DungeonFinderFeatures.
 */
public final class PartyFinderList {
    private record Member(String name, String cls, int level) {}
    private record Party(int slot, ItemStack stack, String leader, String floor, String note, List<Member> members,
                         List<String> requirements, boolean canJoin) {}

    private static final Pattern PARTY_NAME = Pattern.compile("^(?<leader>.+)'s Party$");
    private static final Pattern MEMBER = Pattern.compile("^ (?<name>[^:]+): (?<cls>\\w+) \\(.*?(?<level>\\d+).*?\\)$");
    private static final Pattern FLOOR = Pattern.compile("^Floor:? (?<floor>.+)$");
    private static final Pattern DUNGEON = Pattern.compile("^Dungeon: (?<dungeon>.+)$");
    private static final Pattern NOTE = Pattern.compile("^Note: (?<note>.*)$");
    private static final Pattern REQUIRED = Pattern.compile("^(?<what>.+?) Level Required: (?<lvl>\\d+)$");
    private static final Pattern INELIGIBLE = Pattern.compile(
            "^Requires .*$|^You don't meet the requirement!$|^Complete previous floor first!$");
    private static final String[] CLASSES = {"Archer", "Berserk", "Healer", "Mage", "Tank"};
    private static final Map<String, String> CLASS_COLOR = new LinkedHashMap<>();

    static {
        CLASS_COLOR.put("Archer", "\u00a76");
        CLASS_COLOR.put("Berserk", "\u00a7c");
        CLASS_COLOR.put("Healer", "\u00a7d");
        CLASS_COLOR.put("Mage", "\u00a7b");
        CLASS_COLOR.put("Tank", "\u00a7a");
    }

    private static final int ROW = 36;
    private static int scroll;

    private PartyFinderList() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?>) || !isPartyFinder(screen)) {
                return;
            }
            scroll = 0;
            ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> render(g, (AbstractContainerScreen<?>) s, mx, my));
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) ->
                    !click((AbstractContainerScreen<?>) s, event.x(), event.y(), event.button()));
            ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, sx, sy) -> {
                int[] p = panel(s);
                if (active() && p[2] > 0 && mx >= p[0] && mx < p[0] + p[2] && my >= p[1] && my < p[1] + p[3] && sy != 0) {
                    scroll += sy < 0 ? 1 : -1;
                    return false;
                }
                return true;
            });
        });
    }

    private static boolean active() {
        return Config.get().partyFinderList;
    }

    public static boolean isPartyFinder(Screen screen) {
        return screen.getTitle().getString().replaceAll("\u00a7.", "").trim().equals("Party Finder");
    }

    /** {x, y, w, h} of the list: the room left of the menu. */
    private static int[] panel(Screen s) {
        int left = 6;
        int right = (s.width - 176) / 2 - 8;
        int w = Math.min(250, right - left);
        return new int[] {right - w, 24, w < 170 ? 0 : w, s.height - 24 - 10};
    }

    private static String clean(String s) {
        return s.replaceAll("\u00a7.", "");
    }

    private static List<Party> parties(AbstractContainerMenu menu) {
        List<Party> out = new ArrayList<>();
        int containerSlots = Math.max(0, menu.slots.size() - 36);
        for (int i = 0; i < containerSlots; i++) {
            Slot slot = menu.slots.get(i);
            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) {
                continue;
            }
            Matcher nm = PARTY_NAME.matcher(clean(stack.getHoverName().getString()).trim());
            if (!nm.matches()) {
                continue;
            }
            String dungeon = "";
            String floor = "";
            String note = "";
            List<Member> members = new ArrayList<>();
            List<String> req = new ArrayList<>();
            boolean canJoin = true;
            ItemLore lore = stack.get(DataComponents.LORE);
            if (lore != null) {
                for (Component c : lore.lines()) {
                    String l = clean(c.getString());
                    String t = l.trim();
                    Matcher m;
                    if ((m = MEMBER.matcher(l)).matches()) {
                        members.add(new Member(m.group("name").trim(), m.group("cls"), Integer.parseInt(m.group("level"))));
                    } else if ((m = DUNGEON.matcher(t)).matches()) {
                        dungeon = m.group("dungeon");
                    } else if ((m = FLOOR.matcher(t)).matches()) {
                        floor = m.group("floor");
                    } else if ((m = NOTE.matcher(t)).matches()) {
                        note = m.group("note");
                    } else if ((m = REQUIRED.matcher(t)).matches()) {
                        String what = m.group("what");
                        req.add((what.equalsIgnoreCase("Dungeon") ? "Cata" : what) + " " + m.group("lvl"));
                    } else if (INELIGIBLE.matcher(t).matches()) {
                        canJoin = false;
                    }
                }
            }
            out.add(new Party(slot.index, stack, nm.group("leader"), shortFloor(dungeon, floor), note, members, req, canJoin));
        }
        return out;
    }

    /** "Master Mode The Catacombs" + "Floor VII" -> "M7"; "Entrance" -> "E". */
    private static String shortFloor(String dungeon, String floor) {
        if (floor.isEmpty()) {
            return "?";
        }
        if (floor.toLowerCase(Locale.ROOT).contains("entrance")) {
            return "E";
        }
        String last = floor.substring(floor.lastIndexOf(' ') + 1);
        int n = roman(last);
        boolean master = dungeon.contains("Master") || dungeon.startsWith("MM");
        return (master ? "M" : "F") + (n > 0 ? n : last);
    }

    private static int roman(String s) {
        if (s.matches("\\d+")) {
            return Integer.parseInt(s);
        }
        return switch (s) {
            case "I" -> 1;
            case "II" -> 2;
            case "III" -> 3;
            case "IV" -> 4;
            case "V" -> 5;
            case "VI" -> 6;
            case "VII" -> 7;
            default -> 0;
        };
    }

    private static int visibleRows(int[] p) {
        return Math.max(1, (p[3] - 16) / ROW);
    }

    private static void render(GuiGraphicsExtractor g, AbstractContainerScreen<?> s, int mx, int my) {
        int[] p = panel(s);
        if (!active() || p[2] == 0) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        List<Party> list = parties(s.getMenu());
        int rows = visibleRows(p);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - rows)));
        int x = p[0];
        int w = p[2];
        int shownRows = Math.min(rows, Math.max(1, list.size()));
        g.fill(x - 3, p[1] - 3, x + w + 3, p[1] + 14 + shownRows * ROW + 1, 0xC0101014);
        long joinable = list.stream().filter(Party::canJoin).count();
        g.text(font, "\u00a76\u00a7lParty Finder \u00a78\u2013 \u00a7f" + list.size() + " \u00a77parties, \u00a7a" + joinable + " \u00a77joinable",
                x + 2, p[1], 0xFFFFFFFF);
        if (list.isEmpty()) {
            g.text(font, "\u00a78No parties on this page.", x + 4, p[1] + 18, 0xFFFFFFFF);
            return;
        }
        Party hovered = null;
        int y = p[1] + 14;
        for (int i = scroll; i < Math.min(list.size(), scroll + rows); i++) {
            Party party = list.get(i);
            boolean hot = mx >= x && mx < x + w && my >= y && my < y + ROW - 2;
            g.fill(x, y, x + w, y + ROW - 2, hot ? 0xE0303540 : 0xE01C1E24);
            g.fill(x, y, x + 2, y + ROW - 2, party.canJoin() ? 0xFF55FF55 : 0xFFFF5555);
            drawRow(g, font, party, x + 6, y + 2, w - 10);
            if (hot) {
                hovered = party;
            }
            y += ROW;
        }
        if (list.size() > rows) {
            g.text(font, "\u00a78" + (scroll + 1) + "-" + Math.min(list.size(), scroll + rows) + " / " + list.size() + " (scroll)",
                    x + w - font.width((scroll + 1) + "-" + Math.min(list.size(), scroll + rows) + " / " + list.size() + " (scroll)") - 2,
                    p[1], 0xFFFFFFFF);
        }
        if (hovered != null) {
            ItemTooltips.drawNow(g, font, Screen.getTooltipFromItem(Minecraft.getInstance(), hovered.stack()), mx, my);
        }
    }

    private static void drawRow(GuiGraphicsExtractor g, Font font, Party party, int x, int y, int w) {
        // line 1: floor tag, leader, member count, requirements on the right
        String floor = party.floor();
        String tag = (floor.startsWith("M") ? "\u00a7c\u00a7l" : "\u00a7e\u00a7l") + floor;
        String req = party.requirements().isEmpty() ? "" : "\u00a77" + String.join(" \u00a78\u00b7 \u00a77", party.requirements());
        String head = tag + " \u00a7f" + party.leader() + " \u00a78(" + party.members().size() + "/5)";
        g.text(font, head, x, y, 0xFFFFFFFF);
        if (!req.isEmpty()) {
            g.text(font, req, x + w - font.width(req), y, 0xFFFFFFFF);
        }
        // line 2: members as coloured class letters with level, then the missing classes
        StringBuilder sb = new StringBuilder();
        List<String> have = new ArrayList<>();
        for (Member m : party.members()) {
            String color = CLASS_COLOR.getOrDefault(m.cls(), "\u00a77");
            sb.append(color).append(m.cls().charAt(0)).append("\u00a77").append(m.level()).append(' ');
            have.add(m.cls());
        }
        List<String> missing = new ArrayList<>();
        for (String c : CLASSES) {
            if (!have.contains(c)) {
                missing.add(CLASS_COLOR.get(c) + c);
            }
        }
        if (!missing.isEmpty() && party.members().size() < 5) {
            sb.append("\u00a78\u2502 \u00a77Missing: ").append(String.join("\u00a77, ", missing));
        }
        g.text(font, fit(font, sb.toString(), w), x, y + 11, 0xFFFFFFFF);
        // line 3: the note
        String note = party.note().isBlank() ? "\u00a78(no note)" : "\u00a77\u00a7o" + party.note();
        g.text(font, fit(font, note, w), x, y + 22, 0xFFFFFFFF);
    }

    /** Cuts a formatted line to the width, with "..." at the end. */
    private static String fit(Font font, String text, int w) {
        if (font.width(text) <= w) {
            return text;
        }
        String cut = text;
        while (!cut.isEmpty() && font.width(cut + "\u00a77...") > w) {
            cut = cut.substring(0, cut.length() - 1);
            if (cut.endsWith("\u00a7")) {
                cut = cut.substring(0, cut.length() - 1);
            }
        }
        return cut + "\u00a77...";
    }

    /** True = the click was on the list. A click on a row clicks that party's slot (one normal click). */
    private static boolean click(AbstractContainerScreen<?> s, double mx, double my, int button) {
        int[] p = panel(s);
        if (!active() || p[2] == 0 || mx < p[0] || mx >= p[0] + p[2] || my < p[1] || my >= p[1] + p[3]) {
            return false;
        }
        int idx = scroll + (int) ((my - p[1] - 14) / ROW);
        List<Party> list = parties(s.getMenu());
        Minecraft mc = Minecraft.getInstance();
        if (my >= p[1] + 14 && idx >= 0 && idx < list.size() && idx < scroll + visibleRows(p) && mc.gameMode != null && mc.player != null) {
            mc.gameMode.handleContainerInput(s.getMenu().containerId, list.get(idx).slot(), button == 1 ? 1 : 0,
                    ContainerInput.PICKUP, mc.player);
        }
        return true;
    }
}
