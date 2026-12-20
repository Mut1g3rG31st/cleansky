package dev.cleansky.features.dungeons;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dungeon Breaker Charges Overlay (port of the reference mod's DBDisplay): while holding the
 * DungeonBreaker, shows "⛏ &lt;charges&gt;" above the crosshair (green ≥ 14, gold ≥ 6, otherwise red),
 * read from the lore line "Charges: x/20".
 *
 * <p>Simplification: always at the original's default spot (centred, above the crosshair and attack
 * indicator); the original's movable overlay is not rebuilt.
 */
public final class DBDisplay {
    private static final Pattern CHARGES = Pattern.compile("Charges:\\s*(\\d+)/20", Pattern.CASE_INSENSITIVE);
    private static int currentCharges;
    private static boolean holding;

    private DBDisplay() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (!Config.get().dbDisplayEnabled || mc.player == null) {
                holding = false;
                return;
            }
            ItemStack stack = mc.player.getMainHandItem();
            if (!isDungeonBreaker(stack)) {
                holding = false;
                currentCharges = 0;
                return;
            }
            holding = true;
            currentCharges = charges(stack);
        });
        dev.cleansky.gui.MovableHud.register("db_display", "DungeonBreaker charges", (gw, gh) -> new int[] {gw / 2 - 25, gh / 2 - 26, 50, 12}, (ctx, delta) -> {
            if (!Config.get().dbDisplayEnabled || !holding) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            ChatFormatting color = currentCharges >= 14 ? ChatFormatting.GREEN
                    : currentCharges >= 6 ? ChatFormatting.GOLD : ChatFormatting.RED;
            Component text = Component.literal("⛏ " + currentCharges).withStyle(color);
            int attackGap = mc.options.attackIndicator().get() == AttackIndicatorStatus.CROSSHAIR ? 9 : 0;
            int x = ctx.guiWidth() / 2 - mc.font.width(text) / 2;
            int y = ctx.guiHeight() / 2 - attackGap - 4 - mc.font.lineHeight;
            ctx.text(mc.font, text, x, y, 0xFFFFFFFF);
        });
    }

    private static boolean isDungeonBreaker(ItemStack stack) {
        if (stack.isEmpty() || !BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().contains("diamond_pickaxe")) {
            return false;
        }
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        return name != null && name.getString().toLowerCase().contains("dungeonbreaker");
    }

    private static int charges(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) {
            return 0;
        }
        StringBuilder sb = new StringBuilder();
        for (Component line : lore.lines()) {
            sb.append(line.getString()).append(' ');
        }
        Matcher m = CHARGES.matcher(sb);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }
}
