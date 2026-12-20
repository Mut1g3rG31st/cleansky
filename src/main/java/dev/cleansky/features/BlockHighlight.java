package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.EspColor;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Block Highlight (user request, <b>not in the original</b>): {@code /cs highlight} marks the block under
 * the crosshair with a coloured box (again = remove), {@code /cs highlight <x> <y> <z>} does the same for
 * coordinates, {@code list} / {@code clear} show or remove all of them. Extras: {@code color <#RRGGBB>} and
 * {@code label <text>} for the looked-at mark, areas with {@code pos1}/{@code pos2} (looked-at corners) or
 * {@code area <x1 y1 z1 x2 y2 z2>}.
 *
 * Highlights belong to the island they were made on: the island comes from the tab list ("Area: Hub",
 * "Area: Private Island", in dungeons "Dungeon: Catacombs"); without such a line (e.g. singleplayer) the
 * world counts as "Other". Stored as "Island|x,y,z|x2,y2,z2|#color|label" (older entries "Island|x,y,z"
 * still work). Purely visual: no clicks, no packets.
 */
public final class BlockHighlight {
    private static final Pattern AREA = Pattern.compile("^(?:Area|Dungeon)\\s*:\\s*(.+)$", Pattern.CASE_INSENSITIVE);
    private static final String OTHER = "Other";
    private static String island = OTHER;
    private static int areaTicks;
    private static BlockPos pos1;

    /** One highlight: a block (a == b) or an area from a to b. Empty color = setting, empty label = none. */
    private record Mark(String island, BlockPos a, BlockPos b, String color, String label) {
        BlockPos min() {
            return new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        }

        BlockPos max() {
            return new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        }

        boolean contains(BlockPos p) {
            BlockPos lo = min();
            BlockPos hi = max();
            return p.getX() >= lo.getX() && p.getX() <= hi.getX() && p.getY() >= lo.getY() && p.getY() <= hi.getY()
                    && p.getZ() >= lo.getZ() && p.getZ() <= hi.getZ();
        }

        boolean isArea() {
            return !a.equals(b);
        }

        String encode() {
            return island + "|" + key(a) + "|" + (isArea() ? key(b) : "") + "|" + color + "|" + label.replace("|", "/");
        }

        String describe() {
            String where = isArea() ? key(a).replace(',', ' ') + " \u2192 " + key(b).replace(',', ' ') : key(a).replace(',', ' ');
            return where + " \u00a78(" + island + ")" + (label.isEmpty() ? "" : " \u00a7e\"" + label + "\"")
                    + (color.isEmpty() ? "" : " \u00a77" + color);
        }
    }

    private BlockHighlight() {}

    public static void init() {
        WorldRender.register(BlockHighlight::render);
        WorldText.register(BlockHighlight::texts);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++areaTicks >= 10) {
                areaTicks = 0;
                island = readIsland(mc);
            }
        });
    }

    /** The current island from the tab list, or "Other". */
    private static String readIsland(Minecraft mc) {
        if (mc.getConnection() == null) {
            return OTHER;
        }
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            Component d = info.getTabListDisplayName();
            if (d == null) {
                continue;
            }
            Matcher m = AREA.matcher(d.getString().replaceAll("(?i)\u00a7[0-9A-FK-OR]", "").trim());
            if (m.matches() && !m.group(1).isBlank()) {
                return m.group(1).trim();
            }
        }
        return OTHER;
    }

    // ---- commands ----

    private static BlockPos lookedAt() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            return hit.getBlockPos();
        }
        Chat.info("\u00a7cLook at a block first (or use /cs highlight <x> <y> <z>).");
        return null;
    }

    /** Toggles the block the player is looking at. */
    public static void toggleLookedAt() {
        BlockPos pos = lookedAt();
        if (pos != null) {
            toggle(pos);
        }
    }

    public static void toggle(BlockPos pos) {
        island = readIsland(Minecraft.getInstance());
        List<Mark> marks = marks();
        Mark hit = find(marks, pos);
        if (hit != null) {
            marks.remove(hit);
            save(marks);
            Chat.info("\u00a77Highlight removed: \u00a7f" + hit.describe());
            return;
        }
        Mark m = new Mark(island, pos, pos, "", "");
        marks.add(m);
        save(marks);
        Chat.info("\u00a7aHighlighted: \u00a7f" + m.describe() + offNote());
    }

    public static void color(String hex) {
        if (!EspColor.valid(hex)) {
            Chat.info("\u00a7cUse a colour like #FF5555.");
            return;
        }
        String c = hex.startsWith("#") ? hex.toUpperCase() : "#" + hex.toUpperCase();
        editLookedAt(m -> new Mark(m.island(), m.a(), m.b(), c, m.label()), "Colour set");
    }

    public static void label(String text) {
        String t = text.trim().replace("|", "/");
        editLookedAt(m -> new Mark(m.island(), m.a(), m.b(), m.color(), t), t.isEmpty() ? "Label removed" : "Label set");
    }

    /** Changes the looked-at mark; creates a single-block mark first if there is none. */
    private static void editLookedAt(java.util.function.UnaryOperator<Mark> change, String what) {
        BlockPos pos = lookedAt();
        if (pos == null) {
            return;
        }
        island = readIsland(Minecraft.getInstance());
        List<Mark> marks = marks();
        Mark old = find(marks, pos);
        if (old == null) {
            old = new Mark(island, pos, pos, "", "");
        } else {
            marks.remove(old);
        }
        Mark m = change.apply(old);
        marks.add(m);
        save(marks);
        Chat.info("\u00a7a" + what + ": \u00a7f" + m.describe() + offNote());
    }

    public static void pos1() {
        BlockPos pos = lookedAt();
        if (pos != null) {
            pos1 = pos;
            Chat.info("\u00a7aCorner 1: \u00a7f" + key(pos).replace(',', ' ') + " \u00a77- now look at the other corner: /cs highlight pos2");
        }
    }

    public static void pos2() {
        if (pos1 == null) {
            Chat.info("\u00a7cSet corner 1 first: /cs highlight pos1");
            return;
        }
        BlockPos pos = lookedAt();
        if (pos != null) {
            area(pos1, pos);
            pos1 = null;
        }
    }

    public static void area(BlockPos a, BlockPos b) {
        island = readIsland(Minecraft.getInstance());
        List<Mark> marks = marks();
        Mark m = new Mark(island, a, b, "", "");
        marks.add(m);
        save(marks);
        Chat.info("\u00a7aArea highlighted: \u00a7f" + m.describe() + offNote());
    }

    public static void list() {
        List<Mark> marks = marks();
        if (marks.isEmpty()) {
            Chat.info("\u00a77No highlighted blocks.");
            return;
        }
        Chat.info("\u00a77Highlighted blocks (" + marks.size() + "):");
        for (Mark m : marks) {
            Chat.info("\u00a7f " + m.describe());
        }
    }

    public static void clear() {
        int n = positions().size();
        positions().clear();
        Config.save();
        Chat.info("\u00a77Removed " + n + " highlight" + (n == 1 ? "" : "s") + ".");
    }

    private static String offNote() {
        return Config.get().blockHighlightEnabled ? "" : " \u00a7c(Block Highlight is off in the settings)";
    }

    // ---- storage ----

    private static Mark find(List<Mark> marks, BlockPos pos) {
        for (Mark m : marks) {
            if (m.island().equals(island) && m.contains(pos)) {
                return m;
            }
        }
        return null;
    }

    private static List<String> positions() {
        Config cfg = Config.get();
        if (cfg.blockHighlightPositions == null) {
            cfg.blockHighlightPositions = new ArrayList<>();
        }
        return cfg.blockHighlightPositions;
    }

    private static List<Mark> marks() {
        List<Mark> out = new ArrayList<>();
        for (String s : positions()) {
            Mark m = decode(s);
            if (m != null) {
                out.add(m);
            }
        }
        return out;
    }

    private static void save(List<Mark> marks) {
        List<String> list = positions();
        list.clear();
        for (Mark m : marks) {
            list.add(m.encode());
        }
        Config.save();
    }

    private static String key(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    private static BlockPos pos(String s) {
        String[] p = s.split(",");
        return new BlockPos(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()));
    }

    /** Parses a stored mark; null for entries without island (very first version) or broken ones. */
    private static Mark decode(String s) {
        String[] p = s.split("\\|", -1);
        if (p.length < 2) {
            return null;
        }
        try {
            BlockPos a = pos(p[1]);
            BlockPos b = p.length > 2 && !p[2].isBlank() ? pos(p[2]) : a;
            String color = p.length > 3 ? p[3] : "";
            String label = p.length > 4 ? p[4] : "";
            return new Mark(p[0], a, b, color, label);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- drawing ----

    private static List<Mark> visible() {
        Config cfg = Config.get();
        if (!cfg.blockHighlightEnabled || Minecraft.getInstance().level == null || positions().isEmpty()) {
            return List.of();
        }
        List<Mark> out = new ArrayList<>();
        for (Mark m : marks()) {
            if (m.island().equals(island)) {
                out.add(m);
            }
        }
        return out;
    }

    private static void render(WorldRender.Frame frame) {
        Config cfg = Config.get();
        for (Mark m : visible()) {
            int rgb = EspColor.rgb(m.color().isEmpty() ? cfg.blockHighlightColor : m.color());
            float r = (rgb >> 16 & 0xFF) / 255F;
            float g = (rgb >> 8 & 0xFF) / 255F;
            float b = (rgb & 0xFF) / 255F;
            BlockPos lo = m.min();
            BlockPos hi = m.max();
            AABB box = new AABB(lo.getX(), lo.getY(), lo.getZ(), hi.getX() + 1, hi.getY() + 1, hi.getZ() + 1);
            Esp.box(frame, box, r, g, b, m.isArea() ? 0.12F : 0.25F, 0.9F, cfg.blockHighlightThroughWalls, 0.02F, true);
        }
    }

    private static List<WorldText.Text> texts() {
        List<WorldText.Text> out = new ArrayList<>();
        for (Mark m : visible()) {
            if (m.label().isEmpty()) {
                continue;
            }
            BlockPos lo = m.min();
            BlockPos hi = m.max();
            int rgb = EspColor.rgb(m.color().isEmpty() ? Config.get().blockHighlightColor : m.color());
            out.add(WorldText.timer(m.label(), (lo.getX() + hi.getX() + 1) / 2.0, hi.getY() + 1.5,
                    (lo.getZ() + hi.getZ() + 1) / 2.0, 1.0F, 0xFF000000 | rgb));
        }
        return out;
    }
}
