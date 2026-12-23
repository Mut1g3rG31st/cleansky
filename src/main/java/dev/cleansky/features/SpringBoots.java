package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.features.prices.ItemPrices;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.AABB;

import java.util.Locale;

/**
 * Spring Boots height (user request, <b>not in the original</b>): while you charge Spring Boots by sneaking, how many blocks
 * you'd jump, as a HUD and a red box at that height. Counts the boots' charging notes; pitches and the table of heights are
 * from Odin's SpringBoots module (BSD-3-Clause, see THIRD_PARTY_DATA.md). Reads sounds only.
 */
public final class SpringBoots {
    private static final float LOW = 0.6984127F;
    private static final float[] HIGH = {0.82539684F, 0.8888889F, 0.93650794F, 1.0476191F, 1.1746032F, 1.3174603F, 1.7777778F};
    private static final float[] BLOCKS = {0, 3, 6.5F, 9, 11.5F, 13.5F, 16, 18, 19, 20.5F, 22.5F, 25, 26.5F, 28, 29, 30, 31, 33, 34, 35.5F, 37, 38, 39.5F,
            40, 41, 42.5F, 43.5F, 44, 45, 46, 47, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57, 58, 59, 60, 61};

    private static int low;
    private static int high;

    private SpringBoots() {}

    private static boolean charging() {
        LocalPlayer p = Minecraft.getInstance().player;
        return Config.get().springBoots && p != null && p.isCrouching()
                && ItemPrices.rawId(p.getItemBySlot(EquipmentSlot.FEET)).equals("SPRING_BOOTS") && ScoreboardUtil.inSkyblock();
    }

    /** Called from ClientPacketListenerMixin (read-only). */
    public static void onSound(ClientboundSoundPacket packet) {
        if (!Minecraft.getInstance().isSameThread() || !charging()) {
            return;
        }
        var id = packet.getSound().value().location();
        float pitch = packet.getPitch();
        if (id.equals(SoundEvents.NOTE_BLOCK_PLING.value().location())) {
            if (near(pitch, LOW)) {
                low = Math.min(2, low + 1);
            } else {
                for (float h : HIGH) {
                    if (near(pitch, h)) {
                        high++;
                        break;
                    }
                }
            }
        } else if (id.equals(SoundEvents.FIREWORK_ROCKET_LAUNCH.location()) && (near(pitch, 0.0952381F) || near(pitch, 1.6984127F))) {
            low = 0;
            high = 0;
        }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.001F;
    }

    private static float height() {
        return BLOCKS[Math.min(BLOCKS.length - 1, low + high)];
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (low + high > 0 && !charging()) {
                low = 0;
                high = 0;
            }
        });
        MovableHud.register("spring_boots", "Spring Boots", (gw, gh) -> new int[] {gw / 2 - 40, gh / 2 + 20, 80, 10}, (ctx, delta) -> {
            float h = height();
            if (h > 0) {
                var font = Minecraft.getInstance().font;
                String c = h <= 13.5F ? "\u00a7c" : h <= 22.5F ? "\u00a7e" : h <= 33 ? "\u00a76" : h <= 43.5F ? "\u00a7a" : "\u00a7b";
                String t = "\u00a7dHeight: " + c + String.format(Locale.ROOT, "%.1f", h);
                ctx.text(font, t, ctx.guiWidth() / 2 - font.width(t) / 2, ctx.guiHeight() / 2 + 20, 0xFFFFFFFF);
            }
        });
        WorldRender.register(frame -> {
            LocalPlayer p = Minecraft.getInstance().player;
            float h = height();
            if (h > 0 && p != null) {
                Esp.box(frame, AABB.unitCubeFromLowerCorner(p.position().add(-0.5, h, -0.5)), 1F, 0.33F, 0.33F, 0F, 1F, true, 0.04F, false);
            }
        });
    }
}
