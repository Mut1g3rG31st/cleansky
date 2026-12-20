package dev.cleansky.gui;

import dev.cleansky.Config;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Drag CleanSky HUDs around (see {@link MovableHud}). Left-drag a box to move it, right-click to reset it,
 * mouse wheel to resize it (30–300 %), Esc or "Done" saves. Every HUD is shown as a box with its name, also when it isn't active right now.
 */
public final class HudEditorScreen extends Screen {
    private final Screen parent;
    private MovableHud.Entry dragging;
    private double lastX;
    private double lastY;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("CleanSky HUD Editor"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.addRenderableWidget(ThemedButton.of(this.width / 2 - 105, this.height - 28, 100, 20, "Done", b -> onClose()));
        this.addRenderableWidget(ThemedButton.of(this.width / 2 + 5, this.height - 28, 100, 20, "Reset all", b -> {
            for (MovableHud.Entry e : MovableHud.entries()) {
                MovableHud.reset(e);
            }
            Config.save();
        }));
    }

    private MovableHud.Entry at(double mx, double my) {
        List<MovableHud.Entry> list = MovableHud.entries();
        for (int i = list.size() - 1; i >= 0; i--) {
            int[] b = list.get(i).box(this.width, this.height);
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
                return list.get(i);
            }
        }
        return null;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, this.width, this.height, 0x60000000);
        MovableHud.Entry hover = dragging != null ? dragging : at(mouseX, mouseY);
        for (MovableHud.Entry e : MovableHud.entries()) {
            int[] b = e.box(this.width, this.height);
            boolean hot = e == hover;
            g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], hot ? 0x6057C94B : 0x40FFFFFF);
            Jooon26Outline.draw(g, b[0], b[1], b[2], b[3], hot ? Theme.ACCENT : 0xA0FFFFFF);
            float s = MovableHud.scale(e.id());
            g.text(this.font, e.name() + (s != 1f ? " \u00a77" + Math.round(s * 100) + "%" : ""), b[0] + 2, b[1] + 2, 0xFFFFFFFF);
        }
        String help = "Drag to move \u00b7 Mouse wheel: size \u00b7 Right-click: reset \u00b7 Esc: done";
        g.text(this.font, help, this.width / 2 - this.font.width(help) / 2, 6, Theme.TEXT_MUTED);
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // No blur/dirt background: the game and the real HUDs stay visible behind the boxes.
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        MovableHud.Entry e = at(event.x(), event.y());
        if (e == null) {
            return false;
        }
        if (event.button() == 1) {
            MovableHud.reset(e);
            Config.save();
            return true;
        }
        dragging = e;
        lastX = event.x();
        lastY = event.y();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        MovableHud.Entry e = at(mouseX, mouseY);
        if (e != null && scrollY != 0) {
            MovableHud.rescale(e, scrollY > 0 ? 10 : -10);
            Config.save();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == null) {
            return super.mouseDragged(event, dx, dy);
        }
        int mx = (int) Math.round(event.x() - lastX);
        int my = (int) Math.round(event.y() - lastY);
        if (mx != 0 || my != 0) {
            MovableHud.move(dragging, mx, my);
            lastX += mx;
            lastY += my;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null) {
            dragging = null;
            Config.save();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void onClose() {
        Config.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
