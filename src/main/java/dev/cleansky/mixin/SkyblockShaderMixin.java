package dev.cleansky.mixin;

import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import dev.cleansky.features.skyblockpack.SkyblockColorPreprocessor;
import dev.cleansky.features.skyblockpack.SkyblockPack;
import net.minecraft.client.renderer.ShaderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Skyblock Pack "Use Minecraft Colors": wraps the shader include resolver (visual only). */
@Mixin(ShaderManager.class)
public class SkyblockShaderMixin {
    @Inject(method = "createPreprocessor", at = @At("RETURN"), cancellable = true)
    private static void cleansky$colors(CallbackInfoReturnable<GlslPreprocessor> cir) {
        if (SkyblockPack.vanillaColors()) {
            cir.setReturnValue(new SkyblockColorPreprocessor(cir.getReturnValue()));
        }
    }
}
