package net.lostfromsleep.puhu.core.giant;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.lostfromsleep.puhu.giant.ClientGiants;
import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.giant.Giants;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Breaking a giant part cracks and sounds like the giant's own block, not the part placeholder.
@Mixin(LevelRenderer.class)
public abstract class GiantBreakEffectsMixin {

    @WrapOperation(method = "levelEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;stateById(I)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState puhu$giantBreakState(int id, Operation<BlockState> original, int type, BlockPos pos, int data) {
        BlockState state = original.call(id);
        if (!Giants.isPart(state)) return state;
        Giant giant = ClientGiants.find(pos, state);
        return giant == null ? state : giant.state();
    }
}
