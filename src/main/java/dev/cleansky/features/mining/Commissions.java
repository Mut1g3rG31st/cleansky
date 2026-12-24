package dev.cleansky.features.mining;

import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.AlertBanner;
import dev.cleansky.util.Island;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Commissions (user request, <b>not in the original</b>): your commissions from the tab list as a HUD, waypoints to the area they
 * are about and, once one is done, to the nearest emissary. Coordinates are facts taken from Skyblocker. Read-only.
 */
public final class Commissions {
    private static final Pattern LINE = Pattern.compile("^(.+): (DONE|[\\d.]+%)$");
    private static final Set<String> ISLANDS = Set.of("Dwarven Mines", "Crystal Hollows", "Mineshaft", "Glacite Mineshafts");

    record Commission(String name, String progress) {
        boolean done() {
            return progress.equals("DONE");
        }
    }

    private record Mark(String name, Vec3 pos, boolean emissary) {}

    private static final Map<String, double[][]> AREAS = new LinkedHashMap<>();
    private static final double[][] EMISSARIES = {{58, 198, -8}, {42, 134, 22}, {-72, 153, -10}, {-132, 174, -50}, {171, 150, 31}, {-37, 200, -131}, {89, 198, -92}};

    static {
        AREAS.put("Lava Springs", new double[][] {{60, 197, -15}});
        AREAS.put("Cliffside Veins", new double[][] {{40, 128, 40}});
        AREAS.put("Rampart's Quarry", new double[][] {{-100, 150, -20}});
        AREAS.put("Upper Mines", new double[][] {{-130, 174, -50}});
        AREAS.put("Royal Mines", new double[][] {{130, 154, 30}});
        AREAS.put("Glacite Walker", new double[][] {{0, 128, 150}});
        AREAS.put("Aquamarine", new double[][] {{20, 136, 370}, {-14, 132, 386}, {6, 137, 411}, {50, 117, 302}});
        AREAS.put("Onyx", new double[][] {{4, 127, 307}, {-3, 139, 434}, {77, 118, 411}, {-68, 130, 404}});
        AREAS.put("Peridot", new double[][] {{66, 144, 284}, {94, 154, 284}, {-62, 147, 303}, {-77, 119, 283}, {87, 122, 394}, {-73, 122, 456}});
        AREAS.put("Citrine", new double[][] {{-86, 143, 261}, {74, 150, 327}, {63, 137, 343}, {38, 119, 386}, {55, 150, 400}, {-45, 127, 415}, {-60, 144, 424}, {-54, 132, 410}});
    }

    private static List<Commission> list = List.of();
    private static List<Mark> marks = List.of();
    private static final Set<String> announced = new HashSet<>();
    private static int ticks;

    private Commissions() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++ticks % 10 != 0) {
                return;
            }
            boolean on = mc.player != null && ISLANDS.contains(Island.current())
                    && (Config.get().commissionHud || Config.get().commissionWaypoints || Config.get().commissionAlert);
            list = on ? read(TabList.lines()) : List.of();
            marks = on && Config.get().commissionWaypoints && Island.is("Dwarven Mines") ? marks(list, mc.player.position()) : List.of();
            alert();
        });
        MovableHud.register("commissions", "Commissions", (gw, gh) -> new int[] {4, 120, 170, 50}, (ctx, delta) -> {
            if (!Config.get().commissionHud || list.isEmpty()) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int y = 120;
            ctx.text(font, "\u00a73\u00a7lCommissions", 4, y, 0xFFFFFFFF);
            for (Commission c : list) {
                y += 10;
                ctx.text(font, (c.done() ? "\u00a7a\u2714 " : "\u00a77") + c.name + ": " + color(c) + c.progress, 4, y, 0xFFFFFFFF);
            }
        });
        WorldRender.register(f -> {
            for (Mark m : marks) {
                Esp.box(f, new AABB(m.pos.x - 0.5, m.pos.y, m.pos.z - 0.5, m.pos.x + 0.5, m.pos.y + 1, m.pos.z + 0.5),
                        m.emissary ? 0.3F : 0.2F, m.emissary ? 1F : 0.8F, m.emissary ? 0.3F : 1F, 0.25F, 1F, true, 0.03F, true);
            }
        });
        WorldText.register(() -> {
            var p = Minecraft.getInstance().player;
            List<WorldText.Text> out = new ArrayList<>();
            if (p != null) {
                for (Mark m : marks) {
                    double d = m.pos.distanceTo(p.position());
                    if (d < 6) {
                        continue;
                    }
                    out.add(WorldText.timer((m.emissary ? "\u00a7a" : "\u00a7b") + m.name + " \u00a77" + Math.round(d) + "m", m.pos.x, m.pos.y + 2, m.pos.z,
                            (float) Math.max(1.8, d / 10), 0xFFFFFFFF));
                }
            }
            return out;
        });
    }

    private static String color(Commission c) {
        if (c.done()) {
            return "\u00a7a";
        }
        double v = Double.parseDouble(c.progress.replace("%", ""));
        return v >= 66 ? "\u00a7e" : v >= 33 ? "\u00a76" : "\u00a7c";
    }

    /** The lines below "Commissions:" that look like "Mithril Miner: 35%". */
    static List<Commission> read(List<String> tab) {
        List<Commission> out = new ArrayList<>();
        int at = -1;
        for (int i = 0; i < tab.size() && at < 0; i++) {
            if (tab.get(i).trim().equals("Commissions:")) {
                at = i;
            }
        }
        for (int i = at + 1; at >= 0 && i < tab.size(); i++) {
            Matcher m = LINE.matcher(tab.get(i).trim());
            if (!m.matches()) {
                break;
            }
            out.add(new Commission(m.group(1), m.group(2)));
        }
        return out;
    }

    private static List<Mark> marks(List<Commission> all, Vec3 me) {
        List<Mark> out = new ArrayList<>();
        for (Commission c : all) {
            if (!c.done()) {
                AREAS.forEach((name, places) -> {
                    if (c.name.contains(name)) {
                        for (double[] p : places) {
                            out.add(new Mark(name, new Vec3(p[0] + 0.5, p[1], p[2] + 0.5), false));
                        }
                    }
                });
            }
        }
        if (all.stream().anyMatch(Commission::done)) {
            Vec3 best = null;
            for (double[] p : EMISSARIES) {
                Vec3 at = new Vec3(p[0] + 0.5, p[1], p[2] + 0.5);
                if (best == null || at.distanceTo(me) < best.distanceTo(me)) {
                    best = at;
                }
            }
            out.add(new Mark("Emissary", best, true));
        }
        return out.stream().distinct().toList();
    }

    private static void alert() {
        if (list.isEmpty()) {
            return; // tab list not loaded yet, or another island
        }
        for (Commission c : list) {
            if (c.done() && announced.add(c.name) && Config.get().commissionAlert) {
                AlertBanner.show("\u00a7aCommission done", "\u00a7f" + c.name, 1.2F);
            }
        }
        announced.removeIf(n -> list.stream().noneMatch(c -> c.done() && c.name.equals(n)));
    }
}
