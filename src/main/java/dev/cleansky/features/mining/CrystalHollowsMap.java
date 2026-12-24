package dev.cleansky.features.mining;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.gui.Theme;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.Island;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Crystal Hollows map (user request, <b>not in the original</b>): your position on a small map and the places found in this
 * lobby. A place is noted when the sidebar names it (where you entered it, not its centre), when its NPC talks to you, or when someone writes its name with
 * coordinates in chat. {@code /cs ch add <name>}, {@code /cs ch remove <name>}, {@code /cs ch clear}. Read-only, nothing is shared.
 */
public final class CrystalHollowsMap {
    private static final int SIZE = 100;
    private static final int X = 4;
    private static final int Y = 4;
    private static final double MIN = 202;
    private static final double MAX = 823;
    private static final Pattern COORDS = Pattern.compile("(?<![\\d.-])(\\d{3})[, ]+(?:y:? ?)?(\\d{2,3})[, ]+(?:z:? ?)?(\\d{3})(?![\\d.])", Pattern.CASE_INSENSITIVE);

    /** @param words how players write it @param said start of a chat line that proves you are there, or null */
    private record Place(String name, int color, List<String> words, String said) {}

    private static final List<Place> PLACES = List.of(
            new Place("Jungle Temple", 0xFFB266FF, List.of("temple", "amethyst"), "[NPC] Kalhuiki Door Guardian:"),
            new Place("Mines of Divan", 0xFF55FF55, List.of("divan", "jade"), null),
            new Place("Goblin Queen's Den", 0xFFFFAA00, List.of("queen", "amber"), null),
            new Place("Lost Precursor City", 0xFF55FFFF, List.of("city", "precursor", "sapphire"), null),
            new Place("Khazad-d\u00fbm", 0xFFFFFF55, List.of("khazad", "bal", "topaz"), null),
            new Place("Fairy Grotto", 0xFFFF77FF, List.of("fairy", "grotto"), null),
            new Place("Dragon's Lair", 0xFFFFD700, List.of("dragon", "lair"), "[NPC] Golden Dragon:"),
            new Place("King Yolkar", 0xFFFF5555, List.of("king", "yolkar"), "[NPC] King Yolkar:"),
            new Place("Odawa", 0xFFFF55AA, List.of("odawa"), "[NPC] Odawa:"),
            new Place("Xalx", 0xFF88FF88, List.of("xalx"), "[NPC] Xalx:"),
            new Place("Corleone", 0xFFFFFFFF, List.of("corleone"), null));

    private static final Map<Place, BlockPos> found = new LinkedHashMap<>();
    private static Object world;
    private static int ticks;

    private CrystalHollowsMap() {}

    private static boolean on() {
        return Config.get().crystalHollowsMap && Island.is("Crystal Hollows");
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != world) {
                world = mc.level;
                found.clear();
            }
            if (++ticks % 10 != 0 || mc.player == null || !on()) {
                return;
            }
            for (String line : ScoreboardUtil.getSidebarLines()) {
                for (Place p : PLACES) {
                    if (line.contains("\u23e3") && line.contains(p.name)) {
                        found.putIfAbsent(p, mc.player.blockPosition());
                    }
                }
            }
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && on()) {
                onChat(message.getString().replaceAll("\u00a7.", ""));
            }
        });
        MovableHud.register("crystal_hollows", "Crystal Hollows map", (gw, gh) -> new int[] {X, Y, SIZE, SIZE}, (ctx, delta) -> {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p != null && on()) {
                draw(ctx, p);
            }
        });
        WorldRender.register(f -> {
            if (on() && Config.get().crystalHollowsWaypoints) {
                found.forEach((p, pos) -> Esp.box(f, new AABB(pos), (p.color >> 16 & 255) / 255F, (p.color >> 8 & 255) / 255F, (p.color & 255) / 255F,
                        0.25F, 1F, true, 0.03F, true));
            }
        });
        WorldText.register(() -> {
            List<WorldText.Text> out = new ArrayList<>();
            LocalPlayer me = Minecraft.getInstance().player;
            if (me != null && on() && Config.get().crystalHollowsWaypoints) {
                found.forEach((p, pos) -> {
                    Vec3 at = Vec3.atCenterOf(pos);
                    double d = at.distanceTo(me.position());
                    if (d < 6) {
                        return; // you are there, it would fill the screen
                    }
                    out.add(WorldText.timer(p.name + " \u00a77" + Math.round(d) + "m", at.x, at.y + 1.5, at.z, (float) Math.max(1.8, d / 10), p.color));
                });
            }
            return out;
        });
    }

    private static boolean inside(double x, double y, double z) {
        return x >= MIN && x <= MAX && z >= MIN && z <= MAX && y >= 31 && y <= 188;
    }

    static void onChat(String text) {
        LocalPlayer me = Minecraft.getInstance().player;
        for (Place p : PLACES) {
            if (p.said != null && text.trim().startsWith(p.said) && me != null) {
                found.put(p, me.blockPosition());
                return;
            }
        }
        int colon = text.indexOf(": ");
        if (colon < 0 || text.startsWith("[NPC]")) {
            return;
        }
        String said = text.substring(colon + 2);
        Matcher m = COORDS.matcher(said);
        if (!m.find()) {
            return;
        }
        BlockPos pos = new BlockPos(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        List<String> words = List.of(said.toLowerCase(Locale.ROOT).split("[^\\p{L}]+"));
        for (Place p : PLACES) {
            if (inside(pos.getX(), pos.getY(), pos.getZ()) && p.words.stream().anyMatch(words::contains) && !found.containsKey(p)) {
                found.put(p, pos);
                Chat.info("\u00a7aNoted from chat: \u00a7f" + p.name + " \u00a77" + pos.getX() + " " + pos.getY() + " " + pos.getZ());
                return;
            }
        }
    }

    // ---- map ----

    private static int at(double v) {
        return (int) Math.round((Math.clamp(v, MIN, MAX) - MIN) / (MAX - MIN) * SIZE);
    }

    private static void draw(GuiGraphicsExtractor g, LocalPlayer me) {
        int mid = at(513);
        if (me.getY() < 64) {
            g.fill(X, Y, X + SIZE, Y + SIZE, 0xB0803010); // Magma Fields lie below everything
        } else {
            g.fill(X, Y, X + mid, Y + mid, 0xB0305A20);               // Jungle
            g.fill(X + mid, Y, X + SIZE, Y + mid, 0xB0206050);        // Mithril Deposits
            g.fill(X, Y + mid, X + mid, Y + SIZE, 0xB0806020);        // Goblin Holdout
            g.fill(X + mid, Y + mid, X + SIZE, Y + SIZE, 0xB0305080); // Precursor Remnants
        }
        g.fill(X + at(463), Y + at(463), X + at(563), Y + at(563), 0xC0905AB0); // Crystal Nucleus
        g.outline(X, Y, SIZE, SIZE, Theme.PANEL_BORDER);
        var font = Minecraft.getInstance().font;
        found.forEach((p, pos) -> {
            int px = X + at(pos.getX());
            int py = Y + at(pos.getZ());
            g.fill(px - 2, py - 2, px + 2, py + 2, 0xFF000000);
            g.fill(px - 1, py - 1, px + 1, py + 1, p.color);
            g.pose().pushMatrix();
            g.pose().translate(px, py + 3);
            g.pose().scale(0.5F, 0.5F);
            g.centeredText(font, p.name, 0, 0, p.color);
            g.pose().popMatrix();
        });
        int px = X + at(me.getX());
        int py = Y + at(me.getZ());
        double yaw = Math.toRadians(me.getYRot());
        for (int i = 1; i <= 6; i++) {
            int lx = px + (int) Math.round(-Math.sin(yaw) * i);
            int ly = py + (int) Math.round(Math.cos(yaw) * i);
            g.fill(lx, ly, lx + 1, ly + 1, 0xFFFFFFFF);
        }
        g.fill(px - 1, py - 1, px + 2, py + 2, 0xFFFF3030);
    }

    // ---- commands ----

    private static Place byName(String name) {
        String n = name.toLowerCase(Locale.ROOT).trim();
        return PLACES.stream().filter(p -> p.name.toLowerCase(Locale.ROOT).startsWith(n) || p.words.contains(n)).findFirst().orElse(null);
    }

    public static void command(String action, String name) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (action.equals("clear")) {
            found.clear();
            Chat.info("\u00a7aCrystal Hollows places cleared.");
            return;
        }
        Place p = byName(name);
        if (p == null || me == null) {
            Chat.info("\u00a7cUnknown place. \u00a77" + String.join(", ", PLACES.stream().map(Place::name).toList()));
        } else if (action.equals("remove")) {
            found.remove(p);
            Chat.info("\u00a77Removed \u00a7f" + p.name);
        } else {
            found.put(p, me.blockPosition());
            Chat.info("\u00a7aNoted \u00a7f" + p.name + " \u00a77at your position.");
        }
    }
}
