package dev.cleansky.gui;

import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.util.PhysicalKeys;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Quick wheel (user request, <b>not in the original</b>): hold the key, point at one of eight commands of your own, let go. One key
 * press sends one command; nothing is sent if the mouse stays in the middle.
 */
public final class WheelScreen extends Screen {
    private static final int RADIUS = 78;
    private static final int DEAD_ZONE = 24;

    private int selected = -1;

    private WheelScreen() {
        super(Component.literal("Quick wheel"));
    }

    public static void init0() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (KeyBinds.WHEEL.consumeClick()) {
                if (mc.gui.screen() == null && mc.player != null) {
                    mc.gui.setScreen(new WheelScreen());
                }
            }
        });
    }

    /** Slot 0 is at the top, then clockwise; -1 = middle. */
    static int slot(double dx, double dy) {
        return Math.hypot(dx, dy) < DEAD_ZONE ? -1 : Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dx, -dy)) / 45), 8);
    }

    @Override
    public void tick() {
        if (!PhysicalKeys.down(KeyBinds.WHEEL)) {
            String command = selected < 0 ? "" : Config.get().wheel[selected].trim();
            onClose();
            run(command);
        }
    }

    private static void run(String command) {
        var p = Minecraft.getInstance().player;
        if (p != null && !command.isEmpty()) {
            p.connection.sendCommand(command.startsWith("/") ? command.substring(1) : command);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        int cx = this.width / 2;
        int cy = this.height / 2;
        selected = slot(mx - cx, my - cy);
        for (int i = 0; i < 8; i++) {
            String text = Config.get().wheel[i].trim();
            double a = Math.toRadians(i * 45);
            int w = Math.max(56, this.font.width(text) + 12);
            int x = cx + (int) Math.round(Math.sin(a) * RADIUS * 1.35) - w / 2;
            int y = cy - (int) Math.round(Math.cos(a) * RADIUS) - 10;
            boolean on = i == selected && !text.isEmpty();
            g.fill(x, y, x + w, y + 20, on ? 0xF02C5A28 : Theme.PANEL_BG);
            g.outline(x, y, w, 20, on ? Theme.ACCENT : 0x60FFFFFF);
            g.centeredText(this.font, text.isEmpty() ? "\u00a78empty" : text, x + w / 2, y + 6, 0xFFFFFFFF);
        }
        g.centeredText(this.font, "\u00a77Let go to run", cx, cy - 4, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
