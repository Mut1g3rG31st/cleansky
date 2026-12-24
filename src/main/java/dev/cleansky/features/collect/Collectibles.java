package dev.cleansky.features.collect;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.Extras;
import dev.cleansky.features.tracker.Achievements;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.render.Markers;
import dev.cleansky.util.AlertBanner;
import dev.cleansky.util.Island;
import dev.cleansky.util.ScoreboardUtil;
import dev.cleansky.util.SkyblockTime;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fairy souls, Spider's Den relics and Hoppity eggs as waypoints that go away once found, and a HUD with the six daily eggs (user requests,
 * <b>not in the original</b>). The game doesn't tell which ones you already had: {@code /cs souls island} marks all here as found,
 * {@code /cs souls reset} shows them again. Coordinates from the NotEnoughUpdates-REPO and SkyHanni-REPO (both MIT). Read-only.
 */
public final class Collectibles {
    private static final Pattern EGG = Pattern.compile("^HOPPITY'S HUNT You found a Chocolate (\\S+) Egg .+!$");
    private static final Pattern EGG_DONE = Pattern.compile("^You have already collected this Chocolate (\\S+) Egg!.*");
    private static final int RANGE = 160;

    /** Hour it appears at; Brunch, Dejeuner and Supper every other day, starting with the second of the year. */
    private record Meal(String name, String color, int hour, boolean even) {}

    private static final List<Meal> MEALS = List.of(new Meal("Breakfast", "\u00a76", 7, false), new Meal("Lunch", "\u00a79", 14, false), new Meal("Dinner", "\u00a7a", 21, false),
            new Meal("Brunch", "\u00a76", 7, true), new Meal("D\u00e9jeuner", "\u00a79", 14, true), new Meal("Supper", "\u00a7a", 21, true));

    private static JsonObject data;
    private static List<Markers.Mark> marks = List.of();
    private static int ticks;
    private static long lastCheck;

    private Collectibles() {}

    public static void init() {
        Markers.register(() -> marks);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++ticks % 10 != 0) {
                return;
            }
            marks = mc.player == null ? List.of() : marks(mc.player.position());
            if (Config.get().eggAlert && mc.player != null && ScoreboardUtil.inSkyblock()) {
                long now = System.currentTimeMillis();
                for (Meal m : MEALS) {
                    if (lastCheck != 0 && SkyblockTime.spring(now) && spawn(m, now, false) > lastCheck) {
                        AlertBanner.show(m.color + m.name + " Egg", "\u00a77A new Hoppity egg", 1.3F);
                    }
                }
                lastCheck = now;
            }
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                onChat(message.getString().replaceAll("\u00a7.", "").trim());
            }
        });
        MovableHud.register("eggs", "Hoppity eggs", (gw, gh) -> new int[] {gw - 124, 4, 120, 70}, (ctx, delta) -> {
            long now = System.currentTimeMillis();
            if (!Config.get().eggHud || !ScoreboardUtil.inSkyblock() || !SkyblockTime.spring(now)) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int x = ctx.guiWidth() - 124;
            int y = 4;
            ctx.text(font, "\u00a7d\u00a7lHoppity eggs", x, y, 0xFFFFFFFF);
            for (Meal m : MEALS) {
                y += 10;
                long found = Extras.get().eggs.getOrDefault(Extras.profile() + m.name, 0L);
                long next = (spawn(m, now, true) - now) / 1000;
                ctx.text(font, m.color + m.name + ": " + (found < spawn(m, now, false) ? "\u00a7athere" : "\u00a77" + next / 60 + "m " + next % 60 + "s"), x, y, 0xFFFFFFFF);
            }
        });
    }

    /** Last (or next) time this egg appears, in real time. */
    static long spawn(Meal m, long now, boolean next) {
        long day = SkyblockTime.day(now);
        for (long d = next ? day : day + 1; ; d += next ? 1 : -1) {
            long at = SkyblockTime.EPOCH + d * SkyblockTime.DAY + m.hour * SkyblockTime.HOUR;
            if (Math.floorMod(d, 2L) == 1 == m.even && (next ? at > now : at <= now)) {
                return at;
            }
        }
    }

    private static List<BlockPos> places(String kind) {
        if (data == null) {
            try (var in = new InputStreamReader(Collectibles.class.getResourceAsStream("/assets/cleansky/collect.json"), StandardCharsets.UTF_8)) {
                data = JsonParser.parseReader(in).getAsJsonObject();
            } catch (Exception e) {
                throw new IllegalStateException("Broken built-in collect.json", e);
            }
        }
        List<BlockPos> out = new ArrayList<>();
        var here = data.getAsJsonObject(kind).getAsJsonArray(Island.current());
        if (here != null) {
            here.forEach(e -> out.add(new BlockPos(e.getAsJsonArray().get(0).getAsInt(), e.getAsJsonArray().get(1).getAsInt(), e.getAsJsonArray().get(2).getAsInt())));
        }
        return out;
    }

    private static Set<String> found(String kind) {
        return Extras.get().found.computeIfAbsent(Extras.profile() + kind + ":" + Island.current(), k -> new TreeSet<>());
    }

    private static String key(BlockPos p) {
        return p.getX() + "," + p.getY() + "," + p.getZ();
    }

    private static List<Markers.Mark> marks(Vec3 me) {
        List<Markers.Mark> out = new ArrayList<>();
        add(out, me, Config.get().soulWaypoints, "soul", "Soul", 0xFF55FF);
        add(out, me, Config.get().relicWaypoints, "relic", "Relic", 0xFFAA00);
        add(out, me, Config.get().eggWaypoints && SkyblockTime.spring(System.currentTimeMillis()), "egg", "Egg", 0x55FF55);
        return List.copyOf(out);
    }

    private static void add(List<Markers.Mark> out, Vec3 me, boolean on, String kind, String label, int rgb) {
        List<BlockPos> all = on ? places(kind) : List.of();
        if (!all.isEmpty()) {
            Set<String> found = found(kind);
            all.stream().filter(p -> !found.contains(key(p)) && p.closerToCenterThan(me, RANGE)).forEach(p -> out.add(new Markers.Mark(label, p, rgb, 4)));
        }
    }

    static void onChat(String text) {
        var p = Minecraft.getInstance().player;
        if (p == null) {
            return;
        }
        String lower = text.toLowerCase();
        if (lower.contains("fairy soul") && (text.startsWith("SOUL!") || lower.startsWith("you have already found that"))) {
            Achievements.add("souls", text.startsWith("SOUL!") ? 1 : 0);
            nearest("soul", p.position());
        } else if (text.startsWith("RELIC!") || lower.startsWith("you've already found this relic")) {
            nearest("relic", p.position());
        } else {
            Matcher m = EGG.matcher(text);
            boolean fresh = m.matches();
            if (fresh || (m = EGG_DONE.matcher(text)).matches()) {
                String meal = m.group(1);
                // Hypixel writes the name without its last letter in some lines
                MEALS.stream().filter(x -> x.name.startsWith(meal)).forEach(x -> Extras.get().eggs.put(Extras.profile() + x.name, System.currentTimeMillis()));
                Extras.changed();
                nearest("egg", p.position());
            }
        }
    }

    private static void nearest(String kind, Vec3 me) {
        places(kind).stream().filter(b -> b.closerToCenterThan(me, 10)).min(Comparator.comparingDouble(b -> b.distToCenterSqr(me))).ifPresent(b -> {
            found(kind).add(key(b));
            Extras.changed();
        });
    }

    /** /cs souls */
    public static void command(String action) {
        for (String kind : List.of("soul", "relic", "egg")) {
            List<BlockPos> all = places(kind);
            if (all.isEmpty()) {
                continue;
            }
            if (action.equals("island") && !kind.equals("egg")) {
                all.forEach(b -> found(kind).add(key(b)));
            } else if (action.equals("reset")) {
                found(kind).clear();
            }
            Chat.info("\u00a77" + Island.current() + ", " + kind + "s found: \u00a7f" + found(kind).size() + "/" + all.size());
        }
        Extras.changed();
    }
}
