package dev.cleansky.features.skyblockpack;

import com.mojang.blaze3d.preprocessor.GlslPreprocessor;

/**
 * "Use Minecraft Colors": Hypixel's pack hooks text colors through a shader include named
 * modify_vanilla_color.glsl. This replaces that include with no-op functions (same source text
 * as the reference mod's SkyblockColorPreprocessor); every other include is passed through.
 */
public final class SkyblockColorPreprocessor extends GlslPreprocessor {
    private final GlslPreprocessor original;

    public SkyblockColorPreprocessor(GlslPreprocessor original) {
        this.original = original;
    }

    @Override
    public String applyImport(boolean relative, String name) {
        if (!relative && name.endsWith("modify_vanilla_color.glsl")) {
            return "vec4 getModifiedVanillaColor(vec4 color) { return color; }\n"
                    + "vec4 getModifiedNormalColor(int color, float alpha) { return vec4(0.0); }\n"
                    + "vec4 getModifiedShadowColor(int color, float alpha) { return vec4(0.0); }\n";
        }
        return original.applyImport(relative, name);
    }
}
