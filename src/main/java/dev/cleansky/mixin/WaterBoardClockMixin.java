package dev.cleansky.mixin;

import dev.cleansky.features.dungeons.puzzles.WaterBoardSolver;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Counts server ticks for the Water Board timers (same as the reference mod's WaterBoardClockMixin):
 * only the ping packet's id is read; the vanilla pong reply is untouched, nothing is cancelled,
 * stored or sent.
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class WaterBoardClockMixin {
    @Inject(method = "handlePing", at = @At("TAIL"))
    private void cleansky$waterBoardTick(ClientboundPingPacket packet, CallbackInfo ci) {
        WaterBoardSolver.onServerPing(packet.getId());
    }
}
