package dev.cleansky.features;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;

/**
 * Disable second person (user request, <b>not in the original</b>): F5 only switches between first person
 * and third person from behind; the front view ("second person") is skipped. Done right after the key is
 * handled in the tick, before the frame is drawn. Client camera only.
 */
public final class CameraTweaks {
    private CameraTweaks() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (Config.get().disableSecondPerson && mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT) {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
            }
        });
    }
}
