package dev.cleansky.features.inventory;

import com.google.common.collect.ImmutableMultimap;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ResolvableProfile;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Item list (user request, <b>not in the original</b>; like the item list next to the inventory in NEU, which
 * SkyHanni users know): every SkyBlock item in a paged grid to the right of any inventory/chest, with a search
 * field below it. The search matches name, item ID, category and rarity (all words must match) and also
 * highlights matching items in the open inventory. Mouse wheel or the arrows turn pages; hover shows name,
 * rarity, category and ID; left-click sends {@code /viewrecipe <ID>} (Hypixel's recipe menu), the same as
 * typing it.
 *
 * <p>The list is bundled with the mod ({@code assets/cleansky/skyblock-items.json}, built once from Hypixel's
 * public item list of 20.12.2026, old 1.8 materials translated to 26.2 items, head skins kept). Nothing is
 * downloaded at runtime, so items Hypixel adds later are missing until the file is rebuilt.
 */
public final class ItemList {
    private record Entry(String id, String name, String tier, String category, String icon, String skin, int color,
                         boolean glow, String search) {}

    private static final int CELL = 18;
    private static List<Entry> all;
    private static List<Entry> filtered = List.of();
    private static String filteredFor;
    private static final java.util.Map<String, ItemStack> stacks = new java.util.HashMap<>();
    private static int page;

    private ItemList() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?>) || !enabled(screen)) {
                return;
            }
            int[] p = panel(screen);
            EditBox box = new EditBox(mc.font, p[0], p[1] + p[3] + 4, p[2], 14, Component.literal("Search items"));
            box.setMaxLength(60);
            box.setHint(Component.literal("\u00a78Search all items..."));
            box.setValue(ContainerOverlays.search);
            box.setResponder(v -> {
                ContainerOverlays.search = v;
                page = 0;
            });
            Screens.getWidgets(screen).add(box);
            ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> render(g, s, mx, my));
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> !click(s, event.x(), event.y(), event.button()));
            ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, sx, sy) -> {
                int[] q = panel(s);
                if (mx >= q[0] && mx < q[0] + q[2] && my >= q[1] - 14 && my < q[1] + q[3] && sy != 0) {
                    page += sy < 0 ? 1 : -1;
                    return false;
                }
                return true;
            });
        });
    }

    /** True when the list is on and there's room right of the container. */
    public static boolean enabled(Screen screen) {
        return Config.get().itemList && panel(screen)[2] >= CELL * 3
                && !dev.cleansky.features.dungeons.terminals.TerminalSolver.isTerminal(screen);
    }

    /** {x, y, w, h} of the grid (columns/rows rounded to whole cells). */
    private static int[] panel(Screen s) {
        int left = (s.width + 176) / 2 + 8;
        int w = Math.min(CELL * 12, s.width - left - 6);
        w -= w % CELL;
        int top = 20;
        int h = s.height - top - 26;
        h -= h % CELL;
        return new int[] {left, top, Math.max(0, w), Math.max(0, h)};
    }

    private static List<Entry> all() {
        if (all != null) {
            return all;
        }
        List<Entry> list = new ArrayList<>();
        try (InputStream in = ItemList.class.getResourceAsStream("/assets/cleansky/skyblock-items.json")) {
            if (in != null) {
                JsonArray arr = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
                for (JsonElement el : arr) {
                    JsonObject o = el.getAsJsonObject();
                    String id = o.get("id").getAsString();
                    String name = o.get("n").getAsString();
                    String tier = o.has("t") ? o.get("t").getAsString() : "";
                    String cat = o.has("c") ? o.get("c").getAsString() : "";
                    list.add(new Entry(id, name, tier, cat, o.get("i").getAsString(), o.has("s") ? o.get("s").getAsString() : null,
                            o.has("col") ? o.get("col").getAsInt() : -1, o.has("g"),
                            (name + " " + id + " " + cat.replace('_', ' ') + " " + tier.replace('_', ' ')).toLowerCase(Locale.ROOT)));
                }
            }
        } catch (Exception e) {
            // broken resource: empty list
        }
        all = list;
        return all;
    }

    private static List<Entry> filtered() {
        String q = ContainerOverlays.search.trim().toLowerCase(Locale.ROOT);
        if (!q.equals(filteredFor)) {
            filteredFor = q;
            if (q.isEmpty()) {
                filtered = all();
            } else {
                String[] words = q.split("\\s+");
                List<Entry> out = new ArrayList<>();
                for (Entry e : all()) {
                    boolean ok = true;
                    for (String w : words) {
                        if (!e.search().contains(w)) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) {
                        out.add(e);
                    }
                }
                filtered = out;
            }
        }
        return filtered;
    }

    private static int tierColor(String tier) {
        return switch (tier) {
            case "UNCOMMON" -> 0x55FF55;
            case "RARE" -> 0x5555FF;
            case "EPIC" -> 0xAA00AA;
            case "LEGENDARY" -> 0xFFAA00;
            case "MYTHIC" -> 0xFF55FF;
            case "DIVINE" -> 0x55FFFF;
            case "SPECIAL", "VERY_SPECIAL" -> 0xFF5555;
            case "ULTIMATE", "ADMIN" -> 0xAA0000;
            default -> 0xFFFFFF;
        };
    }

    private static ItemStack stack(Entry e) {
        return stacks.computeIfAbsent(e.id(), k -> {
            var item = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(e.icon()));
            ItemStack st = new ItemStack(item == Items.AIR ? Items.PAPER : item);
            st.set(DataComponents.CUSTOM_NAME, Component.literal(e.name()).withColor(tierColor(e.tier())));
            if (e.skin() != null) {
                // the texture value is passed on as-is (no decoding), like a head in any SkyBlock menu
                UUID uuid = UUID.nameUUIDFromBytes(e.id().getBytes(StandardCharsets.UTF_8));
                PropertyMap props = new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", e.skin())));
                st.set(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(uuid, "cleansky", props)));
            }
            if (e.color() >= 0) {
                st.set(DataComponents.DYED_COLOR, new DyedItemColor(e.color()));
            }
            if (e.glow()) {
                st.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            }
            return st;
        });
    }

    private static int pages(int[] p) {
        int perPage = Math.max(1, (p[2] / CELL) * (p[3] / CELL));
        return Math.max(1, (filtered().size() + perPage - 1) / perPage);
    }

    private static void render(GuiGraphicsExtractor g, Screen s, int mx, int my) {
        int[] p = panel(s);
        if (p[2] < CELL * 3) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        List<Entry> list = filtered();
        int cols = p[2] / CELL;
        int rows = p[3] / CELL;
        int perPage = cols * rows;
        int pages = pages(p);
        page = Math.floorMod(page, pages);
        g.fill(p[0] - 3, p[1] - 16, p[0] + p[2] + 3, p[1] + p[3] + 3, 0xA0101014);
        String head = "\u00a77<  \u00a7f" + (page + 1) + "\u00a77/" + pages + "  >   \u00a78" + list.size() + " items";
        g.text(mc.font, head, p[0], p[1] - 12, 0xFFFFFFFF);
        Entry hovered = null;
        int start = page * perPage;
        for (int i = start; i < Math.min(list.size(), start + perPage); i++) {
            int x = p[0] + ((i - start) % cols) * CELL;
            int y = p[1] + ((i - start) / cols) * CELL;
            Entry e = list.get(i);
            boolean hot = mx >= x && mx < x + CELL && my >= y && my < y + CELL;
            if (hot) {
                g.fill(x, y, x + CELL, y + CELL, 0x60FFFFFF);
                hovered = e;
            }
            g.item(stack(e), x + 1, y + 1);
        }
        if (hovered != null) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal(hovered.name()).withColor(tierColor(hovered.tier())));
            if (!hovered.tier().isEmpty() || !hovered.category().isEmpty()) {
                tip.add(Component.literal((hovered.tier().replace('_', ' ') + " " + hovered.category().replace('_', ' ')).trim())
                        .withColor(tierColor(hovered.tier())));
            }
            tip.add(Component.literal("\u00a78" + hovered.id()));
            tip.add(Component.literal("\u00a7eClick: view recipe"));
            g.setComponentTooltipForNextFrame(mc.font, tip, mx, my);
        }
    }

    /** True = the click was on the list (handled, don't pass it on). */
    private static boolean click(Screen s, double mx, double my, int button) {
        int[] p = panel(s);
        if (p[2] < CELL * 3) {
            return false;
        }
        if (my >= p[1] - 14 && my < p[1] - 2 && mx >= p[0] && mx < p[0] + 60) {
            page += mx < p[0] + 14 ? -1 : 1;
            return true;
        }
        if (mx < p[0] || mx >= p[0] + p[2] || my < p[1] || my >= p[1] + p[3]) {
            return false;
        }
        int cols = p[2] / CELL;
        int idx = page * cols * (p[3] / CELL) + (int) ((my - p[1]) / CELL) * cols + (int) ((mx - p[0]) / CELL);
        List<Entry> list = filtered();
        Minecraft mc = Minecraft.getInstance();
        if (idx >= 0 && idx < list.size() && button == 0 && mc.getConnection() != null) {
            mc.getConnection().sendCommand("viewrecipe " + list.get(idx).id());
        }
        return true;
    }
}
