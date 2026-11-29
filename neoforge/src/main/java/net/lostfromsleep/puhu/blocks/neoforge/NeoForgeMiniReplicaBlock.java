package net.lostfromsleep.puhu.blocks.neoforge;

import net.lostfromsleep.puhu.blocks.MiniReplicaBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
//? if >=1.20.5 {
import net.minecraft.world.level.pathfinder.PathType;
//?} else
/*import net.minecraft.world.level.pathfinder.BlockPathTypes;*/
import org.jetbrains.annotations.Nullable;

// A carrier's cells, not its (empty) own state, decide what a pathfinder sees.
public final class NeoForgeMiniReplicaBlock extends MiniReplicaBlock {

    public NeoForgeMiniReplicaBlock(Properties properties) {
        super(properties);
    }

    @Nullable
    @Override
    //? if >=1.20.5 {
    public PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return puhu$pathType(state, level, pos);
    }
    //?} else {
    /*public BlockPathTypes getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return puhu$pathType(state, level, pos);
    }
    *///?}
}
