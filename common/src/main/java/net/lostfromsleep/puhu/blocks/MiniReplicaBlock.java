package net.lostfromsleep.puhu.blocks;

import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
//? if >=1.20.5 {
import net.minecraft.world.level.pathfinder.PathType;
//?} else
/*import net.minecraft.world.level.pathfinder.BlockPathTypes;*/
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.jetbrains.annotations.Nullable;

/**
 * The carrier block of a shrunken mini replica. It draws nothing itself - its block entity's
 * renderer draws the cells inside it - and its collision is each cell's own block shape, shrunk.
 */
public class MiniReplicaBlock extends Block implements EntityBlock {

    //? if >=1.20.5 {
    public static final com.mojang.serialization.MapCodec<MiniReplicaBlock> CODEC = simpleCodec(MiniReplicaBlock::new);
    //?}

    public MiniReplicaBlock(Properties properties) {
        super(properties);
    }

    //? if >=1.20.5 {
    @Override
    protected com.mojang.serialization.MapCodec<? extends Block> codec() {
        return CODEC;
    }
    //?}

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MiniReplicaBlockEntity(pos, state);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity replica
                ? replica.shape(context)
                : Shapes.empty();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity replica
                ? replica.collisionShape(context)
                : Shapes.empty();
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    // Vanilla judges pathability from the state alone, where a carrier has no shape at all.
    // Only NeoForge lets a block answer this per position; see PuhuPlatform.miniReplica.
    @Nullable
    //? if >=1.20.5 {
    public PathType puhu$pathType(BlockState state, BlockGetter level, BlockPos pos) {
        return getCollisionShape(state, level, pos, CollisionContext.empty()).isEmpty() ? PathType.OPEN : PathType.BLOCKED;
    }
    //?} else {
    /*public BlockPathTypes puhu$pathType(BlockState state, BlockGetter level, BlockPos pos) {
        return getCollisionShape(state, level, pos, CollisionContext.empty()).isEmpty() ? BlockPathTypes.OPEN : BlockPathTypes.BLOCKED;
    }
    *///?}
}
