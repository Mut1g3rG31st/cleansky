package dev.cleansky.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Camera-facing text in the world (port of the reference mod's JynWorldTextRenderer): submitted in
 * Fabric's COLLECT_SUBMITS pass, scale x 0.025, centred, full bright, with shadow; "depth" texts are
 * hidden behind blocks, the rest is drawn through walls.
 */
public final class WorldText {
    public record Text(String text, double x, double y, double z, float scale, boolean depth, int color) {}

    private static final List<Supplier<List<Text>>> providers = new ArrayList<>();
    private static boolean initialized;

    private WorldText() {}

    /** The original's JynWorldTextRenderer.timer(...): through walls, given scale and colour. */
    public static Text timer(String text, double x, double y, double z, float scale, int color) {
        return new Text(text, x, y, z, scale, false, color);
    }

    public static void register(Supplier<List<Text>> provider) {
        providers.add(provider);
        if (initialized) {
            return;
        }
        initialized = true;
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            List<Text> texts = new ArrayList<>();
            for (Supplier<List<Text>> p : providers) {
                texts.addAll(p.get());
            }
            if (texts.isEmpty()) {
                return;
            }
            var camera = context.levelState().cameraRenderState;
            submit(context.poseStack(), texts, context.submitNodeCollector().order(1), camera.pos, camera.orientation);
        });
    }

    private static void submit(PoseStack pose, List<Text> texts, OrderedSubmitNodeCollector collector, Vec3 cam,
                               Quaternionfc orientation) {
        Font font = Minecraft.getInstance().font;
        for (Text t : texts) {
            pose.pushPose();
            try {
                pose.translate(t.x() - cam.x, t.y() - cam.y, t.z() - cam.z);
                pose.mulPose(orientation);
                float scale = t.scale() * 0.025F;
                pose.scale(scale, -scale, scale);
                String rendered = font.isBidirectional() ? font.bidirectionalShaping(t.text()) : t.text();
                // Component text, so colour codes in the string are applied instead of drawn
                FormattedCharSequence formatted = net.minecraft.network.chat.Component.literal(rendered).getVisualOrderText();
                collector.submitText(pose, -font.width(rendered) / 2.0F, 0.0F, formatted, true,
                        t.depth() ? Font.DisplayMode.POLYGON_OFFSET : Font.DisplayMode.SEE_THROUGH,
                        15728880, t.color(), 0, 0);
            } finally {
                pose.popPose();
            }
        }
    }
}
