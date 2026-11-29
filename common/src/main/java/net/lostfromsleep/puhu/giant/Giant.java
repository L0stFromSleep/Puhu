package net.lostfromsleep.puhu.giant;

import net.minecraft.world.level.block.state.BlockState;

/**
 * One giant block: the block it is a giant copy of, and how many real blocks it spans along each
 * edge (2, 4, 8 or 16). A giant is aligned to its own lattice - its origin is a multiple of its
 * size on every axis - so it always sits inside a single chunk section.
 */
public record Giant(BlockState state, int size) {
}
