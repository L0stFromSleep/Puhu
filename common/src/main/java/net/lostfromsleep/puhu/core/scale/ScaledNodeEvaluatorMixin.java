package net.lostfromsleep.puhu.core.scale;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.lostfromsleep.puhu.scale.path.ScaledFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.AmphibiousNodeEvaluator;
import net.minecraft.world.level.pathfinder.FlyNodeEvaluator;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
//? if >=1.20.5 {
import net.minecraft.world.level.pathfinder.PathfindingContext;
//?} else
/**/
import net.minecraft.world.level.pathfinder.SwimNodeEvaluator;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Evaluators read the mob in frame units; call sites only, never Entity.
//? if >=1.20.5 {
@Mixin({NodeEvaluator.class, WalkNodeEvaluator.class, SwimNodeEvaluator.class, FlyNodeEvaluator.class,
        AmphibiousNodeEvaluator.class, PathfindingContext.class})
//?} else {
/*@Mixin({NodeEvaluator.class, WalkNodeEvaluator.class, SwimNodeEvaluator.class, FlyNodeEvaluator.class,
        AmphibiousNodeEvaluator.class})
*///?}
public abstract class ScaledNodeEvaluatorMixin {

    @WrapOperation(method = "*", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getX()D"))
    private double puhu$x(Mob mob, Operation<Double> original) {
        ScaledFrame frame = ScaledFrame.forEntity(mob);
        double x = original.call(mob);
        return frame == null ? x : frame.toFrameX(x);
    }

    @WrapOperation(method = "*", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getY()D"))
    private double puhu$y(Mob mob, Operation<Double> original) {
        ScaledFrame frame = ScaledFrame.forEntity(mob);
        double y = original.call(mob);
        return frame == null ? y : frame.toFrameY(y);
    }

    @WrapOperation(method = "*", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getZ()D"))
    private double puhu$z(Mob mob, Operation<Double> original) {
        ScaledFrame frame = ScaledFrame.forEntity(mob);
        double z = original.call(mob);
        return frame == null ? z : frame.toFrameZ(z);
    }

    @WrapOperation(method = "*", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getBlockY()I"))
    private int puhu$blockY(Mob mob, Operation<Integer> original) {
        ScaledFrame frame = ScaledFrame.forEntity(mob);
        return frame == null ? original.call(mob) : net.minecraft.util.Mth.floor(frame.toFrameY(mob.position().y));
    }

    @WrapOperation(method = "*", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;blockPosition()Lnet/minecraft/core/BlockPos;"))
    private BlockPos puhu$blockPosition(Mob mob, Operation<BlockPos> original) {
        ScaledFrame frame = ScaledFrame.forEntity(mob);
        return frame == null ? original.call(mob) : frame.frameBlock(mob.position());
    }

    @WrapOperation(method = "*", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private AABB puhu$box(Mob mob, Operation<AABB> original) {
        ScaledFrame frame = ScaledFrame.forEntity(mob);
        AABB box = original.call(mob);
        return frame == null ? box : frame.toFrame(box);
    }

    @WrapOperation(method = "*", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getBbWidth()F"))
    private float puhu$width(Mob mob, Operation<Float> original) {
        ScaledFrame frame = ScaledFrame.forEntity(mob);
        float width = original.call(mob);
        return frame == null ? width : (float) (width / frame.unit());
    }

    @WrapOperation(method = "*", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getBbHeight()F"))
    private float puhu$height(Mob mob, Operation<Float> original) {
        ScaledFrame frame = ScaledFrame.forEntity(mob);
        float height = original.call(mob);
        return frame == null ? height : (float) (height / frame.unit());
    }

    @WrapOperation(method = "*", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;maxUpStep()F"))
    private float puhu$step(Mob mob, Operation<Float> original) {
        ScaledFrame frame = ScaledFrame.forEntity(mob);
        float step = original.call(mob);
        return frame == null ? step : (float) (step / frame.unit());
    }
}
