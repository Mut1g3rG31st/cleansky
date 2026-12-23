package dev.cleansky.mixin;

import dev.cleansky.features.inventory.TooltipScroll;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import org.joml.Vector2i;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Purely visual (user request, not in the original): scrolls tooltips taller than the screen ({@link TooltipScroll}). */
@Mixin(DefaultTooltipPositioner.class)
public abstract class TooltipPositionMixin {

    @Inject(method = "positionTooltip(IIIIII)Lorg/joml/Vector2ic;", at = @At("RETURN"), cancellable = true)
    private void cleanSky$scroll(int screenWidth, int screenHeight, int mouseX, int mouseY, int width, int height,
                                 CallbackInfoReturnable<Vector2ic> cir) {
        if (TooltipScroll.tooTall(screenHeight, height)) {
            cir.setReturnValue(new Vector2i(cir.getReturnValue().x(), TooltipScroll.top(screenHeight, height)));
        }
    }
}
