package net.lostfromsleep.puhu.core.scale;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.lostfromsleep.puhu.scale.path.ScaledPathing;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

// Jump checks in the mob's own size, not whole blocks.
@Mixin(MoveControl.class)
public abstract class ScaledMoveControlMixin {

    @Shadow @Final protected Mob mob;

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F"))
    private float puhu$closeEnoughToJump(float minimum, float width, Operation<Float> original) {
        if (ScaledPathing.unitFor(mob) <= 0.0) return original.call(minimum, width);
        float scale = ScaledPathing.bodyScale(mob);
        return original.call(minimum * scale * scale, width);
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape puhu$shapeUnderfoot(BlockState state, BlockGetter level, BlockPos pos, Operation<VoxelShape> original) {
        VoxelShape vanilla = original.call(state, level, pos);
        return level instanceof Level world ? ScaledPathing.footprintShape(mob, world, pos, vanilla) : vanilla;
    }
}
