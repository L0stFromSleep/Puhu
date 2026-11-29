package net.lostfromsleep.puhu.core.scale;

import net.lostfromsleep.puhu.scale.path.ScaledPathing;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Keep a chased entity's exact point, not just its block.
@Mixin({FlyingPathNavigation.class, WallClimberNavigation.class})
public abstract class ScaledEntityTargetNavigationMixin {

    @Inject(method = "createPath(Lnet/minecraft/world/entity/Entity;I)Lnet/minecraft/world/level/pathfinder/Path;",
            at = @At("HEAD"), require = 0)
    private void puhu$stashEntity(Entity entity, int accuracy, CallbackInfoReturnable<Path> cir) {
        ScaledPathing.stash(((PathNavigationAccess) this).puhu$mob(), entity.position());
    }
}
