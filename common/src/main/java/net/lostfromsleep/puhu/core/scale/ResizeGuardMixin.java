package net.lostfromsleep.puhu.core.scale;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.lostfromsleep.puhu.replica.CarrierShapes;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

// A resize merges and re-optimises every nearby shape; a fine carrier's would take minutes.
@Mixin(Entity.class)
public abstract class ResizeGuardMixin {

    // Wraps the whole method, so a mod that cancels it early still lets the guard go.
    @WrapMethod(method = "refreshDimensions")
    private void puhu$guardResize(Operation<Void> original) {
        CarrierShapes.enterResize();
        try {
            original.call();
        } finally {
            CarrierShapes.leaveResize();
        }
    }
}
