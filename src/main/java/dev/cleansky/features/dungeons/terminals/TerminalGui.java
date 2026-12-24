package dev.cleansky.features.dungeons.terminals;

import dev.cleansky.Config;
import dev.cleansky.gui.Theme;
import dev.cleansky.render.EspColor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Own scalable terminal window (like the original's JynTerminalGui: 24 px cells, 4 px gap, panel with the
 * terminal title, "Terminal Size" 1–3x). Only the terminal's own slots are shown; solution cells are coloured,
 * item terminals show the items, order terminals the numbers, Rubix the click count.
 */
final class TerminalGui {
    private static final int CELL = 24;
    private static final int STEP = 28;
    private static final int HEADER = 22;

    private TerminalGui() {}

    /**
     * What to draw: a real terminal window or the simulator.
     * @param margin free space in total above and below the panel
     */
    record View(TerminalLogic.Type type, String title, int rows, int width, int height, int margin, IntFunction<ItemStack> stack,
                List<TerminalLogic.Cell> cells, List<Integer> solution, TerminalLogic.Melody melody) {}

    private record Layout(float scale, float x, float y, int w, int h, int startRow, int startCol, List<Integer> slots) {}

    private static Layout layout(View s) {
        Minecraft mc = Minecraft.getInstance();
        List<Integer> slots = s.type().visibleSlots(s.rows());
        int minR = 9;
        int maxR = 0;
        int minC = 9;
        int maxC = 0;
        for (int i : slots) {
            minR = Math.min(minR, i / 9);
            maxR = Math.max(maxR, i / 9);
            minC = Math.min(minC, i % 9);
            maxC = Math.max(maxC, i % 9);
        }
        int cols = maxC - minC + 1;
        int rows = maxR - minR + 1;
        int gridW = cols * STEP - (STEP - CELL);
        int w = Math.max(gridW + 18, mc.font.width(s.title()) + 24);
        int h = HEADER + rows * STEP - (STEP - CELL) + 18;
        int sw = s.width();
        int sh = s.height();
        float scale = Math.max(0.5f, Math.min(Config.get().terminalSize / 100f,
                Math.min((sw - 20f) / w, (sh - (float) s.margin()) / h)));
        return new Layout(scale, (sw - w * scale) / 2f, (sh - h * scale) / 2f, w, h, minR, minC, slots);
    }

    private static int cellX(Layout l, int slot) {
        int gridW = 0;
        for (int i : l.slots()) {
            gridW = Math.max(gridW, (i % 9 - l.startCol()) * STEP + CELL);
        }
        return (l.w() - gridW) / 2 + (slot % 9 - l.startCol()) * STEP;
    }

    private static int cellY(Layout l, int slot) {
        return HEADER + 9 + (slot / 9 - l.startRow()) * STEP;
    }

    static Integer slotAt(View s, double mouseX, double mouseY) {
        Layout l = layout(s);
        double bx = (mouseX - l.x()) / l.scale();
        double by = (mouseY - l.y()) / l.scale();
        for (int slot : l.slots()) {
            int x = cellX(l, slot);
            int y = cellY(l, slot);
            if (bx >= x && bx < x + CELL && by >= y && by < y + CELL) {
                return slot;
            }
        }
        return null;
    }

    private static int argb(String hex, int alpha) {
        return (alpha << 24) | (EspColor.rgb(hex) & 0xFFFFFF);
    }

    static void render(GuiGraphicsExtractor g, View s, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        Config c = Config.get();
        g.fill(0, 0, s.width(), s.height(), 0xF0101014);
        Layout l = layout(s);
        Integer hovered = slotAt(s, mouseX, mouseY);
        boolean solve = TerminalSolver.showsSolution(s.type());
        g.pose().pushMatrix();
        g.pose().translate(l.x(), l.y());
        g.pose().scale(l.scale(), l.scale());
        g.fill(0, 0, l.w(), l.h(), Theme.PANEL_BORDER);
        g.fill(1, 1, l.w() - 1, l.h() - 1, Theme.PANEL_BG);
        g.fill(1, 1, l.w() - 1, 3, Theme.ACCENT);
        String title = s.title();
        g.text(mc.font, title, l.w() / 2 - mc.font.width(title) / 2, 8, Theme.TEXT);
        String[] order = {c.terminalOrderFirstColor, c.terminalOrderSecondColor, c.terminalOrderThirdColor};
        for (int slot : l.slots()) {
            ItemStack stack = s.stack().apply(slot);
            int x = cellX(l, slot);
            int y = cellY(l, slot);
            int fill = slot == (hovered == null ? -1 : hovered) ? 0xFF3A3F4A : 0xFF23262E;
            String label = null;
            boolean icon = false;
            if (!solve) {
                // solver off: the plain terminal, only bigger
                TerminalLogic.Cell cell = s.cells().stream().filter(ce -> ce.index() == slot).findFirst().orElse(null);
                if (cell != null && cell.paneColor() != null) {
                    int rgb = cell.paneColor().getTextureDiffuseColor() & 0xFFFFFF;
                    fill = (slot == (hovered == null ? -1 : hovered) ? 0xFF000000 : 0xD0000000) | rgb;
                    label = s.type() == TerminalLogic.Type.NUMBERS ? String.valueOf(cell.count()) : null;
                } else {
                    icon = !stack.isEmpty();
                }
            } else switch (s.type()) {
                case NUMBERS -> {
                    int idx = s.solution().indexOf(slot);
                    if (idx >= 0 && idx < 3) {
                        fill = argb(order[idx], 0xF0);
                    }
                    if (!stack.isEmpty() && s.solution().contains(slot)) {
                        label = String.valueOf(stack.getCount());
                    }
                }
                case RUBIX -> {
                    TerminalLogic.Cell cell = s.cells().stream().filter(ce -> ce.index() == slot).findFirst().orElse(null);
                    if (cell != null && cell.paneColor() != null) {
                        fill = 0xFF000000 | (cell.paneColor().getTextureDiffuseColor() & 0xFFFFFF);
                    }
                    int n = Collections.frequency(s.solution(), slot);
                    if (n > 0) {
                        label = String.valueOf(n >= 3 ? -(5 - n) : n);
                    }
                }
                case MELODY -> {
                    String col = s.melody() == null ? null : s.melody().colorForSlot(slot);
                    if (col != null) {
                        fill = argb(col, 0xF0);
                    } else if (!stack.isEmpty()) {
                        TerminalLogic.Cell cell = s.cells().stream().filter(ce -> ce.index() == slot).findFirst().orElse(null);
                        if (cell != null && cell.paneColor() != null) {
                            fill = 0x80000000 | (cell.paneColor().getTextureDiffuseColor() & 0xFFFFFF);
                        }
                    }
                }
                case STARTS_WITH, SELECT_ALL -> {
                    if (s.solution().contains(slot)) {
                        fill = argb(c.terminalGeneralColor, 0xF0);
                    }
                    icon = !stack.isEmpty();
                }
                default -> {
                    if (s.solution().contains(slot)) {
                        fill = argb(c.terminalGeneralColor, 0xF0);
                    }
                }
            }
            g.fill(x, y, x + CELL, y + CELL, fill);
            if (icon) {
                g.item(stack, x + 4, y + 4);
            }
            if (label != null) {
                g.text(mc.font, label, x + CELL / 2 - mc.font.width(label) / 2, y + 8, 0xFFFFFFFF);
            }
        }
        g.pose().popMatrix();
    }
}
