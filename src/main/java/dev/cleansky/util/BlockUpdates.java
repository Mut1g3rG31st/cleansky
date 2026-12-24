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

    /** @see #registerChange */
    public interface Change {
        void accept(BlockPos pos, BlockState old, BlockState state);
    }

    private static final List<Change> CHANGES = new ArrayList<>();

    private BlockUpdates() {}

    /**
     * Only real changes of the client world, old state included. Unlike the packets, a block the server just sends again
     * (it does so for every block you click) isn't reported, and your own click shows up at once. Fed by LevelChunkMixin.
     */
    public static void registerChange(Change listener) {
        CHANGES.add(listener);
    }

    public static void changed(net.minecraft.world.level.Level level, BlockPos pos, BlockState old, BlockState state) {
        Minecraft mc = Minecraft.getInstance();
        if (!level.isClientSide() || level != mc.level || !mc.isSameThread()) {
            return;
        }
        BlockPos immutable = pos.immutable();
        for (Change l : CHANGES) {
            l.accept(immutable, old, state);
        }
    }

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
