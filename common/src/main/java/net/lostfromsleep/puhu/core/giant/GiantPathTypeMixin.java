package net.lostfromsleep.puhu.core.giant;

import net.lostfromsleep.puhu.blocks.MiniReplicaBlock;
import net.lostfromsleep.puhu.giant.GiantPartBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
//? if >=1.20.5 {
import net.minecraft.world.level.pathfinder.PathType;
//?} else
/*import net.minecraft.world.level.pathfinder.BlockPathTypes;*/
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla judges pathability from the block state alone, which knows nothing of a giant's shape or
 * a carrier's cells. NeoForge lets a block answer per position through its block extensions; this
 * is the same answer at the vanilla call site, so mobs path correctly on every loader.
 */
@Mixin(WalkNodeEvaluator.class)
public abstract class GiantPathTypeMixin {

    //? if >=1.20.5 {
    @Inject(method = "getPathTypeFromState", at = @At("HEAD"), cancellable = true)
    private static void puhu$pathType(BlockGetter level, BlockPos pos, CallbackInfoReturnable<PathType> info) {
        BlockState state = level.getBlockState(pos);
        PathType type = null;
        if (state.getBlock() instanceof GiantPartBlock part) type = part.puhu$pathType(state, level, pos);
        else if (state.getBlock() instanceof MiniReplicaBlock carrier) type = carrier.puhu$pathType(state, level, pos);
        if (type != null) info.setReturnValue(type);
    }
    //?} else {
    /*@Inject(method = "getBlockPathTypeRaw", at = @At("HEAD"), cancellable = true)
    private static void puhu$pathType(BlockGetter level, BlockPos pos, CallbackInfoReturnable<BlockPathTypes> info) {
        BlockState state = level.getBlockState(pos);
        BlockPathTypes type = null;
        if (state.getBlock() instanceof GiantPartBlock part) type = part.puhu$pathType(state, level, pos);
        else if (state.getBlock() instanceof MiniReplicaBlock carrier) type = carrier.puhu$pathType(state, level, pos);
        if (type != null) info.setReturnValue(type);
    }
    *///?}
}
