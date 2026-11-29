package net.lostfromsleep.puhu.scale.path;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// Never placed: a part-filled cube in a scaled region.
public class ScaledPathProxyBlock extends Block {

    //? if >=1.20.5 {
    public static final com.mojang.serialization.MapCodec<ScaledPathProxyBlock> CODEC = simpleCodec(ScaledPathProxyBlock::new);
    //?}

    public ScaledPathProxyBlock(Properties properties) {
        super(properties);
    }

    //? if >=1.20.5 {
    @Override
    protected com.mojang.serialization.MapCodec<? extends Block> codec() {
        return CODEC;
    }
    //?}

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level instanceof ScaledRegion region ? region.shapeAt(pos) : Shapes.empty();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getShape(state, level, pos, context);
    }

    // Like a slab: not walked through, walked on.
    //? if >=1.20.5 {
    @Override
    public boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
    //?} else {
    /*@Override
    public boolean isPathfindable(BlockState state, net.minecraft.world.level.BlockGetter level,
                                  net.minecraft.core.BlockPos pos, PathComputationType type) {
        return false;
    }
    *///?}
}
