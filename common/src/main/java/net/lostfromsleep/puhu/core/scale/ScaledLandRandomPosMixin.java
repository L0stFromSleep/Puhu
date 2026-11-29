package net.lostfromsleep.puhu.core.scale;

import net.lostfromsleep.puhu.scale.path.ScaledWander;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.ToDoubleFunction;

// A scaled mob's random targets come from its own frame, not the full-size world.
@Mixin(LandRandomPos.class)
public abstract class ScaledLandRandomPosMixin {

    @Inject(method = "getPos(Lnet/minecraft/world/entity/PathfinderMob;IILjava/util/function/ToDoubleFunction;)Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"), cancellable = true)
    private static void puhu$pos(PathfinderMob mob, int h, int v, ToDoubleFunction<?> value, CallbackInfoReturnable<Vec3> cir) {
        if (ScaledWander.applies(mob)) cir.setReturnValue(ScaledWander.pick(mob, h, v, null, true));
    }

    @Inject(method = "getPosTowards", at = @At("HEAD"), cancellable = true)
    private static void puhu$towards(PathfinderMob mob, int h, int v, Vec3 target, CallbackInfoReturnable<Vec3> cir) {
        if (ScaledWander.applies(mob)) cir.setReturnValue(ScaledWander.pick(mob, h, v, target.subtract(mob.position()), true));
    }

    @Inject(method = "getPosAway", at = @At("HEAD"), cancellable = true)
    private static void puhu$away(PathfinderMob mob, int h, int v, Vec3 avoid, CallbackInfoReturnable<Vec3> cir) {
        if (ScaledWander.applies(mob)) cir.setReturnValue(ScaledWander.pick(mob, h, v, mob.position().subtract(avoid), true));
    }
}
