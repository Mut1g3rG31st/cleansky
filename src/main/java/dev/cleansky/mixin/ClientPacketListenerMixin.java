package dev.cleansky.mixin;

import dev.cleansky.features.Melody;
import dev.cleansky.features.dungeons.puzzles.TeleportMazeSolver;
import dev.cleansky.features.dungeons.terminals.TerminalSolver;
import dev.cleansky.features.rift.DanceRoomSolver;
import dev.cleansky.features.WitherShieldOverlay;
import dev.cleansky.features.dungeons.secrets.SecretWaypoints;
import net.minecraft.client.multiplayer.ClientPacketListener;
import dev.cleansky.util.BlockUpdates;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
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
 *
 * <p>Second injection (Secret Waypoints, like the original's MixinSecretWaypointPackets#onSound): at
 * TAIL, on the client thread, the same sound packet is handed to SecretWaypoints, which only compares
 * the sound ID/volume and position with its bat secrets. Nothing is cancelled, stored or sent.
 *
 * <p>Auto Melody (like the original's MixinClientPlayNetworkHandler#jooonOnSlotUpdate / jooonOnSetTime):
 * reads which item the server puts into a container slot and the world game time (for the TPS
 * display). Read-only; nothing is cancelled or sent from here.
 *
 * <p>Dance Room Solver (original: DRSv2.onSoundPacket): the TAIL sound injection also hands the
 * sound ID/volume/pitch to DanceRoomSolver to detect beats. Read-only.
 *
 * <p>Teleport Maze Solver (original: MixinSecretWaypointPackets / TeleportMazeSolver.onPositionPacket):
 * at TAIL of handleMovePlayer, reads the teleport target position and view direction. Read-only.
 *
 * <p>Block updates (original: jooonOnBlockUpdate / jooonSwiftnessBatch): at TAIL of handleBlockUpdate and
 * handleChunkBlocksUpdate, the changed positions and states go to util/BlockUpdates (used by Mastery).
 * Read-only; nothing is cancelled or sent.
 *
 * <p>Terminal Solver (original: JynTerminalSolver.onSlotPacket / onContentPacket): at TAIL, which slots of the open
 * window the server just changed, so the solution is updated at once instead of on the next tick. Read-only.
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

    @Inject(method = "handleSoundEvent", at = @At("TAIL"))
    private void cleanSky$secretWaypointSound(ClientboundSoundPacket packet, CallbackInfo ci) {
        SecretWaypoints.onSound(packet);
        DanceRoomSolver.onSoundPacket(packet);
        dev.cleansky.features.SpringBoots.onSound(packet);
    }

    /** Diana burrows and M7 dragons: type, place and values of a particle. Read-only. */
    @Inject(method = "handleParticleEvent", at = @At("TAIL"))
    private void cleanSky$burrowParticle(net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        dev.cleansky.features.diana.BurrowHelper.onParticle(packet);
        dev.cleansky.features.dungeons.M7Dragons.onParticle(packet);
    }

    @Inject(method = "handleContainerSetSlot", at = @At("HEAD"))
    private void cleanSky$melodySlot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        Melody.onSlotPacket(packet);
    }

    @Inject(method = "handleContainerSetSlot", at = @At("TAIL"))
    private void cleanSky$terminalSlot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        TerminalSolver.onServerSlots(packet.getContainerId(), packet.getSlot());
    }

    @Inject(method = "handleContainerContent", at = @At("TAIL"))
    private void cleanSky$terminalContent(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        TerminalSolver.onServerSlots(packet.containerId(), -1);
    }

    @Inject(method = "handleSetTime", at = @At("HEAD"))
    private void cleanSky$melodyTime(ClientboundSetTimePacket packet, CallbackInfo ci) {
        Melody.onSetTimePacket(packet);
    }

    /** Answer to the game's own ping request (util/Ping). Read-only. */
    @Inject(method = "handlePongResponse", at = @At("TAIL"))
    private void cleanSky$pong(ClientboundPongResponsePacket packet, CallbackInfo ci) {
        dev.cleansky.util.Ping.onPong(packet.time());
    }

    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void cleanSky$teleportMaze(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        TeleportMazeSolver.onPositionPacket(packet);
    }

    @Inject(method = "handleBlockUpdate", at = @At("TAIL"))
    private void cleanSky$blockUpdate(ClientboundBlockUpdatePacket packet, CallbackInfo ci) {
        BlockUpdates.fire(packet.getPos(), packet.getBlockState());
    }

    @Inject(method = "handleChunkBlocksUpdate", at = @At("TAIL"))
    private void cleanSky$sectionUpdate(ClientboundSectionBlocksUpdatePacket packet, CallbackInfo ci) {
        packet.runUpdates(BlockUpdates::fire);
    }
}
