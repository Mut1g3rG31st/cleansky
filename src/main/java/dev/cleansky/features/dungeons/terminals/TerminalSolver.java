package dev.cleansky.features.dungeons.terminals;

import dev.cleansky.Config;
import dev.cleansky.render.EspColor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.StainedGlassPaneBlock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * F7 Terminal Solvers (port of the reference mod's JynTerminalSolver logic): detects the six terminal
 * types by title and highlights the solution in the terminal window - order terminals get the 1st / 2nd /
 * 3rd colours, Rubix shows the click count per pane (negative = right-click), Melody colours the
 * target, the moving pane and the button. "Automatic Terminals" (UAYOR) clicks the solution itself with
 * the original's timing (first click after 400 ms, then 180–250 ms apart, random pick order, Melody one
 * tick after alignment) and the same mouse buttons (middle click, right-click for 3+ Rubix steps).
 *
 * <p>Like the original, "Custom terminal GUI" replaces the window with an own scalable grid ("Terminal size",
 * 100–300 %, {@link TerminalGui}); otherwise the solution is drawn over the normal window.
 * "Block wrong clicks" (user request, <b>not in the original</b>) ignores clicks on slots that aren't part of
 * the solution (order terminals: only the next number; Melody: only the current button); hold sneak to click
 * anyway. Simplification: no click prediction; the automation waits for the server's slot update.
 */
public final class TerminalSolver {
    static final class Session {
        final AbstractContainerScreen<?> screen;
        final TerminalLogic.Match match;
        final long openedAt = System.currentTimeMillis();
        DyeColor rubixGoal;
        List<TerminalLogic.Cell> cells = List.of();
        List<Integer> solution = List.of();
        TerminalLogic.Melody melody;
        // automation (AutomaticTerminalSequence)
        long nextClickAt = openedAt + 400L;
        Integer plannedSlot;
        Integer rubixSlot;
        Integer melodyAlignTarget;
        Integer melodyAlignMoving;
        long melodyClickTick;
        Integer lastMelodyButton;
        long lastMelodyClickAt = Long.MIN_VALUE;
        String waitFingerprint;
        long waitUntil;

        Session(AbstractContainerScreen<?> screen, TerminalLogic.Match match) {
            this.screen = screen;
            this.match = match;
        }
    }

    static Session session;
    private static long gameTick;

    private TerminalSolver() {}

    private static boolean typeEnabled(TerminalLogic.Type t) {
        Config c = Config.get();
        return switch (t) {
            case PANES -> c.terminalPanesEnabled;
            case RUBIX -> c.terminalRubixEnabled;
            case NUMBERS -> c.terminalNumbersEnabled;
            case STARTS_WITH -> c.terminalStartsWithEnabled;
            case SELECT_ALL -> c.terminalSelectAllEnabled;
            case MELODY -> c.terminalMelodyEnabled;
        };
    }

    public static void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container) || !(container.getMenu() instanceof ChestMenu)) {
                return;
            }
            TerminalLogic.Match match = TerminalLogic.detect(screen.getTitle().getString());
            if (match == null) {
                return;
            }
            if (session == null || session.screen != container) {
                session = new Session(container, match);
            }
            ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> {
                if (customGui(container)) {
                    TerminalGui.render(g, session, mx, my);
                } else {
                    render(g, container);
                }
            });
            net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
                if (!customGui(container)) {
                    return true;
                }
                Integer slot = TerminalGui.slotAt(session, event.x(), event.y());
                if (slot != null && !blockWrongClick(container, slot)) {
                    manualClick(mc, session, slot, event.button());
                }
                return false;
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            gameTick++;
            if (session != null && mc.gui.screen() != session.screen) {
                session = null;
            }
            if (session != null && Config.get().terminalSolverEnabled && typeEnabled(session.match.type())) {
                update(session);
                if (Config.get().automaticTerminals) {
                    runAutomatic(mc, session);
                }
            }
        });
    }

    /** True while the custom terminal GUI replaces this window. */
    static boolean customGui(AbstractContainerScreen<?> screen) {
        Session s = session;
        return s != null && s.screen == screen && Config.get().terminalSolverEnabled && Config.get().terminalCustomGui
                && typeEnabled(s.match.type());
    }

    /** A terminal window (by title), whether or not the solver is on. */
    public static boolean isTerminal(net.minecraft.client.gui.screens.Screen screen) {
        return screen != null && TerminalLogic.detect(screen.getTitle().getString()) != null;
    }

    public static boolean customGuiActive(net.minecraft.client.gui.screens.Screen screen) {
        return screen instanceof AbstractContainerScreen<?> c && customGui(c);
    }

    /** "Block wrong clicks": true = ignore this click on {@code slot} (sneak overrides). */
    public static boolean blockWrongClick(net.minecraft.client.gui.screens.Screen screen, int slot) {
        Session s = session;
        if (s == null || s.screen != screen || !Config.get().terminalSolverEnabled || !Config.get().terminalBlockWrongClicks
                || !typeEnabled(s.match.type()) || dev.cleansky.util.PhysicalKeys.sneak()) {
            return false;
        }
        if (slot < 0 || slot >= containerRows(s.screen) * 9) {
            return false;
        }
        return switch (s.match.type()) {
            case NUMBERS -> s.solution.isEmpty() || s.solution.get(0) != slot;
            case MELODY -> s.melody == null || s.melody.buttonSlot() == null || s.melody.buttonSlot() != slot;
            default -> !s.solution.contains(slot);
        };
    }

    /** A click in the custom GUI: the same click the normal window would send (Rubix keeps left/right). */
    private static void manualClick(Minecraft mc, Session s, int slot, int mouseButton) {
        if (mc.player == null || mc.gameMode == null) {
            return;
        }
        if (s.match.type() == TerminalLogic.Type.RUBIX) {
            mc.gameMode.handleContainerInput(s.screen.getMenu().containerId, slot, mouseButton == 1 ? 1 : 0, ContainerInput.PICKUP, mc.player);
        } else {
            mc.gameMode.handleContainerInput(s.screen.getMenu().containerId, slot, 2, ContainerInput.CLONE, mc.player);
        }
    }

    static int rows(Session s) {
        return containerRows(s.screen);
    }

    private static int containerRows(AbstractContainerScreen<?> screen) {
        return screen.getMenu() instanceof ChestMenu chest ? chest.getRowCount() : 6;
    }

    private static TerminalLogic.Cell toCell(ItemStack stack, int index) {
        DyeColor pane = stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof StainedGlassPaneBlock p ? p.getColor() : null;
        boolean allowsGlint = stack.getItem() == Items.GOLDEN_APPLE || stack.getItem().components().has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
        return new TerminalLogic.Cell(index, BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), stack.getHoverName().getString(),
                stack.getCount(), stack.hasFoil(), allowsGlint, pane);
    }

    private static void update(Session s) {
        int rows = containerRows(s.screen);
        List<Slot> slots = s.screen.getMenu().slots;
        List<TerminalLogic.Cell> cells = new ArrayList<>();
        for (int i = 0; i < Math.min(rows * 9, slots.size()); i++) {
            ItemStack st = slots.get(i).getItem();
            if (!st.isEmpty()) {
                cells.add(toCell(st, i));
            }
        }
        s.cells = cells;
        List<Integer> visible = s.match.type().visibleSlots(rows);
        int laneCount = s.match.type() == TerminalLogic.Type.MELODY ? s.match.type().rows - 1 : 4;
        TerminalLogic.Resolution r = TerminalLogic.resolve(s.match, cells, s.rubixGoal, laneCount);
        if (s.match.type() == TerminalLogic.Type.RUBIX && s.rubixGoal == null && !r.clicks().isEmpty()) {
            s.rubixGoal = r.rubixGoal();
        }
        s.solution = r.clicks().stream().filter(visible::contains).toList();
        s.melody = s.match.type() == TerminalLogic.Type.MELODY ? TerminalLogic.melodyState(cells, laneCount) : null;
    }

    private static String fingerprint(Session s) {
        StringBuilder sb = new StringBuilder();
        for (TerminalLogic.Cell c : s.cells) {
            sb.append(c.index()).append(c.itemId()).append(c.count()).append(c.hasGlint()).append(';');
        }
        return sb.toString();
    }

    private static int argb(String hex, int alpha) {
        return (alpha << 24) | (EspColor.rgb(hex) & 0xFFFFFF);
    }

    private static void render(net.minecraft.client.gui.GuiGraphicsExtractor g, AbstractContainerScreen<?> screen) {
        Session s = session;
        if (s == null || s.screen != screen || !Config.get().terminalSolverEnabled || !typeEnabled(s.match.type())) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int left = (screen.width - 176) / 2;
        int top = (screen.height - (114 + containerRows(screen) * 18)) / 2;
        List<Slot> slots = screen.getMenu().slots;
        Config c = Config.get();
        switch (s.match.type()) {
            case NUMBERS -> {
                String[] colors = {c.terminalOrderFirstColor, c.terminalOrderSecondColor, c.terminalOrderThirdColor};
                for (int i = 0; i < Math.min(3, s.solution.size()); i++) {
                    fillSlot(g, slots.get(s.solution.get(i)), left, top, argb(colors[i], 0xB0));
                }
            }
            case RUBIX -> {
                for (int slot : s.solution.stream().distinct().toList()) {
                    int n = Collections.frequency(s.solution, slot);
                    int shown = n >= 3 ? -(5 - n) : n;
                    Slot sl = slots.get(slot);
                    fillSlot(g, sl, left, top, argb(c.terminalGeneralColor, 0x70));
                    String t = String.valueOf(shown);
                    g.text(mc.font, t, left + sl.x + 8 - mc.font.width(t) / 2, top + sl.y + 4, 0xFFFFFFFF);
                }
            }
            case MELODY -> {
                if (s.melody != null) {
                    for (Integer slot : new Integer[] {s.melody.targetSlot(), s.melody.movingSlot(), s.melody.buttonSlot()}) {
                        String col = slot == null ? null : s.melody.colorForSlot(slot);
                        if (col != null) {
                            fillSlot(g, slots.get(slot), left, top, argb(col, 0xB0));
                        }
                    }
                }
            }
            default -> {
                for (int slot : s.solution) {
                    fillSlot(g, slots.get(slot), left, top, argb(c.terminalGeneralColor, 0xB0));
                }
            }
        }
    }

    private static void fillSlot(net.minecraft.client.gui.GuiGraphicsExtractor g, Slot sl, int left, int top, int argb) {
        g.fill(left + sl.x, top + sl.y, left + sl.x + 16, top + sl.y + 16, argb);
    }

    private static void runAutomatic(Minecraft mc, Session s) {
        if (mc.player == null || mc.gameMode == null) {
            return;
        }
        long now = System.currentTimeMillis();
        TerminalLogic.Type type = s.match.type();
        Integer slot;
        if (type == TerminalLogic.Type.MELODY) {
            TerminalLogic.Melody m = s.melody;
            if (m == null || !m.aligned() || m.buttonSlot() == null) {
                s.melodyAlignTarget = null;
                s.melodyAlignMoving = null;
                return;
            }
            if (Objects.equals(s.lastMelodyButton, m.buttonSlot()) && now - s.lastMelodyClickAt < 500L) {
                return;
            }
            if (!Objects.equals(s.melodyAlignTarget, m.targetSlot()) || !Objects.equals(s.melodyAlignMoving, m.movingSlot())) {
                s.melodyAlignTarget = m.targetSlot();
                s.melodyAlignMoving = m.movingSlot();
                s.melodyClickTick = gameTick + 1;
            }
            if (gameTick < s.melodyClickTick) {
                return;
            }
            slot = m.buttonSlot();
        } else {
            if (s.waitFingerprint != null) {
                if (fingerprint(s).equals(s.waitFingerprint) && now < s.waitUntil) {
                    return;
                }
                s.waitFingerprint = null;
            }
            if (now < s.nextClickAt || s.solution.isEmpty()) {
                if (s.solution.isEmpty()) {
                    s.plannedSlot = null;
                }
                return;
            }
            slot = pick(s);
        }
        if (slot == null) {
            return;
        }
        int button;
        if (type == TerminalLogic.Type.RUBIX) {
            button = Collections.frequency(s.solution, slot) >= 3 ? 1 : 2;
        } else {
            button = 2;
        }
        ContainerInput input = button == 2 ? ContainerInput.CLONE : ContainerInput.PICKUP;
        mc.gameMode.handleContainerInput(s.screen.getMenu().containerId, slot, button, input, mc.player);
        s.plannedSlot = null;
        if (type == TerminalLogic.Type.MELODY) {
            s.lastMelodyButton = slot;
            s.lastMelodyClickAt = now;
            s.melodyAlignTarget = null;
            s.melodyAlignMoving = null;
        } else {
            s.nextClickAt = now + ThreadLocalRandom.current().nextInt(180, 251);
            s.waitFingerprint = fingerprint(s);
            s.waitUntil = now + 600L;
        }
    }

    /** AutomaticTerminalSequence.cursorSlot: order terminals in order, otherwise a random solution slot. */
    private static Integer pick(Session s) {
        if (s.match.type() == TerminalLogic.Type.NUMBERS) {
            return s.solution.get(0);
        }
        if (s.match.type() == TerminalLogic.Type.RUBIX && s.rubixSlot != null && s.solution.contains(s.rubixSlot)) {
            return s.rubixSlot;
        }
        if (s.plannedSlot != null && s.solution.contains(s.plannedSlot)) {
            return s.plannedSlot;
        }
        List<Integer> distinct = s.solution.stream().distinct().toList();
        int it = distinct.get(ThreadLocalRandom.current().nextInt(distinct.size()));
        s.plannedSlot = it;
        if (s.match.type() == TerminalLogic.Type.RUBIX) {
            s.rubixSlot = it;
        }
        return it;
    }
}
