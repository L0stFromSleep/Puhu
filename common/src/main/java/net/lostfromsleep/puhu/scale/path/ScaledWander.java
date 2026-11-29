package net.lostfromsleep.puhu.scale.path;

import net.lostfromsleep.puhu.Compat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.util.RandomPos;
//? if >=1.20.5 {
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
//?} else
/*import net.minecraft.world.level.pathfinder.BlockPathTypes;*/
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;

// Wander, flee and approach targets picked in the mob's own frame, by vanilla's rules.
public final class ScaledWander {

    private static final int TRIES = 10;

    private ScaledWander() {
    }

    public static boolean applies(PathfinderMob mob) {
        return ScaledPathing.unitFor(mob) > 0.0;
    }

    // direction: world direction to keep to, or null; ground: must be standable.
    @Nullable
    public static Vec3 pick(PathfinderMob mob, int horizontal, int vertical, @Nullable Vec3 direction, boolean ground) {
        double unit = ScaledPathing.unitFor(mob);
        ScaledFrame frame = new ScaledFrame(mob, unit, ScaledPathing.bodyScale(mob));
        ScaledRegion region = new ScaledRegion(Compat.levelOf(mob), frame);
        ScaledFrame.activate(frame);
        try {
            // 1.20.1 asks the evaluator for a path type with the region itself, not a context.
            //? if >=1.20.5 {
            PathfindingContext context = new PathfindingContext(region, mob);
            //?} else
            /*ScaledRegion context = region;*/
            BlockPos origin = frame.frameBlock(mob.position());
            for (int i = 0; i < TRIES; i++) {
                BlockPos offset = RandomPos.generateRandomDirection(mob.getRandom(), horizontal, vertical);
                if (direction != null && offset.getX() * direction.x + offset.getZ() * direction.z < 0.0) continue;
                BlockPos found = ground ? standable(context, mob, origin.offset(offset), vertical)
                        : open(context, mob, origin.offset(offset));
                if (found != null) return frame.toWorld(Vec3.atBottomCenterOf(found));
            }
            return null;
        } finally {
            ScaledFrame.deactivate();
        }
    }

    //? if >=1.20.5 {
    @Nullable
    private static BlockPos standable(PathfindingContext context, PathfinderMob mob, BlockPos start, int vertical) {
        for (int dy = vertical; dy >= -vertical; dy--) {
            BlockPos at = start.offset(0, dy, 0);
            PathType type = WalkNodeEvaluator.getPathTypeStatic(context, at.mutable());
            if (type == PathType.WALKABLE && mob.getPathfindingMalus(type) == 0.0F) return at;
        }
        return null;
    }

    @Nullable
    private static BlockPos open(PathfindingContext context, PathfinderMob mob, BlockPos at) {
        PathType type = WalkNodeEvaluator.getPathTypeStatic(context, at.mutable());
        return (type == PathType.OPEN || type == PathType.WALKABLE) && mob.getPathfindingMalus(type) >= 0.0F ? at : null;
    }
    //?} else {
    /*@Nullable
    private static BlockPos standable(ScaledRegion context, PathfinderMob mob, BlockPos start, int vertical) {
        for (int dy = vertical; dy >= -vertical; dy--) {
            BlockPos at = start.offset(0, dy, 0);
            BlockPathTypes type = WalkNodeEvaluator.getBlockPathTypeStatic(context, at.mutable());
            if (type == BlockPathTypes.WALKABLE && mob.getPathfindingMalus(type) == 0.0F) return at;
        }
        return null;
    }

    @Nullable
    private static BlockPos open(ScaledRegion context, PathfinderMob mob, BlockPos at) {
        BlockPathTypes type = WalkNodeEvaluator.getBlockPathTypeStatic(context, at.mutable());
        return (type == BlockPathTypes.OPEN || type == BlockPathTypes.WALKABLE) && mob.getPathfindingMalus(type) >= 0.0F ? at : null;
    }
    *///?}
}
