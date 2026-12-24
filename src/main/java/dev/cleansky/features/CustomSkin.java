package dev.cleansky.features;

import com.mojang.blaze3d.platform.NativeImage;
import dev.cleansky.Chat;
import dev.cleansky.CleanSkyClient;
import dev.cleansky.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Custom skins (user request, <b>not in the original</b>): draws your own player with a skin file from
 * {@code config/cleansky-skins}. Only on your screen; others keep seeing your real skin, because changing that needs your
 * login token, which CleanSky never touches. {@link dev.cleansky.mixin.PlayerInfoSkinMixin} swaps the skin, {@link dev.cleansky.gui.SkinScreen}
 * picks it. 64x64 skins, old 64x32 ones and HD multiples of them work.
 * 3D models: a Bedrock model ({@link BedrockModel}) {@code name.geo.json} plus its texture {@code name.png}, or a
 * {@code name.glb} ({@link GlbModel}) with everything inside.
 */
public final class CustomSkin {
    /** @param slim arms three pixels wide, as seen in the file */
    private record Loaded(ClientAsset.ResourceTexture texture, boolean slim) {}

    /** A 3D model: animated, standing still for the preview, the arms for first person, and its texture. */
    public record Model(PlayerModel player, net.minecraft.client.model.Model.Simple preview, ModelPart leftArm, ModelPart rightArm,
                        Identifier texture) {}

    /** What the background thread hands over: runs on the game thread, registers the texture. */
    private interface Finish {
        Model run();
    }

    private static final Map<String, CompletableFuture<Finish>> LOADING = new HashMap<>();
    private static final Map<String, Optional<Model>> MODELS = new HashMap<>();
    private static final Map<String, Loaded> LOADED = new HashMap<>();
    private static int counter;

    private static boolean bypass;

    private CustomSkin() {}

    /** The account's skin, without the replacement. */
    public static PlayerSkin real(PlayerInfo info) {
        bypass = true;
        try {
            return info.getSkin();
        } finally {
            bypass = false;
        }
    }

    private static Loaded loaded(String name) {
        Loaded l = LOADED.get(name);
        if (l == null) {
            l = load(name);
            LOADED.put(name, l);
        }
        return l;
    }

    /** The chosen 3D model, or null. */
    public static Model model() {
        String name = Config.get().customSkin;
        return isModel(name) ? model(name) : null;
    }

    /** The chosen 3D model if this entity is you, or null. */
    public static Model modelFor(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == entityId ? model() : null;
    }

    public static boolean isModel(String name) {
        return name.toLowerCase(java.util.Locale.ROOT).endsWith(".json") || isGlb(name);
    }

    private static boolean isGlb(String name) {
        return name.toLowerCase(java.util.Locale.ROOT).endsWith(".glb");
    }

    public static Model model(String name) {
        return model(name, Config.get().customModelDetail);
    }

    /** Where the arm points of a file are stored; turning the model makes them useless. */
    public static String armKey(String name) {
        return name + "@" + Config.get().customModelTurn;
    }

    /** @param thousand most triangles, in thousands; each detail is loaded once */
    public static Model model(String file, int thousand) {
        String name = file + "|" + thousand;
        Optional<Model> m = MODELS.get(name);
        if (m == null) {
            CompletableFuture<Finish> work = LOADING.get(name);
            if (work == null) {
                int turn = Config.get().customModelTurn;
                int detail = thousand * 1000;
                float[] arms = Config.get().modelArms.get(armKey(file));
                boolean auto = Config.get().customModelAutoMove;
                LOADING.put(name, CompletableFuture.supplyAsync(() -> read(file, turn, detail, auto, arms), Util.backgroundExecutor()));
                return null;
            }
            if (!work.isDone()) {
                return null;
            }
            LOADING.remove(name);
            m = Optional.ofNullable(work.join().run());
            MODELS.put(name, m);
        }
        return m.orElse(null);
    }

    /** Still being read in the background. */
    public static boolean loading(String name) {
        return isModel(name) && !MODELS.containsKey(name + "|" + Config.get().customModelDetail);
    }

    /** Reads the file; big ones take a few seconds, so not on the game thread. Never throws. */
    private static Finish read(String name, int turn, int detail, boolean auto, float[] arms) {
        String texture = Config.skinBase(name) + ".png";
        try {
            if (isGlb(name)) {
                GlbModel file = new GlbModel(Config.readSkin(name), turn, detail, auto, arms);
                return () -> new Model(file.player(), new net.minecraft.client.model.Model.Simple(file.preview(), RenderTypes::entityTranslucent),
                        file.arm(ModelParts.Part.LEFT_ARM), file.arm(ModelParts.Part.RIGHT_ARM), register(file.texture()));
            }
            if (!Config.skins().contains(texture)) {
                return () -> {
                    Chat.info("\u00a7cThe 3D model " + name + " needs its texture " + texture + " next to it.");
                    return null;
                };
            }
            BedrockModel file = new BedrockModel(new String(Config.readSkin(name), StandardCharsets.UTF_8));
            PlayerModel player = file.player();
            var preview = new net.minecraft.client.model.Model.Simple(file.preview(), RenderTypes::entityTranslucent);
            NativeImage image = NativeImage.read(Config.readSkin(texture));
            return () -> new Model(player, preview, player.leftArm, player.rightArm, register(image));
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            CleanSkyClient.LOGGER.warn("Could not read 3D model {}.", name, e);
            return () -> {
                Chat.info("\u00a7cCould not read the 3D model " + name + ": " + e.getMessage());
                return null;
            };
        }
    }

    private static Identifier register(NativeImage image) {
        Identifier id = Identifier.fromNamespaceAndPath("cleansky", "custom_skin/" + counter++);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "CleanSky skin", image));
        return id;
    }

    /** The skin to draw instead of {@code real} for this player, or real. */
    public static PlayerSkin replace(UUID id, PlayerSkin real) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.isSameThread() || bypass) {
            return real;
        }
        String name = mc.player.getUUID().equals(id) ? Config.get().customSkin : dev.cleansky.features.camo.ModelSwap.skinFor(id);
        if (name.isEmpty() || isModel(name)) {
            return real;
        }
        return with(name, real);
    }

    /** {@code real} (cape, elytra) with the body of the skin file, or real if the file can't be used. */
    public static PlayerSkin with(String name, PlayerSkin real) {
        Loaded skin = loaded(name);
        if (skin.texture == null) {
            return real;
        }
        String arms = Config.get().customSkinArms;
        boolean slim = arms.equals("slim") || !arms.equals("wide") && skin.slim;
        return PlayerSkin.insecure(skin.texture, real.cape(), real.elytra(), slim ? PlayerModelType.SLIM : PlayerModelType.WIDE);
    }

    public static boolean usable(String name) {
        return isModel(name) ? model(name) != null || loading(name) : loaded(name).texture != null;
    }

    /** Reads the files again (after adding or replacing some). */
    public static void reload() {
        for (Loaded l : LOADED.values()) {
            if (l.texture != null) {
                Minecraft.getInstance().getTextureManager().release(l.texture.texturePath());
            }
        }
        LOADED.clear();
        for (Optional<Model> m : MODELS.values()) {
            m.ifPresent(x -> Minecraft.getInstance().getTextureManager().release(x.texture()));
        }
        MODELS.clear();
        LOADING.clear();
    }

    private static Loaded load(String name) {
        try {
            NativeImage image = NativeImage.read(Config.readSkin(name));
            int w = image.getWidth();
            int h = image.getHeight();
            if (w < 64 || w > 1024 || w % 64 != 0 || h != w && h * 2 != w) {
                image.close();
                Chat.info("\u00a7c" + name + " is no skin (" + w + "x" + h + ", needs 64x64).");
                return new Loaded(null, false);
            }
            int s = w / 64;
            if (h != w) {
                image = modern(image, s);
            }
            boolean slim = image.getPixel(54 * s, 20 * s) >>> 24 == 0;
            // like vanilla: the lower layer is never see-through
            opaque(image, 0, 0, 32 * s, 16 * s);
            opaque(image, 0, 16 * s, 64 * s, 32 * s);
            opaque(image, 16 * s, 48 * s, 48 * s, 64 * s);
            Identifier id = register(image);
            return new Loaded(new ClientAsset.ResourceTexture(id, id), slim);
        } catch (IOException | RuntimeException e) {
            CleanSkyClient.LOGGER.warn("Could not read skin {}.", name, e);
            Chat.info("\u00a7cCould not read the skin " + name + ".");
            return new Loaded(null, false);
        }
    }


    private static void opaque(NativeImage image, int x1, int y1, int x2, int y2) {
        for (int x = x1; x < x2; x++) {
            for (int y = y1; y < y2; y++) {
                image.setPixel(x, y, image.getPixel(x, y) | 0xFF000000);
            }
        }
    }

    /** Old 64x32 skins: the left arm and leg are the mirrored right ones (same areas as vanilla). */
    private static NativeImage modern(NativeImage old, int s) {
        NativeImage image = new NativeImage(64 * s, 64 * s, true);
        image.copyFrom(old);
        old.close();
        int[][] areas = {{4, 16, 16, 32, 4, 4}, {8, 16, 16, 32, 4, 4}, {0, 20, 24, 32, 4, 12}, {4, 20, 16, 32, 4, 12},
                {8, 20, 8, 32, 4, 12}, {12, 20, 16, 32, 4, 12}, {44, 16, -8, 32, 4, 4}, {48, 16, -8, 32, 4, 4},
                {40, 20, 0, 32, 4, 12}, {44, 20, -8, 32, 4, 12}, {48, 20, -16, 32, 4, 12}, {52, 20, -8, 32, 4, 12}};
        for (int[] a : areas) {
            image.copyRect(a[0] * s, a[1] * s, a[2] * s, a[3] * s, a[4] * s, a[5] * s, true, false);
        }
        return image;
    }
}
