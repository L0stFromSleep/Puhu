package net.lostfromsleep.puhu.core.scale;

import net.lostfromsleep.puhu.scale.path.ScaledPathing;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.CollisionGetter;
//? if >=1.20.5 {
import net.minecraft.world.level.pathfinder.PathTypeCache;
import net.minecraft.world.level.pathfinder.PathfindingContext;
//?}
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// The shared path type cache is keyed by world position. 1.20.1 has no PathfindingContext and no
// such cache, so there is nothing to switch off and this applies to nothing there.
//? if >=1.20.5 {
@Mixin(PathfindingContext.class)
public abstract class ScaledPathfindingContextMixin {

    @Shadow @Final @Mutable private PathTypeCache cache;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void puhu$noSharedCache(CollisionGetter level, Mob mob, CallbackInfo ci) {
        if (ScaledPathing.isScaledRegion(level)) this.cache = null;
    }
}
//?} else {
/*@Mixin(net.minecraft.world.level.pathfinder.WalkNodeEvaluator.class)
public abstract class ScaledPathfindingContextMixin {
}
*///?}
