package dev.cleansky.features.inventory;

import com.mojang.blaze3d.platform.InputConstants;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.features.prices.ItemPrices;
import dev.cleansky.util.PhysicalKeys;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Two tooltip helpers (user request, <b>not in the original</b>), tooltip only:
 * <ul>
 *   <li><b>Missing enchants:</b> number of enchants that are missing or not at their highest level; with Shift the list with
 *       bazaar prices, cheapest first. Which enchants fit an item type comes from the NEU repo.</li>
 *   <li><b>Compare items:</b> while the "Compare item" key is held, the stat difference to the armor piece you wear, or for
 *       weapons and tools to the item in your hand. Read from the lore, so set bonuses and abilities aren't compared.</li>
 * </ul>
 */
public final class ItemDetails {
    private static final Pattern STAT = Pattern.compile("^([A-Z][A-Za-z ]+): ([+-]?[\\d,]+(?:\\.\\d+)?)(%?)");
    private static final List<String> NO_STATS = List.of("Mana Cost", "Cooldown", "Soulflow Cost", "Health Cost", "Bazaar", "Kills");
    private static final int MAX_LINES = 14;

    private ItemDetails() {}

    public static void init() {
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            Config c = Config.get();
            if (!c.missingEnchants && !c.itemCompare || !ScoreboardUtil.inSkyblock()) {
                return;
            }
            String id = ItemPrices.rawId(stack);
            if (id.isEmpty()) {
                return;
            }
            String type = ItemList.category(id).replace("SPADE", "SHOVEL");
            if (c.missingEnchants) {
                missing(lines, stack, type);
            }
            if (c.itemCompare && PhysicalKeys.down(KeyBinds.COMPARE_ITEM)) {
                compare(lines, stack, type);
            }
        });
    }

    private static boolean shift() {
        var window = Minecraft.getInstance().getWindow();
        return InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_SHIFT) || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_SHIFT);
    }

    private static void missing(List<Component> lines, ItemStack stack, String type) {
        List<ItemPrices.Missing> list = ItemPrices.missing(stack, type);
        if (list.isEmpty()) {
            return;
        }
        if (!shift()) {
            lines.add(Component.literal("\u00a7d" + list.size() + " enchants missing or not maxed \u00a78[Shift]"));
            return;
        }
        lines.add(Component.literal("\u00a7dMissing or not maxed:"));
        for (ItemPrices.Missing m : list.subList(0, Math.min(MAX_LINES, list.size()))) {
            lines.add(Component.literal(" \u00a77" + m.text() + (m.price() > 0 ? " \u00a7e" + ItemPrices.coins(m.price()) : "")));
        }
        if (list.size() > MAX_LINES) {
            lines.add(Component.literal(" \u00a78+" + (list.size() - MAX_LINES) + " more"));
        }
    }

    private static void compare(List<Component> lines, ItemStack stack, String type) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || type.isEmpty()) {
            return;
        }
        ItemStack mine = switch (type) {
            case "HELMET" -> mc.player.getItemBySlot(EquipmentSlot.HEAD);
            case "CHESTPLATE" -> mc.player.getItemBySlot(EquipmentSlot.CHEST);
            case "LEGGINGS" -> mc.player.getItemBySlot(EquipmentSlot.LEGS);
            case "BOOTS" -> mc.player.getItemBySlot(EquipmentSlot.FEET);
            default -> mc.player.getMainHandItem();
        };
        if (mine == stack || mine.isEmpty()) {
            lines.add(Component.literal("\u00a7bCompare: \u00a77" + (mine.isEmpty() ? "nothing to compare with" : "this is the one you use")));
            return;
        }
        Map<String, Double> a = stats(stack);
        Map<String, Double> b = stats(mine);
        lines.add(Component.literal("\u00a7bCompared to \u00a7f" + ItemInfo.name(mine) + "\u00a7b:"));
        Map<String, Double> all = new LinkedHashMap<>(b);
        all.putAll(a);
        boolean same = true;
        for (String k : all.keySet()) {
            double d = a.getOrDefault(k, 0.0) - b.getOrDefault(k, 0.0);
            if (Math.abs(d) >= 0.05) {
                same = false;
                String n = String.format(Locale.ROOT, d == Math.rint(d) ? "%+,.0f" : "%+,.1f", d);
                lines.add(Component.literal(" \u00a77" + k + ": " + (d > 0 ? "\u00a7a" : "\u00a7c") + n));
            }
        }
        if (same) {
            lines.add(Component.literal(" \u00a77same stats"));
        }
    }

    static Map<String, Double> stats(ItemStack stack) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Component line : ItemInfo.lore(stack)) {
            Matcher m = STAT.matcher(ItemInfo.plain(line.getString()));
            if (m.find() && !NO_STATS.contains(m.group(1))) {
                out.putIfAbsent(m.group(1) + (m.group(3).isEmpty() ? "" : " %"), Double.parseDouble(m.group(2).replace(",", "").replace("+", "")));
            }
        }
        return out;
    }
}
