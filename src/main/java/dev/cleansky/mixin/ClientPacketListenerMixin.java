package dev.cleansky.mixin;

import dev.cleansky.features.WitherShieldOverlay;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Only reads one field of one incoming packet (which vanilla sound the server told the client to
 * play, at what volume/pitch) to start a 5-second HUD countdown. Nothing here reads, stores or sends
 * anything about the player's account, session or files - same scope as the reference mod's
 * MixinClientPlayNetworkHandler#jooonOnPlaySound, copied as-is (sound/volume/pitch check included).
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @Inject(method = "handleSoundEvent", at = @At("HEAD"))
    private void cleanSky$onPlaySound(ClientboundSoundPacket packet, CallbackInfo ci) {
        if (packet.getSound().value() == SoundEvents.ZOMBIE_VILLAGER_CURE
                && packet.getVolume() == 1.0F
                && Math.abs(packet.getPitch() - 0.6984127F) < 0.001F) {
            WitherShieldOverlay.trigger();
        }
    }
}
