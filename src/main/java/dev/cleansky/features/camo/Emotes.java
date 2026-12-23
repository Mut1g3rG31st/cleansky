package dev.cleansky.features.camo;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * Emotes (user request, <b>not in the original</b>): poses your own model, <b>only on your screen</b>. Works on the finished pose
 * of the renderer ({@link dev.cleansky.mixin.HumanoidModelEmoteMixin}), so armor and 3D models follow; the real player isn't touched
 * and nothing is sent. The moves are simple hand-made ones (Minecraft limbs have no elbows or knees).
 */
public final class Emotes {
    /** @param seconds 0 = until you stop it */
    public enum Emote {
        DAB("Dab", 2.5F), GRIDDY("Griddy", 8), FLOSS("Floss", 8), T_POSE("T-Pose", 0), SIT("Sit", 0), WAVE("Wave", 3), HELICOPTER("Helicopter", 0);

        public final String title;
        final float seconds;

        Emote(String title, float seconds) {
            this.title = title;
            this.seconds = seconds;
        }
    }

    private static Emote playing;
    private static long startedAt;
    private static boolean cameraChanged;
    private static CameraType cameraBefore;

    private Emotes() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (KeyBinds.EMOTE.consumeClick()) {
                if (playing != null) {
                    stop();
                } else {
                    play(byName(Config.get().emoteLast));
                }
            }
            if (playing == null) {
                return;
            }
            boolean moving = mc.options.keyUp.isDown() || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown()
                    || mc.options.keyRight.isDown() || mc.options.keyJump.isDown() || mc.options.keyShift.isDown();
            if (mc.player == null || !Config.get().emotes || playing.seconds > 0 && seconds() > playing.seconds
                    || moving && Config.get().emoteStopOnMove && playing != Emote.GRIDDY) {
                stop();
            }
        });
    }

    private static Emote byName(String name) {
        String n = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        for (Emote e : Emote.values()) {
            if (e.name().toLowerCase(Locale.ROOT).replace("_", "").equals(n)) {
                return e;
            }
        }
        return null;
    }

    public static void command(String name) {
        Emote e = byName(name);
        if (e == null) {
            Chat.info("\u00a7cEmotes: dab, griddy, floss, tpose, sit, wave, helicopter");
        } else {
            play(e);
        }
    }

    public static void play(Emote e) {
        Minecraft mc = Minecraft.getInstance();
        if (!Config.get().emotes) {
            Chat.info("\u00a7cTurn on Emotes first (Skins & Camo).");
            return;
        }
        if (mc.player == null) {
            return;
        }
        playing = e == null ? Emote.DAB : e;
        startedAt = System.nanoTime();
        Config.get().emoteLast = playing.name();
        Config.save();
        if (Config.get().emoteCamera && mc.options.getCameraType().isFirstPerson()) {
            cameraBefore = mc.options.getCameraType();
            cameraChanged = true;
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        }
    }

    private static void stop() {
        playing = null;
        Minecraft mc = Minecraft.getInstance();
        if (cameraChanged && mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT) {
            mc.options.setCameraType(cameraBefore);
        }
        cameraChanged = false;
    }

    private static float seconds() {
        return (System.nanoTime() - startedAt) / 1.0E9F;
    }

    /** Degrees the whole model is turned by the running emote. */
    public static float turn() {
        return playing == Emote.HELICOPTER ? seconds() * 900 % 360 : 0;
    }

    /** After vanilla posed the model. */
    public static void pose(HumanoidModel<?> m, HumanoidRenderState state) {
        Minecraft mc = Minecraft.getInstance();
        if (playing == null || mc.player == null || !(state instanceof AvatarRenderState a) || a.id != mc.player.getId()) {
            return;
        }
        float t = seconds();
        float k = Math.min(1, t / 0.2F);
        float wave = Mth.sin(t * 9);
        switch (playing) {
            case DAB -> {
                set(m.leftArm, k, 0, 0, -2.1F);
                set(m.rightArm, k, -1.75F, -1.0F, 0);
                set(m.head, k, 0.6F, -0.6F, 0.25F);
            }
            case T_POSE, HELICOPTER -> {
                set(m.leftArm, k, 0, 0, -Mth.HALF_PI);
                set(m.rightArm, k, 0, 0, Mth.HALF_PI);
                set(m.leftLeg, k, 0, 0, 0);
                set(m.rightLeg, k, 0, 0, 0);
            }
            case SIT -> {
                set(m.leftLeg, k, -1.5F, -0.25F, 0);
                set(m.rightLeg, k, -1.5F, 0.25F, 0);
                set(m.leftArm, k, -0.6F, 0, 0);
                set(m.rightArm, k, -0.6F, 0, 0);
                for (ModelPart p : new ModelPart[] {m.head, m.body, m.leftArm, m.rightArm, m.leftLeg, m.rightLeg}) {
                    p.y += 10 * k;
                }
            }
            case WAVE -> set(m.rightArm, k, 0, 0, 2.6F + wave * 0.3F);
            case FLOSS -> {
                set(m.leftArm, k, wave > 0 ? 0.3F : -0.3F, 0, -0.7F * wave - 0.1F);
                set(m.rightArm, k, wave > 0 ? 0.3F : -0.3F, 0, -0.7F * wave + 0.1F);
                set(m.body, k, 0, 0, 0.12F * wave);
                set(m.leftLeg, k, 0, 0, 0.12F * wave);
                set(m.rightLeg, k, 0, 0, 0.12F * wave);
            }
            case GRIDDY -> {
                set(m.leftLeg, k, -0.9F * Math.max(0, wave), 0, -0.1F);
                set(m.rightLeg, k, -0.9F * Math.max(0, -wave), 0, 0.1F);
                if (t % 4 > 3) { // "goggles"
                    set(m.leftArm, k, -2.3F, 0.55F, 0);
                    set(m.rightArm, k, -2.3F, -0.55F, 0);
                } else {
                    float both = -0.4F + 0.8F * Mth.sin(t * 9 + 1);
                    set(m.leftArm, k, both, 0, -0.15F);
                    set(m.rightArm, k, both, 0, 0.15F);
                }
                float up = Math.abs(wave) * 1.2F * k;
                for (ModelPart p : new ModelPart[] {m.head, m.body, m.leftArm, m.rightArm, m.leftLeg, m.rightLeg}) {
                    p.y -= up;
                }
            }
        }
    }

    private static void set(ModelPart part, float k, float x, float y, float z) {
        part.xRot = Mth.lerp(k, part.xRot, x);
        part.yRot = Mth.lerp(k, part.yRot, y);
        part.zRot = Mth.lerp(k, part.zRot, z);
    }
}
