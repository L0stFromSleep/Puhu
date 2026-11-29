package net.lostfromsleep.puhu.core.scale;

import net.lostfromsleep.puhu.scale.path.ScaledWander;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// A scaled mob's random targets come from its own frame, not the full-size world.
@Mixin(DefaultRandomPos.class)
public abstract class ScaledDefaultRandomPosMixin {

    @Inject(method = "getPos", at = @At("HEAD"), cancellable = true)
    private static void puhu$pos(PathfinderMob mob, int h, int v, CallbackInfoReturnable<Vec3> cir) {
        if (ScaledWander.applies(mob)) cir.setReturnValue(ScaledWander.pick(mob, h, v, null, false));
    }

    @Inject(method = "getPosTowards", at = @At("HEAD"), cancellable = true)
    private static void puhu$towards(PathfinderMob mob, int h, int v, Vec3 target, double radians, CallbackInfoReturnable<Vec3> cir) {
        if (ScaledWander.applies(mob)) cir.setReturnValue(ScaledWander.pick(mob, h, v, target.subtract(mob.position()), false));
    }

    @Inject(method = "getPosAway", at = @At("HEAD"), cancellable = true)
    private static void puhu$away(PathfinderMob mob, int h, int v, Vec3 avoid, CallbackInfoReturnable<Vec3> cir) {
        if (ScaledWander.applies(mob)) cir.setReturnValue(ScaledWander.pick(mob, h, v, mob.position().subtract(avoid), false));
    }
}
