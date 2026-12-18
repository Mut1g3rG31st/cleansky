package dev.cleansky.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * Render types for world overlays (ESP boxes etc.). Same pipeline setup as the reference mod's
 * JooonRenderTypes: an "entity translucent" pipeline with depth test switched off for drawing
 * through walls, and vanilla entityTranslucent for normal (depth-tested) drawing. Everything uses
 * a plain white texture so the vertex color is the final color.
 */
public final class CleanSkyRenderTypes {
    public static final Identifier WHITE = Identifier.fromNamespaceAndPath("cleansky", "textures/misc/white.png");

    private static final RenderPipeline NO_DEPTH_PIPELINE = RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath("cleansky", "pipeline/entity_translucent_no_depth"))
                    .withShaderDefine("ALPHA_CUTOUT", 0.1F)
                    .withShaderDefine("PER_FACE_LIGHTING")
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                    .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                    .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
                    .withCull(false)
                    .build());

    private static final RenderType NO_DEPTH = RenderType.create("cleansky_entity_translucent_no_depth",
            RenderSetup.builder(NO_DEPTH_PIPELINE).withTexture("Sampler0", WHITE)
                    .useLightmap().useOverlay().sortOnUpload().createRenderSetup());

    private CleanSkyRenderTypes() {}

    /** Loads the class early so the pipeline is registered during client start-up. */
    public static void init() {}

    public static RenderType esp(boolean throughWalls) {
        return throughWalls ? NO_DEPTH : RenderTypes.entityTranslucent(WHITE);
    }
}
