package dev.cleansky.gui;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.function.Supplier;

/** A scrollable list for the lists behind /cs commands: icon, name, small second line, value on the right. Rows can be clicked. */
public final class ListScreen extends Screen {
    private static final int ROW = 20;
    private static final int TOP = 32;

    /** @param icon may be null @param click may be null */
    public record Row(ItemStack icon, String name, String sub, String right, Runnable click) {}

    private static Supplier<ListScreen> pending;

    private final Supplier<List<Row>> source;
    private final String hint;
    private List<Row> rows = List.of();
    private int ticks;
    private int scroll;

    private ListScreen(String title, String hint, Supplier<List<Row>> source) {
        super(Component.literal(title));
        this.hint = hint;
        this.source = source;
    }

    public static void init0() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (pending != null) {
                Supplier<ListScreen> open = pending;
                pending = null;
                if (mc.player != null) {
                    mc.gui.setScreen(open.get());
                }
            }
        });
    }

    /** Opens next tick, because commands run while the chat is closing. The rows are asked for again every second. */
    public static void open(String title, String hint, Supplier<List<Row>> rows) {
        pending = () -> new ListScreen(title, hint, rows);
    }

    @Override
    public void tick() {
        if (ticks++ % 20 == 0) {
            rows = source.get();
        }
    }

    private int panelWidth() {
        return Math.min(420, this.width - 20);
    }

    private int shown() {
        return Math.max(1, (this.height - TOP - 34) / ROW);
    }

    private int rowAt(double x, double y) {
        int left = (this.width - panelWidth()) / 2;
        int i = (int) Math.floor((y - TOP) / ROW);
        return x >= left && x < left + panelWidth() && i >= 0 && i < shown() && scroll + i < rows.size() ? scroll + i : -1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        int w = panelWidth();
        int x = (this.width - w) / 2;
        g.fill(x - 4, 10, x + w + 4, this.height - 10, Theme.PANEL_BG);
        g.outline(x - 4, 10, w + 8, this.height - 20, Theme.PANEL_BORDER);
        g.text(this.font, "\u00a7a\u00a7l" + this.title.getString() + " \u00a78" + rows.size(), x + 4, 17, 0xFFFFFFFF);
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - shown()));
        int hovered = rowAt(mx, my);
        for (int i = scroll; i < Math.min(rows.size(), scroll + shown()); i++) {
            Row r = rows.get(i);
            int y = TOP + (i - scroll) * ROW;
            if (i == hovered && r.click != null) {
                g.fill(x, y, x + w, y + ROW, 0x40FFFFFF);
            }
            if (r.icon != null) {
                g.item(r.icon, x + 2, y + 2);
            }
            int right = x + w - 6 - this.font.width(r.right);
            g.enableScissor(x, y, Math.max(x, right - 4), y + ROW);
            g.text(this.font, r.name, x + 22, y + (r.sub.isEmpty() ? 6 : 2), 0xFFFFFFFF);
            g.text(this.font, r.sub, x + 22, y + 11, 0xFFFFFFFF);
            g.disableScissor();
            g.text(this.font, r.right, right, y + 6, 0xFFFFFFFF);
        }
        var lines = this.font.split(Component.literal("\u00a78" + hint), w - 8);
        for (int i = 0; i < lines.size(); i++) {
            g.text(this.font, lines.get(i), x + 4, this.height - 12 - (lines.size() - i) * 10, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        scroll -= (int) Math.signum(sy) * 3;
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean handled) {
        int i = rowAt(event.x(), event.y());
        if (i >= 0 && event.button() == 0 && rows.get(i).click != null) {
            rows.get(i).click.run();
            rows = source.get();
            return true;
        }
        return super.mouseClicked(event, handled);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
