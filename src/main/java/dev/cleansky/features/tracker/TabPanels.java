package dev.cleansky.features.tracker;

import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.AlertBanner;
import dev.cleansky.util.Island;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parts of the tab list as HUDs of their own (user request, <b>not in the original</b>): pests, Jacob's contest, powder with the amount
 * per hour, frozen corpses in a mineshaft; plus alerts for a new pest, a ready pest cooldown and a found mineshaft. Each part has
 * to be turned on in Hypixel's {@code /widgets}. Read-only.
 */
public final class TabPanels {
    private static final Pattern PEST = Pattern.compile("^(?:Alive|Infested Plots|Plots|Spray|Repellent|Bonus(?: Pest Chance)?|Cooldown): .+");
    private static final Pattern CONTEST = Pattern.compile("^[\u25cb\u2618\u272a\u2022] ?.+|^(?:BRONZE|SILVER|GOLD|PLATINUM|DIAMOND) with .+|^Collected .+", Pattern.CASE_INSENSITIVE);
    private static final Pattern POWDER = Pattern.compile("^(Mithril|Gemstone|Glacite): ([\\d,]+)$");
    private static final Pattern CORPSE = Pattern.compile("^(Lapis|Umber|Tungsten|Vanguard): (LOOTED|NOT LOOTED)$");
    private static final Pattern PEST_CHAT = Pattern.compile("^(?:GROSS|EWW|YUCK)! .*Pests? ha(?:s|ve) (?:appeared|spawned) in (.+)!$");

    private record Panel(String title, String header, Pattern line, BooleanSupplier on, BooleanSupplier where) {}

    private static final Map<Panel, List<String>> shown = new HashMap<>();
    /** Powder -> first value and time of this session, last value. */
    private static final Map<String, double[]> powder = new HashMap<>();
    private static boolean wasReady = true;
    private static int ticks;

    private TabPanels() {}

    public static void init() {
        add("pests", new Panel("\u00a72\u00a7lPests", "Pests:", PEST, () -> Config.get().pestHud, () -> Island.is("Garden")), 4, 4);
        add("contest", new Panel("\u00a7e\u00a7lJacob's Contest", "Jacob's Contest", CONTEST, () -> Config.get().contestHud, () -> true), 160, 4);
        add("powder", new Panel("\u00a75\u00a7lPowder", "Powders:", POWDER, () -> Config.get().powderHud,
                () -> Island.is("Dwarven Mines") || Island.is("Crystal Hollows")), 4, 60);
        add("corpses", new Panel("\u00a7b\u00a7lCorpses", "Frozen Corpses:", CORPSE, () -> Config.get().corpseHud, () -> true), 4, 4);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++ticks % 10 == 0 && mc.player != null) {
                List<String> tab = TabList.lines();
                shown.replaceAll((p, old) -> p.on.getAsBoolean() && p.where.getAsBoolean() ? read(p, tab) : List.of());
                if (Config.get().pestAlert && Island.is("Garden")) {
                    cooldown(tab);
                }
            }
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                onChat(message.getString().replaceAll("\u00a7.", "").trim());
            }
        });
    }

    private static void add(String id, Panel p, int x, int y) {
        shown.put(p, List.of());
        MovableHud.register(id, p.title.replaceAll("\u00a7.", ""), (gw, gh) -> new int[] {x, y, 150, 50}, (ctx, delta) -> {
            List<String> lines = shown.get(p);
            if (!lines.isEmpty()) {
                var font = Minecraft.getInstance().font;
                for (int i = 0; i < lines.size(); i++) {
                    ctx.text(font, lines.get(i), x, y + i * 10, 0xFFFFFFFF);
                }
            }
        });
    }

    /** The header and the matching lines below it. */
    private static List<String> read(Panel p, List<String> tab) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < tab.size(); i++) {
            String head = tab.get(i).trim();
            if (!head.startsWith(p.header)) {
                continue;
            }
            String more = head.substring(p.header.length()).replaceFirst("^:", "").trim();
            out.add(p.title + (more.isEmpty() ? "" : " \u00a7f" + more));
            for (int j = i + 1; j < tab.size() && p.line.matcher(tab.get(j).trim()).matches(); j++) {
                out.add(format(p, tab.get(j).trim()));
            }
            break;
        }
        return out.size() < 2 && !p.header.startsWith("Jacob") ? List.of() : out;
    }

    private static String format(Panel p, String line) {
        if (p.line == CORPSE) {
            return line.endsWith(": LOOTED") ? "\u00a78" + line : "\u00a7f" + line.replace(": NOT LOOTED", ": \u00a7aopen");
        }
        if (p.line != POWDER) {
            int c = line.indexOf(": ");
            return c < 0 ? "\u00a7f" + line : "\u00a77" + line.substring(0, c + 2) + "\u00a7f" + line.substring(c + 2);
        }
        Matcher m = POWDER.matcher(line);
        m.matches();
        double v = Double.parseDouble(m.group(2).replace(",", ""));
        long now = System.currentTimeMillis();
        double[] s = powder.computeIfAbsent(m.group(1), k -> new double[] {v, now, v});
        if (v < s[2]) {
            s[0] = v; // spent in the Heart of the Mountain
            s[1] = now;
        }
        s[2] = v;
        double hours = (now - s[1]) / 3_600_000;
        return "\u00a77" + m.group(1) + ": \u00a7f" + m.group(2) + (v > s[0] && hours > 0.01
                ? " \u00a7a+" + String.format(Locale.ROOT, "%,.0f", (v - s[0]) / hours) + "/h" : "");
    }

    private static void cooldown(List<String> tab) {
        for (String l : tab) {
            if (l.trim().startsWith("Cooldown: ")) {
                boolean ready = l.contains("READY");
                if (ready && !wasReady) {
                    AlertBanner.show("\u00a7aPests ready", "\u00a77A new pest can spawn", 1.2F);
                }
                wasReady = ready;
                return;
            }
        }
    }

    static void onChat(String text) {
        Matcher m = PEST_CHAT.matcher(text);
        if (Config.get().pestAlert && m.matches()) {
            AlertBanner.show("\u00a72Pest", "\u00a7f" + m.group(1), 0.8F);
        } else if (Config.get().corpseHud && text.contains("Glacite Mineshaft") && text.startsWith("WOW!")) {
            AlertBanner.show("\u00a7bMineshaft", "\u00a77The portal closes soon", 1.4F);
        }
    }
}
