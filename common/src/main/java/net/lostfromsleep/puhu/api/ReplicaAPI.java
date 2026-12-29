package net.lostfromsleep.puhu.api;

import net.lostfromsleep.puhu.Compat;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.lostfromsleep.puhu.registry.BlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import org.jetbrains.annotations.Nullable;

/**
 * Creating mini replica carriers directly - the sub-grid blocks the scaling and mining systems
 * build automatically - for a mod that wants tiny structures of its own without going through
 * player scaling at all (a doll's house, a diorama, a miniature puzzle board...).
 * <p>
 * A carrier is one real block holding an edge-cubed grid of its own cells, each a
 * {@link BlockState}. Cells render through this mod's own chunk-section renderer and collide as
 * their own shrunk block shapes; the carrier block itself draws and collides as nothing. Once
 * created, edit it through {@link MiniReplicaBlockEntity}'s own public methods - {@code cells()},
 * {@code editCells(...)}, {@code upsample(...)} - the same ones the mining and building systems
 * in this mod use themselves.
 * <p>
 * All calls are server-side; the carrier syncs itself to clients.
 */
public final class ReplicaAPI {

    private ReplicaAPI() {
    }

    /**
     * Client side: skips drawing carriers for any frame the check is true, such as a mod's own
     * reflection or portal pass that re-renders the level.
     */
    public static void skipRenderingWhen(java.util.function.BooleanSupplier check) {
        skipRendering = check;
    }

    public static java.util.function.BooleanSupplier skipRendering = () -> false;

    /** The carrier at pos, or null if the block there is not one. */
    @Nullable
    public static MiniReplicaBlockEntity getCarrier(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity carrier ? carrier : null;
    }

    /** Whether the block at pos is one of this mod's carriers. */
    public static boolean isReplica(BlockGetter level, BlockPos pos) {
        return getCarrier(level, pos) != null;
    }

    /**
     * Places an editable carrier at pos (replacing whatever was there) with a fresh edge-cubed
     * grid, every cell empty. Does nothing and returns null if pos cannot be replaced.
     *
     * @param edge cells per axis; a power of two works best with {@link MiniReplicaBlockEntity#upsample}
     */
    @Nullable
    public static MiniReplicaBlockEntity createEmpty(ServerLevel level, BlockPos pos, int edge) {
        if (!Compat.canBeReplaced(level.getBlockState(pos))) return null;

        level.setBlock(pos, BlockRegistry.MINI_REPLICA.get().defaultBlockState(), 3);
        if (!(level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity created)) return null;
        created.beginBuild(edge, 1);
        created.setEditable(true);
        created.setDenominator(edge);
        return created;
    }

    /**
     * Places a carrier at pos filled uniformly with fill - one block's worth of texture
     * stretched across every cell, the same shape mining a plain block into pixels leaves it in
     * the moment the first pixel comes off.
     */
    @Nullable
    public static MiniReplicaBlockEntity createFilled(ServerLevel level, BlockPos pos, int edge, BlockState fill) {
        MiniReplicaBlockEntity carrier = createEmpty(level, pos, edge);
        if (carrier == null) return null;

        carrier.cells().fillAll(fill, edge);
        carrier.resync();
        return carrier;
    }
}
