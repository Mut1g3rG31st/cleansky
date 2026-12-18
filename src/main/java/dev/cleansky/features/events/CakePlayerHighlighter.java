package dev.cleansky.features.events;

import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.scores.PlayerTeam;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cake Player Highlighter (Year 500 cake event): while you hold a cake slice, boxes every other
 * player within 10 blocks who is on the same cake team, in that team's color, through walls.
 * Port of the reference mod's CakePlayerHighlighter: same team detection for the held item (lore
 * "on the X team", then item name, then the internal id in custom data) and for players (colored
 * snowman marker in display name / team prefix+suffix / tab-list name), same colors and range.
 */
public final class CakePlayerHighlighter {
    private static final double RANGE = 10.0;
    private static final String[] SNOWMAN_MARKERS = {"\u26c4", "\u26c3"};
    private static final Pattern TEAM_MARKER = Pattern.compile("\u00a7(?<code>[0-9a-fA-F])[\u26c4\u26c3]");
    private static final Pattern COLOR_CODES = Pattern.compile("(?i)\u00a7[0-9A-FK-OR]");

    enum CakeTeam {
        PINK("SLICE_OF_STRAWBERRY_SHORTCAKE", "PINK", new String[]{"Slice of Strawberry Shortcake", "Strawberry Shortcake"}, 0xFF55FF),
        BLUE("SLICE_OF_BLUEBERRY_CAKE", "BLUE", new String[]{"Slice of Blueberry Cake", "Blueberry Cake"}, 0x5555FF),
        YELLOW("SLICE_OF_CHEESECAKE", "YELLOW", new String[]{"Slice of Cheesecake", "Cheesecake"}, 0xFFFF55),
        GREEN("SLICE_OF_GREEN_VELVET_CAKE", "GREEN", new String[]{"Slice of Green Velvet Cake", "Green Velvet Cake"}, 0x55FF55),
        RED("SLICE_OF_RED_VELVET_CAKE", "RED", new String[]{"Slice of Red Velvet Cake", "Red Velvet Cake"}, 0xFF5555);

        final String internalId;
        final String teamWord;
        final String[] displayNeedles;
        final int rgb; // box color == chat formatting color

        CakeTeam(String internalId, String teamWord, String[] displayNeedles, int rgb) {
            this.internalId = internalId;
            this.teamWord = teamWord;
            this.displayNeedles = displayNeedles;
            this.rgb = rgb;
        }
    }

    private static final Map<Integer, ChatFormatting> FORMATTING_BY_RGB = new HashMap<>();

    static {
        // Same table as the original (vanilla chat color RGB -> formatting code).
        Object[][] table = {
                {0x000000, ChatFormatting.BLACK}, {0x0000AA, ChatFormatting.DARK_BLUE},
                {0x00AA00, ChatFormatting.DARK_GREEN}, {0x00AAAA, ChatFormatting.DARK_AQUA},
                {0xAA0000, ChatFormatting.DARK_RED}, {0xAA00AA, ChatFormatting.DARK_PURPLE},
                {0xFFAA00, ChatFormatting.GOLD}, {0xAAAAAA, ChatFormatting.GRAY},
                {0x555555, ChatFormatting.DARK_GRAY}, {0x5555FF, ChatFormatting.BLUE},
                {0x55FF55, ChatFormatting.GREEN}, {0x55FFFF, ChatFormatting.AQUA},
                {0xFF5555, ChatFormatting.RED}, {0xFF55FF, ChatFormatting.LIGHT_PURPLE},
                {0xFFFF55, ChatFormatting.YELLOW}, {0xFFFFFF, ChatFormatting.WHITE}};
        for (Object[] row : table) {
            FORMATTING_BY_RGB.put((Integer) row[0], (ChatFormatting) row[1]);
        }
    }

    private CakePlayerHighlighter() {}

    public static void init() {
        WorldRender.register(frame -> {
            if (Config.get().highlightCakePlayersEnabled) {
                render(frame);
            }
        });
    }

    private static void render(WorldRender.Frame frame) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        CakeTeam held = cakeTeamFor(player.getMainHandItem());
        if (held == null) {
            return;
        }
        float r = ((held.rgb >> 16) & 0xFF) / 255.0F;
        float g = ((held.rgb >> 8) & 0xFF) / 255.0F;
        float b = (held.rgb & 0xFF) / 255.0F;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof RemotePlayer remote && !remote.getUUID().equals(player.getUUID()) && remote.isAlive()
                    && remote.distanceTo(player) <= RANGE && teamForPlayer(remote) == held) {
                Esp.box(frame, Esp.interpolatedBox(remote, 1.0F), r, g, b, 0.12F, 0.95F, true);
            }
        }
    }

    // ------------------------------------------------------------------ held item

    static CakeTeam cakeTeamFor(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        String name = clean(stack.getHoverName().getString());
        StringBuilder lore = new StringBuilder();
        ItemLore itemLore = stack.get(DataComponents.LORE);
        if (itemLore != null) {
            for (Component line : itemLore.lines()) {
                lore.append(clean(line.getString())).append(' ');
            }
        }
        String loreLower = lore.toString().toLowerCase(Locale.ROOT);
        for (CakeTeam t : CakeTeam.values()) {
            if (loreLower.contains(("on the " + t.teamWord + " team").toLowerCase(Locale.ROOT))) {
                return t;
            }
        }
        String nameLower = name.toLowerCase(Locale.ROOT);
        for (CakeTeam t : CakeTeam.values()) {
            for (String needle : t.displayNeedles) {
                if (nameLower.contains(needle.toLowerCase(Locale.ROOT))) {
                    return t;
                }
            }
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        String custom = data != null ? data.copyTag().toString().toLowerCase(Locale.ROOT) : "";
        for (CakeTeam t : CakeTeam.values()) {
            if (custom.contains(t.internalId.toLowerCase(Locale.ROOT))) {
                return t;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ other players

    private static CakeTeam teamForPlayer(RemotePlayer player) {
        List<Component> candidates = new ArrayList<>();
        candidates.add(player.getDisplayName());
        candidates.add(player.getName());
        PlayerTeam team = player.getTeam() instanceof PlayerTeam pt ? pt : null;
        Component prefix = team != null ? team.getPlayerPrefix() : null;
        Component suffix = team != null ? team.getPlayerSuffix() : null;
        if (prefix != null) candidates.add(prefix);
        if (suffix != null) candidates.add(suffix);
        if (prefix != null || suffix != null) {
            candidates.add(Component.empty().append(prefix != null ? prefix : Component.empty())
                    .append(player.getName()).append(suffix != null ? suffix : Component.empty()));
        }
        var connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection != null ? connection.getPlayerInfo(player.getUUID()) : null;
        if (info != null && info.getTabListDisplayName() != null) {
            candidates.add(info.getTabListDisplayName());
        }
        for (Component c : candidates) {
            CakeTeam t = findSnowmanColor(c, null);
            if (t == null) {
                t = teamFromFormattedText(formattedText(c));
            }
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    private static CakeTeam findSnowmanColor(Component component, Integer inherited) {
        TextColor tc = component.getStyle().getColor();
        Integer color = tc != null ? Integer.valueOf(tc.getValue()) : inherited;
        String text = component.getString();
        boolean hasMarker = false;
        for (String m : SNOWMAN_MARKERS) {
            if (text.contains(m)) {
                hasMarker = true;
                break;
            }
        }
        if (hasMarker && color != null) {
            for (CakeTeam t : CakeTeam.values()) {
                if ((t.rgb & 0xFFFFFF) == (color & 0xFFFFFF)) {
                    return t;
                }
            }
        }
        for (Component sibling : component.getSiblings()) {
            CakeTeam t = findSnowmanColor(sibling, color);
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    private static CakeTeam teamFromFormattedText(String text) {
        Matcher m = TEAM_MARKER.matcher(text);
        if (!m.find()) {
            return null;
        }
        return switch (Character.toLowerCase(m.group("code").charAt(0))) {
            case '9' -> CakeTeam.BLUE;
            case 'a' -> CakeTeam.GREEN;
            case 'c' -> CakeTeam.RED;
            case 'd' -> CakeTeam.PINK;
            case 'e' -> CakeTeam.YELLOW;
            default -> null;
        };
    }

    /** Rebuilds legacy "§x" formatting from a component tree (like the original's formattedText). */
    private static String formattedText(Component component) {
        StringBuilder sb = new StringBuilder();
        boolean wasFormatted = false;
        List<Component> parts = new ArrayList<>();
        collectParts(component, parts);
        for (Component part : parts) {
            String style = chatStyle(part.getStyle());
            if (!style.isEmpty() && (wasFormatted || !style.equals("\u00a7f"))) {
                sb.append(style);
                wasFormatted = true;
            }
            sb.append(unformattedPart(part));
            if (wasFormatted) {
                sb.append("\u00a7r");
            }
        }
        String s = sb.toString();
        if (s.endsWith("\u00a7r")) s = s.substring(0, s.length() - 2);
        if (s.startsWith("\u00a7r")) s = s.substring(2);
        return s;
    }

    private static void collectParts(Component c, List<Component> out) {
        out.add(c);
        for (Component sibling : c.getSiblings()) {
            collectParts(sibling, out);
        }
    }

    private static String unformattedPart(Component c) {
        if (c.getContents() instanceof TranslatableContents) {
            return c.getString();
        }
        return c.getContents() instanceof PlainTextContents plain ? plain.text() : "";
    }

    private static String chatStyle(Style style) {
        StringBuilder sb = new StringBuilder();
        if (style.getColor() != null) {
            ChatFormatting f = FORMATTING_BY_RGB.get(style.getColor().getValue() & 0xFFFFFF);
            if (f != null) sb.append(f);
        }
        if (style.isBold()) sb.append("\u00a7l");
        if (style.isItalic()) sb.append("\u00a7o");
        if (style.isUnderlined()) sb.append("\u00a7n");
        if (style.isStrikethrough()) sb.append("\u00a7m");
        if (style.isObfuscated()) sb.append("\u00a7k");
        return sb.toString();
    }

    private static String clean(String text) {
        return COLOR_CODES.matcher(text).replaceAll("").replace("\ufffd", "").trim();
    }
}
