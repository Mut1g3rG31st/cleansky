package dev.cleansky.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * One "draw world overlays" event for all CleanSky features, at the end of the main world pass
 * (same hook as the reference mod's WorldRenderEvents.END_MAIN, which wraps the same Fabric event).
 */
public final class WorldRender {
    /** Everything a feature needs to draw this frame. Coordinates passed to {@link Esp} are world coordinates. */
    public record Frame(SubmitNodeCollector collector, PoseStack poseStack, Camera camera, Vec3 cameraPos) {}

    public interface Listener {
        void render(Frame frame);
    }

    private static final List<Listener> listeners = new ArrayList<>();

    private WorldRender() {}

    public static void init() {
        CleanSkyRenderTypes.init();
        LevelRenderEvents.END_MAIN.register(context -> {
            if (listeners.isEmpty()) {
                return;
            }
            Camera camera = context.gameRenderer().mainCamera();
            Frame frame = new Frame(context.submitNodeCollector(), context.poseStack(), camera, camera.position());
            for (Listener l : listeners) {
                l.render(frame);
            }
        });
    }

    public static void register(Listener listener) {
        listeners.add(listener);
    }
}
