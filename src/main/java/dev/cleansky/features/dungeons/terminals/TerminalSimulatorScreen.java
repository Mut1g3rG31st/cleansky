package dev.cleansky.features.dungeons.terminals;

import dev.cleansky.Config;
import dev.cleansky.gui.ThemedButton;
import dev.cleansky.render.EspColor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.Locale;

/**
 * Terminal Simulator ("/cs terminalsim"): practise the six F7 terminals offline, port of the reference
 * mod's TerminalSimulator (picker + preview with timer, miss flash, "New" / "Close"). Nothing is sent
 * to a server. Uses the same window as real terminals ("Custom terminal GUI", "Terminal size") and "Block wrong
 * clicks". The CleanSky solver colours are shown when Terminal Solvers are enabled.
 *
 * <p>Simplification: one screen with a type row on top instead of the original's preview cards.
 */
public final class TerminalSimulatorScreen extends Screen {
    private static boolean pending;
    private TerminalSimulation game;
    private long missUntil;

    private TerminalSimulatorScreen(TerminalLogic.Type type) {
        super(Component.literal("Terminal Simulator"));
        this.game = new TerminalSimulation(type);
    }

    public static void request() {
        pending = true;
    }

    public static void init0() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (pending) {
                pending = false;
                if (mc.player != null) {
                    mc.gui.setScreen(new TerminalSimulatorScreen(TerminalLogic.Type.PANES));
                }
            }
        });
    }

    private int cell() {
        return 18;
    }

    private int left() {
        return this.width / 2 - 9 * cell() / 2;
    }

    private int top() {
        return this.height / 2 - 6 * cell() / 2 + 10;
    }

    @Override
    protected void init() {
        TerminalLogic.Type[] types = TerminalLogic.Type.values();
        int w = 74;
        int x0 = this.width / 2 - (types.length * (w + 4) - 4) / 2;
        for (int i = 0; i < types.length; i++) {
            TerminalLogic.Type t = types[i];
            String label = new TerminalSimulation(t).name;
            this.addRenderableWidget(ThemedButton.of(x0 + i * (w + 4), 8, w, 20, label, b -> {
                game = new TerminalSimulation(t);
                missUntil = 0;
            }));
        }
        this.addRenderableWidget(ThemedButton.of(12, this.height - 26, 88, 20, "Close", b -> onClose()));
        this.addRenderableWidget(ThemedButton.of(this.width - 100, this.height - 26, 88, 20, "New", b -> {
            game = new TerminalSimulation(game.type);
            missUntil = 0;
        }));
    }

    @Override
    public void tick() {
        game.tick();
    }

    private ItemStack stackFor(TerminalLogic.Cell c) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(c.itemId())));
        stack.setCount(Math.max(1, Math.min(64, c.count())));
        if (c.hasGlint()) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        return stack;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (customGui()) {
            TerminalGui.render(g, view(), mouseX, mouseY);
            super.extractRenderState(g, mouseX, mouseY, delta);
            boolean miss = System.currentTimeMillis() < missUntil;
            String t = status(System.nanoTime()) + (miss ? "  \u00a7cwrong click" : "");
            g.text(this.font, t, this.width / 2 - this.font.width(t) / 2, this.height - 20, 0xFFFFFFFF);
            return;
        }
        super.extractRenderState(g, mouseX, mouseY, delta);
        int left = left();
        int top = top();
        int rows = game.type == TerminalLogic.Type.MELODY ? 5 : 6;
        long now = System.nanoTime();
        g.fill(left - 4, top - 16, left + 9 * cell() + 4, top + rows * cell() + 4,
                System.currentTimeMillis() < missUntil ? 0xC0602020 : 0xC0202020);
        g.text(this.font, game.title, left, top - 12, 0xFFFFFFFF);
        java.util.List<Integer> solution = game.solution();
        boolean showSolver = Config.get().terminalSolverEnabled;
        for (TerminalLogic.Cell c : game.cells()) {
            int x = left + (c.index() % 9) * cell();
            int y = top + (c.index() / 9) * cell();
            g.fill(x, y, x + 16, y + 16, 0xFF3A3A3A);
            g.item(stackFor(c), x, y);
            if (game.type == TerminalLogic.Type.NUMBERS && c.paneColor() == net.minecraft.world.item.DyeColor.RED) {
                String n = String.valueOf(c.count());
                g.text(this.font, n, x + 8 - this.font.width(n) / 2, y + 4, 0xFFFFFFFF);
            }
            if (showSolver && !game.complete()) {
                Integer argb = overlay(c.index(), solution);
                if (argb != null) {
                    g.fill(x, y, x + 16, y + 16, argb);
                }
                if (game.type == TerminalLogic.Type.RUBIX && solution.contains(c.index())) {
                    int n = Collections.frequency(solution, c.index());
                    String t = String.valueOf(n >= 3 ? -(5 - n) : n);
                    g.text(this.font, t, x + 8 - this.font.width(t) / 2, y + 4, 0xFFFFFFFF);
                }
            }
        }
        String status = status(now);
        g.text(this.font, status, this.width / 2 - this.font.width(status) / 2, top + rows * cell() + 10, 0xFFFFFFFF);
    }

    private String status(long now) {
        String timer = String.format(Locale.ROOT, "%.1f", game.elapsedSeconds(now)) + "s";
        return game.complete() ? "§aDone in " + timer + " §7(" + game.acceptedClicks + " clicks)" : "§7" + timer;
    }

    /** The same window as in a real terminal ("Custom terminal GUI"). */
    private static boolean customGui() {
        return Config.get().terminalCustomGui;
    }

    private TerminalGui.View view() {
        java.util.List<TerminalLogic.Cell> cells = game.cells();
        java.util.Map<Integer, TerminalLogic.Cell> bySlot = new java.util.HashMap<>();
        cells.forEach(c -> bySlot.put(c.index(), c));
        return new TerminalGui.View(game.type, game.title, 6, this.width, this.height, 80,
                i -> bySlot.containsKey(i) ? stackFor(bySlot.get(i)) : ItemStack.EMPTY, cells,
                game.complete() ? java.util.List.of() : game.solution(),
                game.type == TerminalLogic.Type.MELODY ? TerminalLogic.melodyState(cells, 4) : null);
    }

    private Integer overlay(int slot, java.util.List<Integer> solution) {
        Config c = Config.get();
        switch (game.type) {
            case NUMBERS -> {
                String[] colors = {c.terminalOrderFirstColor, c.terminalOrderSecondColor, c.terminalOrderThirdColor};
                int i = solution.indexOf(slot);
                return i >= 0 && i < 3 ? (0x90 << 24) | (EspColor.rgb(colors[i]) & 0xFFFFFF) : null;
            }
            case MELODY -> {
                String col = TerminalLogic.melodyState(game.cells(), 4).colorForSlot(slot);
                return col == null ? null : (0x90 << 24) | (EspColor.rgb(col) & 0xFFFFFF);
            }
            case RUBIX -> {
                return solution.contains(slot) ? (0x60 << 24) | (EspColor.rgb(c.terminalGeneralColor) & 0xFFFFFF) : null;
            }
            default -> {
                return solution.contains(slot) ? (0x90 << 24) | (EspColor.rgb(c.terminalGeneralColor) & 0xFFFFFF) : null;
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean handled) {
        if (super.mouseClicked(event, handled)) {
            return true;
        }
        int button = event.button();
        if (button < 0 || button >= 2 || game.complete()) {
            return true;
        }
        if (customGui()) {
            Integer slot = TerminalGui.slotAt(view(), event.x(), event.y());
            if (slot != null) {
                press(slot, button);
            }
            return true;
        }
        int col = (int) Math.floor((event.x() - left()) / cell());
        int row = (int) Math.floor((event.y() - top()) / cell());
        if (col < 0 || col >= 9 || row < 0 || row >= 6) {
            return true;
        }
        press(row * 9 + col, button);
        return true;
    }

    /** With "Block wrong clicks" a wrong click is swallowed like in a real terminal (sneak overrides), else it counts as a miss. */
    private void press(int slot, int button) {
        TerminalLogic.Melody melody = game.type == TerminalLogic.Type.MELODY ? TerminalLogic.melodyState(game.cells(), 4) : null;
        if (Config.get().terminalBlockWrongClicks && !dev.cleansky.util.PhysicalKeys.sneak()
                && TerminalSolver.wrong(game.type, game.solution(), melody, slot)) {
            return;
        }
        if (!game.click(slot, button, System.nanoTime())) {
            missUntil = System.currentTimeMillis() + 400;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
