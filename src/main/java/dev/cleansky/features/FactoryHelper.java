package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.gui.ThemedButton;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adds an "Auto Upgrade" button to the Chocolate Factory menu. Modeled on the reference mod's
 * FactoryHelper: same regexes, same cost-per-CPS formula, same pick-the-cheapest-affordable-upgrade
 * logic, all plain Hypixel menu text parsing with nothing to do with the stealer code.
 *
 * One deliberate difference: the original reacts to raw network packets (ClientboundContainerSetSlotPacket
 * / ClientboundContainerSetContentPacket) via a mixin to update its numbers incrementally. This project
 * has no mixins, so instead it re-reads every slot in the menu once per tick while the "Auto Upgrade"
 * button is on. Two passes per scan: first find the Chocolate purse and the production item (so their
 * numbers are known), then compute every rabbit/coach's cost-per-CPS using those numbers - this avoids
 * a slot-ordering bug the original's single incremental pass can momentarily have.
 */
public final class FactoryHelper {
    private static final Pattern NEXT_CPS = Pattern.compile("^  \\+([\\d.,]+)x? Chocolate per second$");
    private static final Pattern CURRENT_CPS = Pattern.compile("\\+([\\d.,]+)x? Chocolate per");
    private static final Pattern CHOCOLATE_COST = Pattern.compile("^([\\d,]+) Chocolate$");
    private static final Pattern BASE_CHOCO = Pattern.compile("^Base Chocolate: ([\\d,.]+) per second$");
    private static final Pattern TOTAL_MULTIPLIER = Pattern.compile("^Total Multiplier: ([\\d,.]+)x$");
    private static final Pattern TIME_TOWER_MULTI = Pattern.compile("^ *\\+([\\d.]+)x \\(Time Tower\\)$");

    private record RabbitStat(int slot, long cpsCost, double cost) {}

    private static boolean active;
    private static int tickDelay;
    private static ThemedButton button;

    private FactoryHelper() {}

    public static void init() {
        ScreenEvents.AFTER_INIT.register(FactoryHelper::onScreenInit);
        ClientTickEvents.END_CLIENT_TICK.register(FactoryHelper::tick);
    }

    private static void onScreenInit(Minecraft mc, Screen screen, int width, int height) {
        active = false;
        tickDelay = 0;
        if (!Config.get().factoryHelper || !(screen instanceof AbstractContainerScreen<?> container)) {
            button = null;
            return;
        }
        if (!container.getTitle().getString().contains("Chocolate Factory")) {
            button = null;
            return;
        }
        ThemedButton widget = ThemedButton.of(screen.width / 2 - 86, 20, 172, 20, label(), btn -> toggle());
        widget.risky();
        button = widget;
        Screens.getWidgets(screen).add(widget);
    }

    private static void toggle() {
        active = !active;
        tickDelay = 0;
        updateButton();
    }

    private static void updateButton() {
        if (button != null) {
            button.setMessage(Component.literal(label()));
        }
    }

    private static String label() {
        return active ? "\u00a7cStop Auto Upgrade" : "Auto Upgrade";
    }

    private static void tick(Minecraft mc) {
        if (!active) {
            return;
        }
        Screen screen = mc.gui.screen();
        if (mc.player == null || mc.gameMode == null || !(screen instanceof AbstractContainerScreen<?> container)
                || !container.getTitle().getString().contains("Chocolate Factory")) {
            active = false;
            updateButton();
            return;
        }
        if (tickDelay > 0) {
            tickDelay--;
            return;
        }

        AbstractContainerMenu menu = container.getMenu();

        // Pass 1: find the current Chocolate purse and the current production rate.
        double chocolatePurse = -1;
        double currentProduction = 0;
        for (Slot slot : menu.slots) {
            if (slot.index > 53) {
                break;
            }
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || !(stack.is(Items.PLAYER_HEAD) || stack.is(Items.COCOA_BEANS))) {
                continue;
            }
            String name = stack.getHoverName().getString();
            if (name.endsWith("Chocolate")) {
                Matcher m = CHOCOLATE_COST.matcher(name.trim());
                if (m.matches()) {
                    chocolatePurse = parseNumber(m.group(1));
                }
            } else if (name.equals("Chocolate Production")) {
                currentProduction = parseProduction(lore(stack));
            }
        }
        if (chocolatePurse < 0) {
            // Purse item not visible on this page; don't guess, just wait for the next tick.
            return;
        }

        // Pass 2: find the cheapest affordable upgrade (lowest chocolate cost per extra CPS).
        RabbitStat best = null;
        for (Slot slot : menu.slots) {
            if (slot.index > 53) {
                break;
            }
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || !(stack.is(Items.PLAYER_HEAD) || stack.is(Items.COCOA_BEANS))) {
                continue;
            }
            String name = stack.getHoverName().getString();
            RabbitStat stat;
            if (name.startsWith("Coach Jack")) {
                stat = coachStat(slot.index, lore(stack), currentProduction);
            } else if (name.startsWith("Rabbit")) {
                stat = rabbitStat(slot.index, lore(stack));
            } else {
                continue;
            }
            if (stat != null && stat.cost() <= chocolatePurse && (best == null || stat.cpsCost() < best.cpsCost())) {
                best = stat;
            }
        }

        if (best != null) {
            mc.gameMode.handleContainerInput(menu.containerId, best.slot(), 0, ContainerInput.PICKUP, mc.player);
            tickDelay = ThreadLocalRandom.current().nextInt(3, 7); // 3-6 ticks, as in the reference mod
        }
    }

    private static RabbitStat coachStat(int slot, List<String> lore, double currentProduction) {
        double cost = 0;
        for (String line : lore) {
            Matcher m = CHOCOLATE_COST.matcher(line);
            if (m.matches()) {
                cost = parseNumber(m.group(1));
            }
        }
        if (cost == 0) {
            return null;
        }
        double perCps = currentProduction == 0 ? 1 : currentProduction * 0.01;
        return new RabbitStat(slot, (long) (cost / perCps), cost);
    }

    private static RabbitStat rabbitStat(int slot, List<String> lore) {
        double cost = 0;
        double nextCps = 0;
        double currentCps = 0;
        for (String line : lore) {
            Matcher costMatch = CHOCOLATE_COST.matcher(line);
            Matcher nextMatch = NEXT_CPS.matcher(line);
            Matcher currentMatch = CURRENT_CPS.matcher(line);
            if (costMatch.matches()) {
                cost = parseNumber(costMatch.group(1));
            } else if (nextMatch.matches()) {
                nextCps = parseNumber(nextMatch.group(1));
            } else if (currentMatch.find()) {
                currentCps = parseNumber(currentMatch.group(1));
            }
        }
        if (cost == 0) {
            return null;
        }
        double gain = nextCps - currentCps;
        if (gain <= 0) {
            gain = 1;
        }
        return new RabbitStat(slot, (long) (cost / gain), cost);
    }

    private static double parseProduction(List<String> lore) {
        double baseChoco = 0;
        double totalMult = 0;
        double timeTower = 0;
        for (String line : lore) {
            Matcher base = BASE_CHOCO.matcher(line);
            Matcher mult = TOTAL_MULTIPLIER.matcher(line);
            Matcher tower = TIME_TOWER_MULTI.matcher(line);
            if (base.matches()) {
                baseChoco = parseNumber(base.group(1));
            } else if (mult.matches()) {
                totalMult = parseNumber(mult.group(1));
            } else if (tower.matches()) {
                timeTower = parseNumber(tower.group(1));
            }
        }
        if (timeTower != 0) {
            totalMult -= timeTower;
        }
        return baseChoco * totalMult;
    }

    private static double parseNumber(String withCommas) {
        try {
            return Double.parseDouble(withCommas.replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static List<String> lore(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) {
            return List.of();
        }
        List<String> lines = new ArrayList<>(lore.lines().size());
        for (Component line : lore.lines()) {
            lines.add(line.getString());
        }
        return lines;
    }
}
