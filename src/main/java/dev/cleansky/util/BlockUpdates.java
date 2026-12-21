package dev.cleansky.util;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Block changes the server sends (single block and section updates), handed out on the client thread,
 * like the original's MixinClientPlayNetworkHandler#jooonOnBlockUpdate / jooonSwiftnessBatch.
 * Fed by ClientPacketListenerMixin; read-only.
 */
public final class BlockUpdates {
    private static final List<BiConsumer<BlockPos, BlockState>> LISTENERS = new ArrayList<>();

    private BlockUpdates() {}

    public static void register(BiConsumer<BlockPos, BlockState> listener) {
        LISTENERS.add(listener);
    }

    public static void fire(BlockPos pos, BlockState state) {
        if (!Minecraft.getInstance().isSameThread()) {
            return;
        }
        BlockPos immutable = pos.immutable();
        for (BiConsumer<BlockPos, BlockState> l : LISTENERS) {
            l.accept(immutable, state);
        }
    }
}
