package dev.cleansky.features.inventory;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads SkyBlock item details (rarity, level numbers, text) from name, lore and custom data. Read-only. */
public final class ItemInfo {
    private static final String[] RARITIES = {"VERY SPECIAL", "SPECIAL", "ULTIMATE", "DIVINE", "MYTHIC", "LEGENDARY",
            "EPIC", "RARE", "UNCOMMON", "COMMON", "ADMIN"};
    private static final int[] RARITY_RGB = {0xFF5555, 0xFF5555, 0xAA0000, 0x55FFFF, 0xFF55FF, 0xFFAA00,
            0xAA00AA, 0x5555FF, 0x55FF55, 0xFFFFFF, 0xAA0000};
    private static final Pattern PET_LEVEL = Pattern.compile("^\\[Lvl (\\d+)]");
    private static final Pattern ROMAN_END = Pattern.compile("\\s([IVXL]+)$");
    private static final Pattern TIER = Pattern.compile("Tier (\\d+)$");

    private ItemInfo() {}

    static String plain(String s) {
        return s.replaceAll("\u00a7.", "").trim();
    }

    /** Plain text of a menu title. */
    public static String name(Component title) {
        return plain(title.getString()).trim();
    }

    public static String name(ItemStack stack) {
        return plain(stack.getHoverName().getString());
    }

    public static List<Component> lore(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        return lore == null ? List.of() : lore.lines();
    }

    /** Rarity colour (RGB) from the last lore line ("LEGENDARY SWORD"), or -1. */
    public static int rarityColor(ItemStack stack) {
        List<Component> lines = lore(stack);
        for (int i = lines.size() - 1; i >= Math.max(0, lines.size() - 3); i--) {
            String l = plain(lines.get(i).getString()).toUpperCase(Locale.ROOT);
            if (l.isEmpty()) {
                continue;
            }
            for (int r = 0; r < RARITIES.length; r++) {
                if (l.startsWith(RARITIES[r]) || l.startsWith("a " + RARITIES[r]) || l.contains(" " + RARITIES[r] + " ")
                        || l.endsWith(" " + RARITIES[r])) {
                    return RARITY_RGB[r];
                }
            }
            return -1;
        }
        return -1;
    }

    /** A small number for the slot corner: book enchant level, pet level, minion tier, "Tier N"; or null. */
    public static String levelNumber(ItemStack stack) {
        String name = name(stack);
        Matcher m = PET_LEVEL.matcher(name);
        if (m.find()) {
            return m.group(1);
        }
        if (name.equals("Enchanted Book")) {
            CustomData data = stack.get(DataComponents.CUSTOM_DATA);
            if (data != null) {
                CompoundTag root = data.copyTag();
                CompoundTag ench = root.getCompoundOrEmpty("ExtraAttributes").getCompoundOrEmpty("enchantments");
                if (ench.keySet().isEmpty()) {
                    ench = root.getCompoundOrEmpty("enchantments");
                }
                if (ench.keySet().size() == 1) {
                    return String.valueOf(ench.getIntOr(ench.keySet().iterator().next(), 0));
                }
            }
            return null;
        }
        if (name.contains("Minion")) {
            m = ROMAN_END.matcher(name);
            if (m.find()) {
                return String.valueOf(roman(m.group(1)));
            }
        }
        m = TIER.matcher(name);
        return m.find() ? m.group(1) : null;
    }

    static int roman(String r) {
        int total = 0;
        int prev = 0;
        for (int i = r.length() - 1; i >= 0; i--) {
            int v = switch (r.charAt(i)) {
                case 'I' -> 1;
                case 'V' -> 5;
                case 'X' -> 10;
                case 'L' -> 50;
                default -> 0;
            };
            total += v < prev ? -v : v;
            prev = Math.max(prev, v);
        }
        return total;
    }

    /** Name + lore in lower case, for searching. */
    public static String searchText(ItemStack stack) {
        StringBuilder b = new StringBuilder(name(stack));
        for (Component line : lore(stack)) {
            b.append('\n').append(plain(line.getString()));
        }
        return b.toString().toLowerCase(Locale.ROOT);
    }
}
