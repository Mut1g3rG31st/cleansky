package dev.cleansky.mixin;

import dev.cleansky.dojo.PlayerController;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Turns the camera the way the original's MouseHandlerSyntheticTurnMixin does: right before vanilla turns
 * the player for this frame, the controller's pending rotation is added as extra mouse movement, so the
 * turn goes through vanilla's own sensitivity math, frame by frame, like a real mouse.
 *
 * Reads only the mouse movement of this frame. Sends nothing, touches no session/account data.
 * The original's background turning (alt-tabbed window) is left out; PlayerController does a simple
 * per-tick fallback for that case instead.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerTurnMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method = "turnPlayer", at = @At("HEAD"))
    private void cleanSky$syntheticTurn(double deltaTime, CallbackInfo ci) {
        double[] turn = PlayerController.mouseTurn(accumulatedDX, accumulatedDY);
        if (turn != null) {
            accumulatedDX += turn[0];
            accumulatedDY += turn[1];
        }
    }
}
