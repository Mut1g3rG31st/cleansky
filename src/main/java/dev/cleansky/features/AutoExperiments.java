package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.gui.ThemedButton;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Experimentation Table solvers, copied from the reference mod's autoexperiments package
 * (SolverManager, CycleBasedChrono, UltrasequencerSolver): same menu titles, same slot numbers
 * (cycle counter in slot 4, mode item in slot 49, board 10-42 / 0-44), same terracotta-to-glass
 * mapping and same "remember while showing, click while clock" logic.
 *
 * The on/off button and tick-delay control that the original adds to the "Stakes" screens through a
 * mixin are added here with Fabric's Screens.getWidgets instead (no mixin needed).
 */
public final class AutoExperiments {
    private static final List<String> STAKES_TITLES = List.of("Chronomatron \u279c Stakes", "Ultrasequencer \u279c Stakes");

    private static final Map<Item, Item> TERRACOTTA_TO_GLASS = Map.of(
            Items.DYED_TERRACOTTA.red(), Items.STAINED_GLASS.red(),
            Items.DYED_TERRACOTTA.orange(), Items.STAINED_GLASS.orange(),
            Items.DYED_TERRACOTTA.yellow(), Items.STAINED_GLASS.yellow(),
            Items.DYED_TERRACOTTA.lime(), Items.STAINED_GLASS.lime(),
            Items.DYED_TERRACOTTA.green(), Items.STAINED_GLASS.green(),
            Items.DYED_TERRACOTTA.cyan(), Items.STAINED_GLASS.cyan(),
            Items.DYED_TERRACOTTA.lightBlue(), Items.STAINED_GLASS.lightBlue(),
            Items.DYED_TERRACOTTA.blue(), Items.STAINED_GLASS.blue(),
            Items.DYED_TERRACOTTA.purple(), Items.STAINED_GLASS.purple(),
            Items.DYED_TERRACOTTA.pink(), Items.STAINED_GLASS.pink());

    // Chronomatron state
    private static final List<Item> chronoClicks = new ArrayList<>();
    private static boolean glintFound;
    private static int glintFoundAt = -1;
    private static int lastCycle;
    private static Item lastModeItem;

    // Ultrasequencer state
    private static final List<Integer> ultraClicks = new ArrayList<>();
    private static int ultraDelay;

    private AutoExperiments() {}

    public static void init() {
        ScreenEvents.BEFORE_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container)) {
                return;
            }
            String title = container.getTitle().getString();
            if (title.startsWith("Chronomatron (")) {
                ScreenEvents.afterTick(screen).register(s -> tickChronomatron(container));
            } else if (title.startsWith("Ultrasequencer (")) {
                ScreenEvents.afterTick(screen).register(s -> tickUltrasequencer(container));
            } else {
                resetAll();
            }
        });
        ScreenEvents.AFTER_INIT.register(AutoExperiments::addStakesButtons);
    }

    private static void resetAll() {
        chronoClicks.clear();
        glintFound = false;
        glintFoundAt = -1;
        ultraClicks.clear();
        ultraDelay = 0;
    }

    private static void addStakesButtons(Minecraft mc, Screen screen, int width, int height) {
        if (!(screen instanceof AbstractContainerScreen<?> container)
                || !STAKES_TITLES.contains(container.getTitle().getString())) {
            return;
        }
        int x = width / 2 + 95;
        int y = height / 2 - 80;
        ThemedButton toggle = ThemedButton.of(x, y, 150, 20, "Auto Experiments", btn -> {
            if (dev.cleansky.Settings.uiOnly()) {
                return;
            }
            Config.get().autoExperiments = !Config.get().autoExperiments;
            Config.save();
            btn.setToggled(Config.get().autoExperiments);
        });
        toggle.asToggle(Config.get().autoExperiments).risky();
        toggle.active = !dev.cleansky.Settings.uiOnly();
        ThemedButton delay = ThemedButton.of(x, y + 25, 150, 20, delayLabel(), btn -> {
            Config cfg = Config.get();
            cfg.autoExperimentsTickDelay = cfg.autoExperimentsTickDelay >= 10 ? 1 : cfg.autoExperimentsTickDelay + 1;
            Config.save();
            btn.setMessage(Component.literal(delayLabel()));
        });
        Screens.getWidgets(screen).add(toggle);
        Screens.getWidgets(screen).add(delay);
    }

    private static String delayLabel() {
        return "Tick Delay: " + Config.get().autoExperimentsTickDelay + " (click to change)";
    }

    private static boolean cursorEmpty() {
        var player = Minecraft.getInstance().player;
        return player != null && player.containerMenu.getCarried().isEmpty();
    }

    private static boolean click(AbstractContainerMenu menu, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.player == null) {
            return false;
        }
        mc.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.PICKUP, mc.player);
        return true;
    }

    private static void tickChronomatron(AbstractContainerScreen<?> screen) {
        if (!Config.get().autoExperiments) {
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        if (menu.slots.size() <= 49) {
            return;
        }
        int cycle = menu.getSlot(4).getItem().getCount();
        Item modeItem = menu.getSlot(49).getItem().getItem();
        boolean showing = (cycle > 0 && modeItem == Items.GLOWSTONE) || (cycle == lastCycle && modeItem != lastModeItem);
        if (showing) {
            if (!glintFound) {
                for (int i = 10; i < 43; i++) {
                    ItemStack stack = menu.getSlot(i).getItem();
                    if (stack.hasFoil()) {
                        glintFound = true;
                        glintFoundAt = i;
                        Item glass = TERRACOTTA_TO_GLASS.get(stack.getItem());
                        if (glass != null) {
                            chronoClicks.add(glass);
                        }
                        break;
                    }
                }
            } else if (!menu.getSlot(glintFoundAt).getItem().hasFoil()) {
                glintFound = false;
                glintFoundAt = -1;
            }
        } else if (cursorEmpty() && !chronoClicks.isEmpty()) {
            Item target = chronoClicks.get(0);
            for (int i = 10; i < 43; i++) {
                if (menu.getSlot(i).getItem().getItem() == target) {
                    if (click(menu, i)) {
                        chronoClicks.remove(0);
                    }
                    break;
                }
            }
        }
        lastCycle = cycle;
        lastModeItem = modeItem;
    }

    private static void tickUltrasequencer(AbstractContainerScreen<?> screen) {
        if (!Config.get().autoExperiments) {
            return;
        }
        if (ultraDelay > 0) {
            ultraDelay--;
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        if (menu.slots.size() <= 49) {
            return;
        }
        Item modeItem = menu.getSlot(49).getItem().getItem();
        if (modeItem == Items.GLOWSTONE) {
            for (int i = 0; i < 45; i++) {
                ItemStack stack = menu.getSlot(i).getItem();
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
                if (!id.endsWith("pane") && stack.getCount() == ultraClicks.size() + 1) {
                    ultraClicks.add(i);
                }
            }
        } else if (modeItem == Items.CLOCK && cursorEmpty() && !ultraClicks.isEmpty()) {
            if (click(menu, ultraClicks.get(0))) {
                ultraClicks.remove(0);
                ultraDelay = Config.get().autoExperimentsTickDelay;
            }
        }
    }
}
