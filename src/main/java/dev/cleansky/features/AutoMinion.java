package dev.cleansky.features;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/**
 * Minion Claimer: when you open a minion menu with coins in its hopper (slot 28, "Held Coins:" in the
 * lore), it clicks the hopper to claim them. Copied from the reference mod's AutoMinion (same slot,
 * lore text, 4-tick start delay and 8-tick cooldown). The reference mod's other file in that folder,
 * MinionType.java, was part of the account stealer and is deliberately not used.
 */
public final class AutoMinion {
    private static boolean warnedNoCoins;
    private static int claimCooldown;

    private AutoMinion() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            warnedNoCoins = false;
            claimCooldown = 4;
            if (screen instanceof AbstractContainerScreen<?> container
                    && container.getTitle().getString().contains("Minion")) {
                ScreenEvents.afterTick(screen).register(s -> tick(container));
            }
        });
    }

    private static void tick(AbstractContainerScreen<?> screen) {
        Minecraft mc = Minecraft.getInstance();
        if (!Config.get().minionAutoClaim || mc.player == null || mc.gameMode == null) {
            return;
        }
        if (claimCooldown > 0) {
            claimCooldown--;
            return;
        }
        var menu = screen.getMenu();
        if (menu.slots.size() <= 28) {
            return;
        }
        ItemStack hopper = menu.slots.get(28).getItem();
        if (!hopper.is(Items.HOPPER)) {
            return;
        }
        ItemLore lore = hopper.get(DataComponents.LORE);
        if (lore == null) {
            return;
        }
        for (Component line : lore.lines()) {
            String text = line.getString();
            int at = text.indexOf("Held Coins:");
            if (at < 0) {
                continue;
            }
            String value = text.substring(at + "Held Coins:".length()).trim().replace(",", "");
            double coins;
            try {
                coins = Double.parseDouble(value);
            } catch (NumberFormatException e) {
                coins = 0;
            }
            if (coins > 0) {
                mc.gameMode.handleContainerInput(menu.containerId, 28, 0, ContainerInput.PICKUP, mc.player);
                Chat.info("\u00a7aAutomatically claimed Minion Coins!");
                claimCooldown = 8;
            } else if (!warnedNoCoins) {
                Chat.info("\u00a7cNo coins to claim!");
                warnedNoCoins = true;
            }
            return;
        }
    }
}
