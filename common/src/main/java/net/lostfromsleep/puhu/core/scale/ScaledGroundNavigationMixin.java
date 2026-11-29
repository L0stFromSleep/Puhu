package net.lostfromsleep.puhu.core.scale;

import com.google.common.collect.ImmutableSet;
import net.lostfromsleep.puhu.scale.path.ScaledPath;
import net.lostfromsleep.puhu.scale.path.ScaledPathing;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// No snapping a scaled mob's exact target to whole blocks.
@Mixin(GroundPathNavigation.class)
public abstract class ScaledGroundNavigationMixin extends PathNavigation {

    private ScaledGroundNavigationMixin(Mob mob, Level level) {
        super(mob, level);
    }

    @Inject(method = "createPath(Lnet/minecraft/core/BlockPos;I)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("HEAD"), cancellable = true)
    private void puhu$noSnap(BlockPos pos, int accuracy, CallbackInfoReturnable<Path> cir) {
        if (ScaledPathing.unitFor(mob) > 0.0) cir.setReturnValue(createPath(ImmutableSet.of(pos), 8, false, accuracy));
    }

    @Inject(method = "createPath(Lnet/minecraft/world/entity/Entity;I)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("HEAD"))
    private void puhu$stashEntity(Entity entity, int accuracy, CallbackInfoReturnable<Path> cir) {
        ScaledPathing.stash(mob, entity.position());
    }

    @Inject(method = "trimPath", at = @At("HEAD"), cancellable = true)
    private void puhu$noTrim(CallbackInfo ci) {
        if (ScaledPath.frameOf(path) != null) ci.cancel();
    }
}
