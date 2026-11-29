package net.lostfromsleep.puhu.core.giant;

import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.giant.Giants;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

// A giant obsidian block resists a blast as obsidian, not as the part block's own properties.
@Mixin(ExplosionDamageCalculator.class)
public abstract class GiantExplosionMixin {

    @Inject(method = "getBlockExplosionResistance", at = @At("HEAD"), cancellable = true)
    private void puhu$giantResistance(Explosion explosion, BlockGetter level, BlockPos pos, BlockState state,
                                      FluidState fluid, CallbackInfoReturnable<Optional<Float>> info) {
        if (!Giants.isPart(state)) return;
        Giant giant = Giants.find(level, pos, state);
        if (giant == null) return;
        info.setReturnValue(Optional.of(Math.max(giant.state().getBlock().getExplosionResistance(),
                giant.state().getFluidState().getExplosionResistance())));
    }
}
