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
@Mixin(AirAndWaterRandomPos.class)
public abstract class ScaledAirAndWaterRandomPosMixin {

    @Inject(method = "getPos", at = @At("HEAD"), cancellable = true)
    private static void puhu$pos(PathfinderMob mob, int h, int v, int yOffset, double dx, double dz, double radians,
                                 CallbackInfoReturnable<Vec3> cir) {
        if (ScaledWander.applies(mob)) cir.setReturnValue(ScaledWander.pick(mob, h, v, new Vec3(dx, 0, dz), false));
    }
}
