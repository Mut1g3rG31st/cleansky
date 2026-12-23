package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import dev.cleansky.features.dungeons.map.DungeonMap;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spirit Leap overlay (user request, <b>not in the original</b>): in the Spirit Leap / Infinileap menu, each
 * player head gets the colour of that player's dungeon class (from the tab list, e.g. "(Mage XL)") and the
 * class letter: Healer pink, Mage aqua, Berserk red, Archer gold, Tank green; dead players grey. Drawn by
 * {@code mixin/AbstractContainerScreenMixin}; clicking stays your own.
 *
 * <p>"Spirit Leap map" (user request, <b>not in the original</b>): the dungeon map next to that menu, with the living
 * teammates' heads and names. A click on a head clicks that player's slot in the menu (one normal click, like
 * clicking the slot yourself). In the boss room there is no map; there {@link LeapMenu} takes over.
 */
public final class LeapOverlay {
    private static final Pattern PLAYER = Pattern.compile(
            "^\\[\\d+]\\s+(?:\\[[^]]+]\\s+)?([A-Za-z0-9_]{1,16})\\b.*\\((Healer|Mage|Berserk|Archer|Tank|DEAD|EMPTY)");
    /** A dungeon party row of the tab list. */
    public record Member(String name, String cls, net.minecraft.client.multiplayer.PlayerInfo info) {}

    private static Map<String, String> classes = Map.of();
    private static List<Member> party = List.of();
    private static List<DungeonMap.Head> heads = List.of();
    private static long lastLeapClick;
    private static long readAt;

    private LeapOverlay() {}

    public static void init() {
        LeapMenu.init();
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container) || !leapTitle(screen)) {
                return;
            }
            heads = List.of();
            ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> drawMap(g, container, mx, my));
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) ->
                    event.button() != 0 || !clickMap(container, event.x(), event.y()));
        });
    }

    /** True while the leap menu shows the map (the HUD map is hidden then). */
    public static boolean mapShown() {
        return Config.get().leapMap && leapTitle(Minecraft.getInstance().gui.screen()) && DungeonMap.available()
                && layout(Minecraft.getInstance().gui.screen()) != null;
    }

    /** {x, y, cell} of the map left of the menu, or null if there's no room for it. */
    private static int[] layout(Screen s) {
        int[] dims = DungeonMap.size();
        if (s == null || dims == null) {
            return null;
        }
        int room = (s.width - 176) / 2 - 16;
        int cell = Math.min(56, Math.min(room * 10 / (dims[0] * 10 + 3), (s.height - 24) * 10 / (dims[1] * 10 + 3)));
        if (cell < 14) {
            return null;
        }
        int w = dims[0] * cell + cell / 5;
        int h = dims[1] * cell + cell / 5;
        return new int[] {(s.width - 176) / 2 - 8 - w, (s.height - h) / 2, cell};
    }

    private static void drawMap(GuiGraphicsExtractor g, AbstractContainerScreen<?> s, int mx, int my) {
        heads = List.of();
        if (!mapShown()) {
            return;
        }
        int[] l = layout(s);
        Minecraft mc = Minecraft.getInstance();
        g.nextStratum();
        heads = DungeonMap.draw(g, l[0], l[1], l[2], true);
        DungeonMap.Head hovered = headAt(mx, my);
        for (DungeonMap.Head h : heads) {
            boolean can = slotOf(s, h.name()) >= 0;
            int half = h.size() / 2 + 3;
            if (h == hovered && can) {
                g.outline(Math.round(h.x()) - half, Math.round(h.y()) - half, 2 * half, 2 * half, 0xFFFFFFFF);
            }
            int tw = mc.font.width(h.name());
            int tx = Math.max(l[0] + 1, Math.min(Math.round(h.x()) - tw / 2, l[0] + DungeonMap.size()[0] * l[2] + l[2] / 5 - tw - 1));
            int ty = Math.round(h.y()) + half;
            g.fill(tx - 1, ty - 1, tx + tw + 1, ty + 9, 0xC0000000);
            g.text(mc.font, h.name(), tx, ty, 0xFF000000 | (can ? classColor(h.cls()) : 0x777777));
        }
    }

    private static DungeonMap.Head headAt(double mx, double my) {
        DungeonMap.Head best = null;
        double bestDistance = Double.MAX_VALUE;
        for (DungeonMap.Head h : heads) {
            double d = Math.max(Math.abs(mx - h.x()), Math.abs(my - h.y()));
            if (d <= h.size() / 2.0 + 4 && d < bestDistance) {
                best = h;
                bestDistance = d;
            }
        }
        return best;
    }

    /** This player's head in the leap menu itself (not in your inventory), or -1. */
    private static int slotOf(AbstractContainerScreen<?> s, String name) {
        return heads(s).getOrDefault(name.toLowerCase(), -1);
    }

    /** Lower-case name on a head, without the rank in front ("[MVP+] Name"). */
    private static String playerName(ItemStack stack) {
        String name = stack.getHoverName().getString().replaceAll("\u00a7.", "").trim().toLowerCase();
        return name.substring(name.lastIndexOf(' ') + 1);
    }

    /** Lower-case player name -> slot of the heads in the leap menu itself. */
    static Map<String, Integer> heads(AbstractContainerScreen<?> s) {
        Map<String, Integer> out = new LinkedHashMap<>();
        List<Slot> slots = s.getMenu().slots;
        for (int i = 0; i < slots.size() - 36; i++) {
            ItemStack stack = slots.get(i).getItem();
            if (stack.is(Items.PLAYER_HEAD)) {
                out.putIfAbsent(playerName(stack), i);
            }
        }
        return out;
    }

    /** One normal left click on this slot. */
    static void click(AbstractContainerScreen<?> s, int slot) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (slot >= 0 && mc.gameMode != null && mc.player != null && now - lastLeapClick > 250) {
            lastLeapClick = now;
            mc.gameMode.handleContainerInput(s.getMenu().containerId, slot, 0, ContainerInput.PICKUP, mc.player);
        }
    }

    /** True = the click was on a head of the map. */
    private static boolean clickMap(AbstractContainerScreen<?> s, double mx, double my) {
        DungeonMap.Head h = mapShown() ? headAt(mx, my) : null;
        if (h == null) {
            return false;
        }
        click(s, slotOf(s, h.name()));
        return true;
    }

    private static boolean leapMenu(Screen screen) {
        return Config.get().leapOverlay && leapTitle(screen);
    }

    static boolean leapTitle(Screen screen) {
        if (screen == null) {
            return false;
        }
        String title = screen.getTitle().getString();
        return title.contains("Spirit Leap") || title.contains("Infinileap") || title.contains("Teleport to Player");
    }

    private static String classOf(ItemStack stack) {
        if (!stack.is(Items.PLAYER_HEAD)) {
            return null;
        }
        return classes().get(playerName(stack));
    }

    /** Lower-case player name -> dungeon class ("Healer", ..., "DEAD") from the tab list, cached 500 ms. */
    public static Map<String, String> classes() {
        read();
        return classes;
    }

    /** The dungeon party in tab-list order (you too), cached 500 ms. */
    public static List<Member> party() {
        read();
        return party;
    }

    private static void read() {
        long now = System.currentTimeMillis();
        if (now - readAt > 500) {
            readAt = now;
            Map<String, String> map = new LinkedHashMap<>();
            List<Member> members = new ArrayList<>();
            for (TabList.Row row : TabList.rows()) {
                Matcher m = PLAYER.matcher(row.line());
                if (m.find() && map.put(m.group(1).toLowerCase(), m.group(2)) == null) {
                    members.add(new Member(m.group(1), m.group(2), row.info()));
                }
            }
            classes = map;
            party = List.copyOf(members);
        }
    }

    /** RGB colour of a dungeon class, grey for dead/unknown. */
    public static int classColor(String c) {
        return switch (c) {
            case "Healer" -> 0xFF55FF;
            case "Mage" -> 0x55FFFF;
            case "Berserk" -> 0xFF5555;
            case "Archer" -> 0xFFAA00;
            case "Tank" -> 0x55FF55;
            default -> 0x555555;
        };
    }

    /** Background colour (RGB) for a slot in the leap menu, or -1. */
    public static int slotColor(Screen screen, ItemStack stack) {
        if (!leapMenu(screen)) {
            return -1;
        }
        String c = classOf(stack);
        if (c == null) {
            return -1;
        }
        return classColor(c);
    }

    /** Class letter for a slot in the leap menu, or null. */
    public static String slotLabel(Screen screen, ItemStack stack) {
        if (!leapMenu(screen)) {
            return null;
        }
        String c = classOf(stack);
        return c == null ? null : c.equals("DEAD") || c.equals("EMPTY") ? "\u00a77\u2620" : "\u00a7l" + c.charAt(0);
    }
}
