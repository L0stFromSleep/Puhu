package net.lostfromsleep.puhu.replica;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A block entity inside a replica, kept for drawing only: its block state, its client-sync data,
 * and where it sits inside its carrier block, in source blocks (0 to shrink-1 on each axis).
 */
public record ReplicaGhost(int x, int y, int z, BlockState state, CompoundTag data) {

    public int key() {
        return (x << 16) | (y << 8) | z;
    }
}
