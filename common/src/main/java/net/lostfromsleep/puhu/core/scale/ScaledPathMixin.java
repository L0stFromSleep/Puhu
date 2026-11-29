package net.lostfromsleep.puhu.core.scale;

import net.lostfromsleep.puhu.scale.path.ScaledFrame;
import net.lostfromsleep.puhu.scale.path.ScaledPath;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

// Scaled paths answer in world positions.
@Mixin(Path.class)
public abstract class ScaledPathMixin implements ScaledPath {

    @Shadow @Final private List<Node> nodes;

    @Unique private ScaledFrame puhu$frame;
    @Unique private BlockPos puhu$worldTarget;
    @Unique private Vec3 puhu$worldGoal;

    @Override
    public ScaledFrame puhu$frame() {
        return puhu$frame;
    }

    @Override
    public Vec3 puhu$worldGoal() {
        return puhu$worldGoal;
    }

    @Override
    public void puhu$attach(ScaledFrame frame, BlockPos worldTarget, Vec3 worldGoal) {
        this.puhu$frame = frame;
        this.puhu$worldTarget = worldTarget;
        this.puhu$worldGoal = worldGoal;
    }

    @Inject(method = "getEntityPosAtNode", at = @At("HEAD"), cancellable = true)
    private void puhu$worldPosAtNode(Entity entity, int index, CallbackInfoReturnable<Vec3> cir) {
        ScaledFrame frame = puhu$frame;
        if (frame == null) return;
        Node node = nodes.get(index);
        double offset = (int) (entity.getBbWidth() / frame.unit() + 1.0F) * 0.5;
        cir.setReturnValue(new Vec3(frame.toWorldX(node.x + offset), frame.toWorldY(node.y), frame.toWorldZ(node.z + offset)));
    }

    @Inject(method = "getTarget", at = @At("HEAD"), cancellable = true)
    private void puhu$worldTarget(CallbackInfoReturnable<BlockPos> cir) {
        if (puhu$frame != null && puhu$worldTarget != null) cir.setReturnValue(puhu$worldTarget);
    }
}
