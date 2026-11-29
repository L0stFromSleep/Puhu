package net.lostfromsleep.puhu.core.scale;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.lostfromsleep.puhu.scale.ScaleSystem;
import net.lostfromsleep.puhu.scale.path.ScaledPathing;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Pehkui scales melee reach itself; this covers its absence.
@Mixin(Mob.class)
public abstract class ScaledAttackReachMixin {

    //? if >=1.20.2 {
    @WrapOperation(method = "getAttackBoundingBox", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/AABB;inflate(DDD)Lnet/minecraft/world/phys/AABB;"))
    private AABB puhu$scaledReach(AABB box, double x, double y, double z, Operation<AABB> original) {
        if (ScaleSystem.pehkuiLoaded()) return original.call(box, x, y, z);
        float scale = ScaledPathing.bodyScale((Mob) (Object) this);
        return original.call(box, x * scale, y * scale, z * scale);
    }
    //?} else {
    /*// 1.20.1 has no attack box: reach is a squared distance, so it scales by the square.
    @org.spongepowered.asm.mixin.injection.Inject(method = "getMeleeAttackRangeSqr", at = @At("RETURN"), cancellable = true)
    private void puhu$scaledReach(net.minecraft.world.entity.LivingEntity target,
                                  org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Double> info) {
        if (ScaleSystem.pehkuiLoaded()) return;
        float scale = ScaledPathing.bodyScale((Mob) (Object) this);
        info.setReturnValue(info.getReturnValueD() * scale * scale);
    }
    *///?}
}
