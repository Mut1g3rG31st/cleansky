package dev.cleansky.features.prices;

import dev.cleansky.Config;
import dev.cleansky.features.Extras;
import dev.cleansky.features.inventory.ItemInfo;
import dev.cleansky.features.inventory.StorageSearch;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What you own as far as the mod has seen it: inventory, remembered storage ({@link StorageSearch}) and sacks (read when you open them). */
final class Stock {
    private static final Pattern STORED = Pattern.compile("^Stored: ([\\d.,]+)([kKmMbB]?)/");

    private Stock() {}

    static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> s && s.getTitle().getString().replaceAll("\u00a7.", "").trim().endsWith("Sack") && ScoreboardUtil.inSkyblock()) {
                int[] ticks = {0};
                ScreenEvents.afterTick(screen).register(x -> {
                    if (Config.get().storageSearch && ++ticks[0] % 20 == 10) {
                        readSack(s);
                    }
                });
            }
        });
    }

    private static void readSack(AbstractContainerScreen<?> s) {
        for (var slot : s.getMenu().slots) {
            if (slot.container instanceof Inventory || slot.getItem().isEmpty()) {
                continue;
            }
            for (Component line : ItemInfo.lore(slot.getItem())) {
                Matcher m = STORED.matcher(line.getString().replaceAll("\u00a7.", "").trim());
                String id = m.find() ? id(slot.getItem()) : null;
                if (id != null) {
                    double factor = switch (m.group(2).toLowerCase(Locale.ROOT)) {
                        case "k" -> 1e3;
                        case "m" -> 1e6;
                        case "b" -> 1e9;
                        default -> 1;
                    };
                    Extras.get().sacks.put(Extras.profile() + id, Double.parseDouble(m.group(1).replace(",", "")) * factor);
                    Extras.changed();
                }
            }
        }
    }

    private static String id(ItemStack stack) {
        String byName = ItemPrices.names().get(ItemInfo.name(stack).toLowerCase(Locale.ROOT));
        return byName != null ? byName : ItemPrices.rawId(stack).isEmpty() ? null : ItemPrices.rawId(stack);
    }

    static Map<String, Double> all() {
        Map<String, Double> out = new HashMap<>();
        StorageSearch.counts().forEach((id, n) -> out.merge(id, (double) n, Double::sum));
        String profile = Extras.profile();
        Extras.get().sacks.forEach((k, n) -> {
            if (k.startsWith(profile)) {
                out.merge(k.substring(profile.length()), n, Double::sum);
            }
        });
        var p = Minecraft.getInstance().player;
        if (p != null) {
            for (ItemStack s : p.getInventory()) {
                String id = s.isEmpty() ? "" : ItemPrices.rawId(s);
                if (!id.isEmpty()) {
                    out.merge(id, (double) s.getCount(), Double::sum);
                }
            }
        }
        return out;
    }
}
