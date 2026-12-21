package dev.cleansky.features.inventory;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.CustomData;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Reforge info (user request, <b>not in the original</b>): adds one tooltip line to reforged SkyBlock items
 * with the reforge and where it comes from, e.g. "Reforge: Fabled (Dragon Claw)" or "Reforge: Spicy
 * (Blacksmith)". Data: assets/cleansky/reforges.json, built from the NEU repo (MIT) with
 * tools/build-reforges.py. Read-only, tooltip only.
 */
public final class ReforgeInfo {
    private static final Map<String, String[]> REFORGES = new HashMap<>();

    private ReforgeInfo() {}

    public static void init() {
        load();
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            if (!Config.get().reforgeInfo || lines.isEmpty()) {
                return;
            }
            CustomData data = stack.get(DataComponents.CUSTOM_DATA);
            if (data == null) {
                return;
            }
            CompoundTag root = data.copyTag();
            String modifier = root.getCompoundOrEmpty("ExtraAttributes").getStringOr("modifier", root.getStringOr("modifier", ""));
            if (modifier.isEmpty()) {
                return;
            }
            String[] r = REFORGES.get(modifier.toLowerCase(java.util.Locale.ROOT));
            String name = r != null ? r[0] : Character.toUpperCase(modifier.charAt(0)) + modifier.substring(1).replace('_', ' ');
            String source = r == null ? "" : r[1] != null ? " \u00a78(\u00a7d" + r[1] + "\u00a78)" : " \u00a78(Blacksmith)";
            lines.add(1, Component.literal("\u00a78Reforge: \u00a77" + name + source));
        });
    }

    private static void load() {
        try (InputStream in = ReforgeInfo.class.getResourceAsStream("/assets/cleansky/reforges.json")) {
            if (in == null) {
                return;
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var e : root.entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                REFORGES.put(e.getKey(), new String[] {o.get("n").getAsString(), o.has("s") ? o.get("s").getAsString() : null});
            }
        } catch (Exception ignored) {
            // missing or broken data: just show the modifier name
        }
    }
}
