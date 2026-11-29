package net.lostfromsleep.puhu.core.scale;

import net.lostfromsleep.puhu.scale.path.ScaledWander;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.util.AirAndWaterRandomPos;
import net.minecraft.world.entity.ai.util.AirRandomPos;
import net.minecraft.world.entity.ai.util.HoverRandomPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Flying and swimming targets for a scaled mob, from its own frame.
@Mixin(AirRandomPos.class)
public abstract class ScaledAirRandomPosMixin {

    @Inject(method = "getPosTowards", at = @At("HEAD"), cancellable = true)
    private static void puhu$towards(PathfinderMob mob, int h, int v, int yOffset, Vec3 target, double radians,
                                     CallbackInfoReturnable<Vec3> cir) {
        if (ScaledWander.applies(mob)) cir.setReturnValue(ScaledWander.pick(mob, h, v, target.subtract(mob.position()), false));
    }
}
