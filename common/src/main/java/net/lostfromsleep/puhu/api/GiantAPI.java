package net.lostfromsleep.puhu.api;

import net.lostfromsleep.puhu.Compat;
import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.giant.GiantPartBlock;
import net.lostfromsleep.puhu.giant.Giants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import org.jetbrains.annotations.Nullable;
import java.util.function.Predicate;

/**
 * Giant blocks - the supergrid counterpart of {@link ReplicaAPI}'s sub-grid carriers. A giant is
 * one block state blown up to cover a size-cubed cube of real blocks, where size is 2, 4, 8 or 16.
 * <p>
 * Giants sit on their own lattice: the cube a giant fills always starts at a multiple of its size
 * on every axis, the same way a 1/16 cell always starts at a multiple of 1/16. Each real block of
 * the cube is a <i>part</i>; parts collide and outline as their share of the giant block's own
 * shape, mine at the giant block's own hardness and sound like it, and draw as their share of its
 * model through the vanilla chunk renderer. A giant of a full cube can lose single parts (mined
 * out by a smaller player) and stays itself; any other giant (stairs, fences, flowers...) breaks
 * whole when any part goes.
 * <p>
 * Grown players build these automatically (see {@link ScaledBuildingAPI#giantSizeFor}); this is
 * for a mod that wants giant structures of its own. All calls that change the world are
 * server-side; clients are kept in sync automatically.
 */
public final class GiantAPI {

    /** One giant: where its cube starts, how big it is, and what block it is a giant of. */
    public record Info(BlockPos origin, int size, BlockState state) {
    }

    private GiantAPI() {
    }

    /** Whether size is a giant size this mod supports: 2, 4, 8 or 16. */
    public static boolean isValidSize(int size) {
        return Giants.validSize(size);
    }

    /** Whether state is one of this mod's giant part blocks. */
    public static boolean isPart(BlockState state) {
        return Giants.isPart(state);
    }

    /**
     * Whether a block can be made giant. Blocks with block entities, fluids and this mod's own
     * internal blocks cannot.
     */
    public static boolean canBeGiant(BlockState state) {
        return Giants.canBeGiant(state);
    }

    /** The corner of the size-cubed lattice cube holding pos. */
    public static BlockPos latticeOrigin(BlockPos pos, int size) {
        return Giants.origin(pos, size);
    }

    /** The giant the block at pos is a part of, or null if it is not a part of one. */
    @Nullable
    public static Info find(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Giant giant = Giants.find(level, pos, state);
        return giant == null ? null : new Info(Giants.origin(pos, giant.size()), giant.size(), giant.state());
    }

    /**
     * Makes a giant of state in the lattice cube holding pos, filling every spot in it that could
     * be replaced (air, grass, water...) and leaving everything else where it is.
     *
     * @return parts placed; 0 if none could be, or a giant already starts at that corner
     * @throws IllegalArgumentException for a size {@link #isValidSize} rejects, or a state
     *                                  {@link #canBeGiant} rejects
     */
    public static int place(ServerLevel level, BlockPos pos, int size, BlockState state) {
        return place(level, pos, size, state, spot -> Compat.canBeReplaced(level.getBlockState(spot)));
    }

    /**
     * As {@link #place(ServerLevel, BlockPos, int, BlockState)}, with the caller deciding which
     * spots of the cube the giant may take - for example to replace a block as it grows.
     */
    public static int place(ServerLevel level, BlockPos pos, int size, BlockState state, Predicate<BlockPos> free) {
        if (!isValidSize(size)) throw new IllegalArgumentException("Giant size must be 2, 4, 8 or 16, not " + size);
        if (!canBeGiant(state)) throw new IllegalArgumentException("Can't make a giant of " + state);
        return Giants.place(level, Giants.origin(pos, size), size, state, free);
    }

    /** Removes the whole giant that the block at pos is a part of, if it is one. Nothing drops. */
    public static void remove(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (Giants.find(level, pos, state) == null) return;
        int size = GiantPartBlock.size(state);
        Giants.remove(level, Giants.origin(pos, size), size);
    }
}
