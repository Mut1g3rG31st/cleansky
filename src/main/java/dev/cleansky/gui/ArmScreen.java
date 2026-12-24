package dev.cleansky.gui;

import dev.cleansky.Config;
import dev.cleansky.features.CustomSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Shows a .glb model from the front; clicking both shoulders and hands tells {@code features/GlbModel} where the arms of a model
 * without a skeleton are (user request, not in the original).
 */
public final class ArmScreen extends Screen {
    private static final String[] STEPS = {"left shoulder", "left hand", "right shoulder", "right hand"};
    private final Screen back;
    private final String file;
    private final String key;
    private final float[] before;
    private final float[] points = new float[8];
    private int step;
    private boolean saved;

    ArmScreen(Screen back, String file) {
        super(Component.literal("Arms"));
        this.back = back;
        this.file = file;
        this.key = CustomSkin.armKey(file);
        this.before = Config.get().modelArms.remove(key);
        CustomSkin.reload(); // without arms, as the file has it
    }

    @Override
    protected void init() {
        this.addRenderableWidget(new ThemedButton(this.width / 2 - 155, this.height - 28, 100, 20, Component.literal("Again"), b -> step = 0));
        this.addRenderableWidget(new ThemedButton(this.width / 2 - 50, this.height - 28, 100, 20, Component.literal("No arms"), b -> {
            saved = true;
            Config.save();
            this.onClose();
        }));
        this.addRenderableWidget(new ThemedButton(this.width / 2 + 55, this.height - 28, 100, 20, Component.literal("Cancel"), b -> this.onClose()));
    }

    /** Pixels on screen per block of the model. */
    private float scale() {
        return (this.height - 90) / 2.2F;
    }

    private int bottom() {
        return this.height - 40;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (super.mouseClicked(event, doubled)) {
            return true;
        }
        if (step < 4 && CustomSkin.model(file) != null && event.y() < bottom()) {
            // the game puts the model's origin 1.601 blocks above the lower edge
            points[step * 2] = (float) (event.x() - this.width / 2.0) / scale() * 16;
            points[step * 2 + 1] = (float) ((event.y() - bottom()) / scale() + 1.601) * 16;
            if (++step == 4) {
                Config.get().modelArms.put(key, points.clone());
                Config.save();
                saved = true;
                this.onClose();
            }
            return true;
        }
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.fill(0, 0, this.width, this.height, 0xC0101418);
        CustomSkin.Model model = CustomSkin.model(file);
        g.centeredText(this.font, model == null ? "\u00a77Loading..." : "\u00a7lClick the \u00a7a\u00a7l" + STEPS[Math.min(step, 3)] + " \u00a7r\u00a77(as you see it)",
                this.width / 2, 12, 0xFFFFFFFF);
        if (model != null) {
            int half = (this.height - 90) / 2;
            g.skin(model.preview(), model.texture(), scale(), 0, 0, 0, this.width / 2 - half, 30, this.width / 2 + half, bottom());
        }
        for (int i = 0; i < step; i++) {
            int x = Math.round(points[i * 2] / 16 * scale() + this.width / 2F);
            int y = Math.round((points[i * 2 + 1] / 16 - 1.601F) * scale() + bottom());
            g.fill(x - 2, y - 2, x + 3, y + 3, i < 2 ? 0xFF55FF55 : 0xFF55AAFF);
        }
        super.extractRenderState(g, mx, my, delta);
    }

    @Override
    public void onClose() {
        if (!saved && before != null) {
            Config.get().modelArms.put(key, before);
        }
        CustomSkin.reload();
        this.minecraft.gui.setScreen(back);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
