package dev.cleansky.features;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.Locale;

/**
 * Hyperion third person (user request, <b>not in the original</b>): switches the camera to third person
 * (back) as soon as a Hyperion is in your main hand, and back to first person when you put it away.
 *
 * Only reacts to the moment you take the Hyperion out or put it away: pressing F5 while holding it still
 * works normally, and the camera is only switched back if this feature switched it and it is still in
 * third person. Purely visual (client camera only), no clicks or packets.
 */
public final class HyperionThirdPerson {
    private static boolean wasHolding;
    /** True while the current third-person view was set by us (so we may undo it). */
    private static boolean switchedByUs;

    private HyperionThirdPerson() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(HyperionThirdPerson::tick);
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        boolean holding = player != null && Config.get().hyperionThirdPerson && isHyperion(player.getMainHandItem());
        if (holding == wasHolding) {
            return;
        }
        wasHolding = holding;
        if (holding) {
            if (mc.options.getCameraType().isFirstPerson()) {
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                switchedByUs = true;
            }
        } else {
            if (switchedByUs && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
            }
            switchedByUs = false;
        }
    }

    /** SkyBlock item id "HYPERION", falling back to the item name (e.g. "Heroic Hyperion ✪✪✪✪✪"). */
    private static boolean isHyperion(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            var root = data.copyTag();
            String id = root.getCompoundOrEmpty("ExtraAttributes").getStringOr("id", root.getStringOr("id", ""));
            if (!id.isEmpty()) {
                return id.equals("HYPERION");
            }
        }
        return stack.getHoverName().getString().replaceAll("\u00a7.", "").toLowerCase(Locale.ROOT).contains("hyperion");
    }
}
