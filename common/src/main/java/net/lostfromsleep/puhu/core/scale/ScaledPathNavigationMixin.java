package net.lostfromsleep.puhu.core.scale;

import net.lostfromsleep.puhu.scale.path.ScaledFrame;
import net.lostfromsleep.puhu.scale.path.ScaledPath;
import net.lostfromsleep.puhu.scale.path.ScaledPathing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
//? if >=1.20.5 {
import net.minecraft.world.level.pathfinder.PathType;
//?} else
/*import net.minecraft.world.level.pathfinder.BlockPathTypes;*/
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import org.jetbrains.annotations.Nullable;
import java.util.Set;

// Plans in the frame and follows in it: waypoints, stuck and timeouts.
@Mixin(PathNavigation.class)
public abstract class ScaledPathNavigationMixin {

    @Shadow @Final protected Mob mob;
    @Shadow @Final protected Level level;
    @Shadow @Nullable protected Path path;
    @Shadow protected int tick;
    @Shadow protected int lastStuckCheck;
    @Shadow protected Vec3 lastStuckCheckPos;
    @Shadow protected Vec3i timeoutCachedNode;
    @Shadow protected long timeoutTimer;
    @Shadow protected long lastTimeoutCheck;
    @Shadow protected double timeoutLimit;
    @Shadow protected float maxDistanceToWaypoint;
    @Shadow @Nullable private BlockPos targetPos;
    @Shadow private int reachRange;
    @Shadow private float maxVisitedNodesMultiplier;
    @Shadow @Final private PathFinder pathFinder;
    @Shadow private boolean isStuck;

    @Shadow protected abstract boolean canUpdatePath();
    @Shadow protected abstract Vec3 getTempMobPos();
    @Shadow protected abstract boolean canMoveDirectly(Vec3 from, Vec3 to);
    //? if >=1.20.5 {
    @Shadow public abstract boolean canCutCorner(PathType type);
    //?} elif >=1.20 {
    /*@Shadow public abstract boolean canCutCorner(BlockPathTypes type);*/
    //?} else {
    /*// canCutCorner arrived in 1.20; this is the same predicate it applies.
    @org.spongepowered.asm.mixin.Unique
    private boolean canCutCorner(BlockPathTypes type) {
        return type != BlockPathTypes.DANGER_FIRE && type != BlockPathTypes.DANGER_OTHER
                && type != BlockPathTypes.WALKABLE_DOOR;
    }
    *///?}
    @Shadow public abstract void stop();

    @Shadow
    private void resetStuckTimeout() {
        throw new AssertionError();
    }

    @Shadow
    private void timeoutPath() {
        throw new AssertionError();
    }

    @Unique private Vec3 puhu$goal;

    @Inject(method = "createPath(DDDI)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("HEAD"))
    private void puhu$stashPoint(double x, double y, double z, int accuracy, CallbackInfoReturnable<Path> cir) {
        ScaledPathing.stash(mob, new Vec3(x, y, z));
    }

    @Inject(method = "createPath(Lnet/minecraft/world/entity/Entity;I)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("HEAD"))
    private void puhu$stashEntity(Entity entity, int accuracy, CallbackInfoReturnable<Path> cir) {
        ScaledPathing.stash(mob, entity.position());
    }

    @Inject(method = "recomputePath", at = @At("HEAD"))
    private void puhu$stashGoal(CallbackInfo ci) {
        if (puhu$goal != null && ScaledPath.frameOf(path) != null) ScaledPathing.stash(mob, puhu$goal);
    }

    @Inject(method = "createPath(Ljava/util/Set;IZIF)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("HEAD"), cancellable = true)
    private void puhu$createScaled(Set<BlockPos> targets, int regionPadding, boolean offsetUpward, int accuracy,
                                   float followRange, CallbackInfoReturnable<Path> cir) {
        double unit = ScaledPathing.unitFor(mob);
        if (unit <= 0.0) return;

        if (targets.isEmpty() || mob.getY() < level.getMinBuildHeight() || !canUpdatePath()) {
            cir.setReturnValue(null);
            return;
        }
        if (path != null && !path.isDone() && ScaledPath.frameOf(path) != null && targets.contains(targetPos)) {
            cir.setReturnValue(path);
            return;
        }

        level.getProfiler().push("pathfind_scaled");
        Path found = ScaledPathing.find(mob, level, pathFinder, targets, followRange, accuracy, maxVisitedNodesMultiplier, unit);
        level.getProfiler().pop();
        if (found != null && found.getTarget() != null) {
            targetPos = found.getTarget();
            reachRange = accuracy;
            puhu$goal = ((ScaledPath) found).puhu$worldGoal();
            resetStuckTimeout();
        }
        cir.setReturnValue(found);
    }

    @Inject(method = "followThePath", at = @At("HEAD"), cancellable = true)
    private void puhu$followScaled(CallbackInfo ci) {
        ScaledFrame frame = ScaledPath.frameOf(path);
        if (frame == null) return;
        ci.cancel();

        Vec3 temp = getTempMobPos();
        Vec3 at = frame.toFrame(mob.position());
        float width = (float) (mob.getBbWidth() / frame.unit());
        float reach = width > 0.75F ? width / 2.0F : 0.75F - width / 2.0F;
        maxDistanceToWaypoint = (float) (reach * frame.unit());

        Vec3i next = path.getNextNodePos();
        double offset = ((int) (width + 1)) / 2.0;
        boolean close = Math.abs(at.x - (next.getX() + offset)) <= reach
                && Math.abs(at.z - (next.getZ() + offset)) <= reach
                && Math.abs(at.y - next.getY()) < 1.0;
        if (close || canCutCorner(path.getNextNode().type) && puhu$aheadIsNext(frame, temp)) path.advance();

        puhu$stuckScaled(frame, temp);
    }

    @Unique
    private boolean puhu$aheadIsNext(ScaledFrame frame, Vec3 temp) {
        if (path.getNextNodeIndex() + 1 >= path.getNodeCount()) return false;
        Vec3 here = frame.toFrame(temp);
        Vec3 next = Vec3.atBottomCenterOf(path.getNextNodePos());
        if (!here.closerThan(next, 2.0)) return false;
        if (canMoveDirectly(temp, path.getNextEntityPos(mob))) return true;

        Vec3 after = Vec3.atBottomCenterOf(path.getNodePos(path.getNextNodeIndex() + 1));
        Vec3 toNext = next.subtract(here);
        Vec3 toAfter = after.subtract(here);
        double nextSqr = toNext.lengthSqr();
        if (!(toAfter.lengthSqr() < nextSqr) && !(nextSqr < 0.5)) return false;
        return toAfter.normalize().dot(toNext.normalize()) < 0.0;
    }

    @Inject(method = "doStuckDetection", at = @At("HEAD"), cancellable = true)
    private void puhu$stuckDetection(Vec3 temp, CallbackInfo ci) {
        ScaledFrame frame = ScaledPath.frameOf(path);
        if (frame == null) return;
        ci.cancel();
        puhu$stuckScaled(frame, temp);
    }

    @Unique
    private void puhu$stuckScaled(ScaledFrame frame, Vec3 temp) {
        float speed = ScaledPathing.frameSpeed(mob, frame);
        if (tick - lastStuckCheck > 100) {
            float moved = (speed >= 1.0F ? speed : speed * speed) * 100.0F * 0.25F;
            double world = moved * frame.unit();
            if (temp.distanceToSqr(lastStuckCheckPos) < world * world) {
                isStuck = true;
                stop();
            } else {
                isStuck = false;
            }
            lastStuckCheck = tick;
            lastStuckCheckPos = temp;
        }

        if (path != null && !path.isDone()) {
            Vec3i node = path.getNextNodePos();
            long now = level.getGameTime();
            if (node.equals(timeoutCachedNode)) {
                timeoutTimer += now - lastTimeoutCheck;
            } else {
                timeoutCachedNode = node;
                double distance = frame.toFrame(temp).distanceTo(Vec3.atBottomCenterOf(node));
                timeoutLimit = speed > 0.0F ? distance / speed * 20.0 : 0.0;
            }
            if (timeoutLimit > 0.0 && timeoutTimer > timeoutLimit * 3.0) timeoutPath();
            lastTimeoutCheck = now;
        }
    }

    // Those passes read the world at frame positions.
    @Inject(method = "trimPath", at = @At("HEAD"), cancellable = true)
    private void puhu$noTrim(CallbackInfo ci) {
        if (ScaledPath.frameOf(path) != null) ci.cancel();
    }

    @Inject(method = "getGroundY", at = @At("HEAD"), cancellable = true)
    private void puhu$groundY(Vec3 at, CallbackInfoReturnable<Double> cir) {
        ScaledFrame frame = ScaledPath.frameOf(path);
        if (frame != null) cir.setReturnValue(ScaledPathing.groundY(level, at, frame.unit()));
    }

    @Inject(method = "shouldRecomputePath", at = @At("HEAD"), cancellable = true)
    private void puhu$recomputeNear(BlockPos changed, CallbackInfoReturnable<Boolean> cir) {
        ScaledFrame frame = ScaledPath.frameOf(path);
        if (frame == null || path.isDone() || path.getNodeCount() == 0) return;
        var end = path.getEndNode();
        Vec3 endWorld = frame.toWorld(new Vec3(end.x + 0.5, end.y, end.z + 0.5));
        Vec3 middle = endWorld.add(mob.position()).scale(0.5);
        double radius = (path.getNodeCount() - path.getNextNodeIndex()) * frame.unit() + 0.87;
        cir.setReturnValue(changed.closerToCenterThan(middle, radius));
    }
}
