package dev.cleansky.util;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.function.BooleanSupplier;

/**
 * Pause panel for automations (port of the reference mod's AutomationPauseHud): while an automation
 * calls {@link #activate} every tick, tapping your <b>real</b> sneak key toggles pause, and a panel
 * shows "Mode: ..." and "Sneak to pause" / "Paused - sneak to resume" in the original's colours.
 *
 * <p>Simplifications: fixed position (the original's panel can be dragged). The physical sneak key
 * is read via the key's saved name and GLFW instead of the original's reflection.
 */
public final class AutomationPauseHud {
    private final String displayName;
    private final int x;
    private final int y;
    private final BooleanSupplier visible;
    private String currentOwner;
    private String currentMode;
    private boolean paused;
    private long lastActiveTick = Long.MIN_VALUE;
    private long lastInputTick = Long.MIN_VALUE;
    private boolean previousDown;

    public AutomationPauseHud(String id, String displayName, int x, int y, BooleanSupplier visible) {
        this.displayName = displayName;
        this.x = x;
        this.y = y;
        this.visible = visible;
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        dev.cleansky.gui.MovableHud.register(id, displayName, (gw, gh) -> new int[] {x, y, 150, 51}, (ctx, delta) -> render(ctx));
    }

    /** Call every tick while the automation runs; returns true while it is paused. */
    public boolean activate(String owner, String mode) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return false;
        }
        long tick = mc.level.getGameTime();
        if (lastActiveTick != Long.MIN_VALUE && tick - lastActiveTick > 1L) {
            paused = false;
            previousDown = false;
        }
        currentOwner = owner;
        currentMode = mode;
        lastActiveTick = tick;
        if (lastInputTick != tick) {
            lastInputTick = tick;
            if (consumeSneakTap(mc)) {
                paused = !paused;
            }
        }
        return paused;
    }

    public boolean isPaused(String owner) {
        return owner.equals(currentOwner) && paused && recentlyActive();
    }

    public void deactivate(String owner) {
        if (owner.equals(currentOwner)) {
            reset();
        }
    }

    public void reset() {
        currentOwner = null;
        currentMode = null;
        paused = false;
        lastActiveTick = Long.MIN_VALUE;
        lastInputTick = Long.MIN_VALUE;
        previousDown = false;
    }

    private boolean recentlyActive() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && currentOwner != null && mc.level.getGameTime() - lastActiveTick <= 1L;
    }

    /** Edge of the physically pressed sneak key (not the automation's simulated sneak). */
    private boolean consumeSneakTap(Minecraft mc) {
        InputConstants.Key key = InputConstants.getKey(mc.options.keyShift.saveString());
        if (key.getValue() < 0) {
            previousDown = false;
            return false;
        }
        long window = mc.getWindow().handle();
        boolean down = key.getType() == InputConstants.Type.MOUSE
                ? GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS
                : GLFW.glfwGetKey(window, key.getValue()) == GLFW.GLFW_PRESS;
        boolean tapped = down && !previousDown;
        previousDown = down;
        return tapped;
    }

    private void render(GuiGraphicsExtractor g) {
        if (!recentlyActive() || !visible.getAsBoolean()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String mode = currentMode != null ? currentMode : "Automation";
        String status = paused ? "Paused - sneak to resume" : "Sneak to pause";
        int w = Math.max(150, Math.max(mc.font.width(displayName), Math.max(mc.font.width("Mode: " + mode), mc.font.width(status))) + 18);
        int h = 51;
        g.fill(x, y, x + w, y + h, -787802615);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, -787276019);
        g.fill(x + 3, y + 3, x + w - 3, y + 17, -1440534001);
        outline(g, x, y, w, h, -3735731);
        outline(g, x + 1, y + 1, w - 2, h - 2, -25044);
        g.text(mc.font, displayName, x + (w - mc.font.width(displayName)) / 2, y + 5, -1638542);
        g.text(mc.font, "Mode: " + mode, x + 8, y + 23, -920600);
        g.text(mc.font, status, x + 8, y + 36, paused ? -25044 : -4666214);
    }

    private static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + 1, c);
        g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x, y, x + 1, y + h, c);
        g.fill(x + w - 1, y, x + w, y + h, c);
    }
}
