package dev.cleansky.mixin;

import dev.cleansky.features.skyblockpack.SkyblockPack;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Notes whether Hypixel's SkyBlock pack is currently pushed. Read only: never cancels the packet,
 * never answers the server, never downloads anything (unlike the reference mod's cache).
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class SkyblockPackPacketsMixin {
    @Inject(method = "handleResourcePackPush", at = @At("HEAD"))
    private void cleansky$push(ClientboundResourcePackPushPacket packet, CallbackInfo ci) {
        SkyblockPack.onPackPush(packet.url(), packet.id());
    }

    @Inject(method = "handleResourcePackPop", at = @At("TAIL"))
    private void cleansky$pop(ClientboundResourcePackPopPacket packet, CallbackInfo ci) {
        SkyblockPack.onPackPop(packet.id());
    }

    @Inject(method = "onDisconnect", at = @At("TAIL"))
    private void cleansky$disconnect(DisconnectionDetails details, CallbackInfo ci) {
        SkyblockPack.onDisconnect();
    }
}
