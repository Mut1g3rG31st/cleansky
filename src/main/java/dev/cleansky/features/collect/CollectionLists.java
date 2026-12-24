package dev.cleansky.features.collect;

import dev.cleansky.Config;
import dev.cleansky.features.Extras;
import dev.cleansky.features.inventory.ItemInfo;
import dev.cleansky.features.tracker.Achievements;
import dev.cleansky.gui.ListScreen;
import dev.cleansky.gui.ListScreen.Row;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Remembers what the Bestiary, Trophy Fish and Hoppity's Collection menus show when you open them and lists what is missing (user requests,
 * <b>not in the original</b>): {@code /cs bestiary}, {@code /cs trophy}, {@code /cs rabbits}. Trophy fish also count from chat. Only
 * pages you have opened are known; menu texts from SkyHanni. Read-only.
 */
public final class CollectionLists {
    private static final Pattern PROGRESS = Pattern.compile("([\\d,.]+[kKmMbB]?)/([\\d,.]+[kKmMbB]?)$");
    private static final Pattern TROPHY_LINE = Pattern.compile("^(Bronze|Silver|Gold|Diamond) (?:\u2714 \\(([\\d,]+)\\)|\u2716)");
    private static final Pattern TROPHY_CHAT = Pattern.compile("TROPHY FISH! You caught (?:an? )?(.+) (BRONZE|SILVER|GOLD|DIAMOND)!$");
    private static final Pattern ROMAN_END = Pattern.compile(" (?:[IVXL]+|\\d+)$");
    private static final List<String> RANKS = List.of("bronze", "silver", "gold", "diamond");
    private static final String[] RANK_COLORS = {"\u00a78", "\u00a77", "\u00a76", "\u00a7b"};

    private CollectionLists() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> s) || !Config.get().collectionLists || !ScoreboardUtil.inSkyblock()) {
                return;
            }
            String title = ItemInfo.name(s.getTitle());
            if (title.contains("Bestiary") || title.startsWith("Fishing \u279c") || title.equals("Trophy Fish") || title.contains("Hoppity's Collection")) {
                int[] ticks = {0};
                ScreenEvents.afterTick(screen).register(x -> {
                    if (++ticks[0] % 20 == 10) {
                        s.getMenu().slots.stream().filter(slot -> !(slot.container instanceof Inventory) && !slot.getItem().isEmpty())
                                .forEach(slot -> read(title, slot.getItem()));
                    }
                });
            }
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            Matcher m = TROPHY_CHAT.matcher(message.getString().replaceAll("\u00a7.", "").trim());
            if (!overlay && m.find()) {
                int rank = RANKS.indexOf(m.group(2).toLowerCase(Locale.ROOT));
                Achievements.add("diamondfish", rank == 3 ? 1 : 0);
                if (Config.get().collectionLists) {
                    Extras.get().trophy.computeIfAbsent(Extras.profile() + m.group(1).trim(), k -> new int[4])[rank]++;
                    Extras.changed();
                }
            }
        });
    }

    private static void read(String title, ItemStack stack) {
        String name = ItemInfo.name(stack);
        List<String> lore = ItemInfo.lore(stack).stream().map(c -> c.getString().replaceAll("\u00a7.", "").trim()).toList();
        String key = Extras.profile() + name;
        if (title.equals("Trophy Fish")) {
            int[] n = null;
            for (String l : lore) {
                Matcher m = TROPHY_LINE.matcher(l);
                if (m.find()) {
                    n = n == null ? new int[4] : n;
                    n[RANKS.indexOf(m.group(1).toLowerCase(Locale.ROOT))] = m.group(2) == null ? 0 : Integer.parseInt(m.group(2).replace(",", ""));
                }
            }
            if (n != null) {
                Extras.get().trophy.put(key, n);
                Extras.changed();
            }
        } else if (title.contains("Hoppity's Collection")) {
            boolean missing = lore.stream().anyMatch(l -> l.startsWith("You have not found this rabbit") || l.startsWith("You cannot find this rabbit"));
            if (missing || lore.stream().anyMatch(l -> l.startsWith("Duplicates Found"))) {
                Extras.get().rabbits.put(key, !missing);
                Extras.changed();
            }
        } else {
            double[] v = new double[4];
            boolean any = false;
            for (int i = 1; i < lore.size(); i++) {
                Matcher m = PROGRESS.matcher(lore.get(i));
                int at = lore.get(i - 1).startsWith("Progress to Tier") ? 0 : lore.get(i - 1).startsWith("Overall Progress") ? 2 : -1;
                if (at >= 0 && m.find()) {
                    v[at] = number(m.group(1));
                    v[at + 1] = number(m.group(2));
                    any = true;
                }
            }
            if (any) {
                Extras.get().bestiary.put(Extras.profile() + ROMAN_END.matcher(name).replaceFirst(""), v);
                Extras.changed();
            }
        }
    }

    static double number(String s) {
        double f = switch (Character.toLowerCase(s.charAt(s.length() - 1))) {
            case 'k' -> 1e3;
            case 'm' -> 1e6;
            case 'b' -> 1e9;
            default -> 1;
        };
        return Double.parseDouble((f == 1 ? s : s.substring(0, s.length() - 1)).replace(",", "")) * f;
    }

    private static <T> List<Map.Entry<String, T>> mine(Map<String, T> all) {
        String profile = Extras.profile();
        return all.entrySet().stream().filter(e -> e.getKey().startsWith(profile)).map(e -> Map.entry(e.getKey().substring(profile.length()), e.getValue())).toList();
    }

    private static List<Row> empty(List<Row> rows, String what) {
        return rows.isEmpty() ? List.of(new Row(null, "\u00a77Nothing known yet", "\u00a78Turn on \"Remember collections\" and open " + what, "", null)) : rows;
    }

    public static void openBestiary() {
        ListScreen.open("Bestiary", "Fewest kills to the next tier first. Known: the pages you have opened.", () -> {
            List<Map.Entry<String, double[]>> all = new ArrayList<>(mine(Extras.get().bestiary));
            all.removeIf(e -> e.getValue()[1] <= e.getValue()[0]);
            all.sort((a, b) -> Double.compare(a.getValue()[1] - a.getValue()[0], b.getValue()[1] - b.getValue()[0]));
            return empty(all.stream().map(e -> {
                double[] v = e.getValue();
                return new Row(null, "\u00a7f" + e.getKey(), v[3] > 0 ? "\u00a77to the maximum: " + String.format(Locale.ROOT, "%,.0f", v[3] - v[2]) : "",
                        "\u00a7e" + String.format(Locale.ROOT, "%,.0f", v[1] - v[0]) + " kills", null);
            }).toList(), "/be");
        });
    }

    public static void openTrophy() {
        ListScreen.open("Trophy fish", "Known from Odger's menu and from what you catch.", () -> empty(mine(Extras.get().trophy).stream().sorted((a, b) -> have(a.getValue()) - have(b.getValue())).map(e -> {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                s.append(e.getValue()[i] > 0 ? RANK_COLORS[i] + e.getValue()[i] : "\u00a7c\u2716").append(i < 3 ? " \u00a78/ " : "");
            }
            return new Row(null, (have(e.getValue()) == 4 ? "\u00a7a" : "\u00a7f") + e.getKey(), "", s.toString(), null);
        }).toList(), "Odger's trophy fish menu"));
    }

    private static int have(int[] n) {
        int c = 0;
        for (int i : n) {
            c += i > 0 ? 1 : 0;
        }
        return c;
    }

    public static void openRabbits() {
        ListScreen.open("Missing rabbits", "Known: the pages of Hoppity's Collection you have opened.", () -> {
            var all = mine(Extras.get().rabbits);
            List<Row> out = new ArrayList<>();
            if (!all.isEmpty()) {
                out.add(new Row(null, "\u00a7dFound", "", "\u00a7f" + all.stream().filter(Map.Entry::getValue).count() + "/" + all.size(), null));
            }
            all.stream().filter(e -> !e.getValue()).forEach(e -> out.add(new Row(null, "\u00a7f" + e.getKey(), "", "\u00a7c\u2716", null)));
            return empty(out, "every page of Hoppity's Collection");
        });
    }
}
