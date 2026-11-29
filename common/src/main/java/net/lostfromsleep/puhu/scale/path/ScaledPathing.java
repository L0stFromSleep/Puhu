package net.lostfromsleep.puhu.scale.path;

import net.lostfromsleep.puhu.Compat;
import net.lostfromsleep.puhu.Config;
import net.lostfromsleep.puhu.scale.ScaleSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

// Vanilla's pathfinder, run in a frame where the scaled mob is full size.
public final class ScaledPathing {

    private static final double MIN_UNIT = 1.0 / 4096.0;
    private static final double MAX_UNIT = 0.5;

    // Exact point behind the next block-only createPath.
    private static Object stashOwner;
    private static Vec3 stashed;

    private ScaledPathing() {
    }

    // Excludes age scale, so babies keep vanilla pathing.
    public static float bodyScale(Entity entity) {
        float scale = ScaleSystem.externalWidthScale(entity);
        if (entity instanceof LivingEntity living) scale *= living.getScale();
        return scale;
    }

    // World blocks per frame block, or 0 for vanilla pathing. Below 1 for shrunk mobs, above for grown ones.
    public static double unitFor(Entity entity) {
        if (!Config.scaledMobPathfinding) return 0.0;
        float scale = bodyScale(entity);
        // Power of two: frame blocks stay on the cell grid, or on the giant lattice.
        double unit = Math.pow(2.0, Math.round(Math.log(scale) / Math.log(2.0)));
        if (scale <= Config.scaledPathfindingThreshold) return Mth.clamp(unit, MIN_UNIT, MAX_UNIT);
        if (scale >= Config.grownPathfindingThreshold) {
            return Mth.clamp(unit, 2.0, Integer.highestOneBit(Config.grownPathfindingMaxUnit));
        }
        return 0.0;
    }

    public static boolean isScaledRegion(Object level) {
        return level instanceof ScaledRegion;
    }

    public static void stash(Object mob, Vec3 point) {
        stashOwner = mob;
        stashed = point;
    }

    @Nullable
    public static Path find(Mob mob, Level level, PathFinder finder, Set<BlockPos> targets, float range,
                            int accuracy, float visitedMultiplier, double unit) {
        Vec3 precise = stashOwner == mob ? stashed : null;
        stashOwner = null;
        stashed = null;

        ScaledFrame frame = new ScaledFrame(mob, unit, bodyScale(mob));
        ScaledRegion region = new ScaledRegion(level, frame);
        Map<BlockPos, BlockPos> worldByFrame = new HashMap<>();
        Map<BlockPos, Vec3> goalByFrame = new HashMap<>();
        for (BlockPos target : targets) {
            Vec3 goal = precise != null && Compat.blockPos(precise).equals(target) ? precise : Vec3.atBottomCenterOf(target);
            BlockPos inFrame = frame.frameBlock(goal);
            // A grown mob's frame cube holds the ground the goal stands on; stand on it, as vanilla
            // lifts a goal out of a slab.
            for (int up = 0; up < 2 && unit > 1.0 && !region.isOpen(inFrame); up++) inFrame = inFrame.above();
            worldByFrame.put(inFrame, target);
            goalByFrame.put(inFrame, goal);
        }

        Path path;
        ScaledFrame.activate(frame);
        try {
            path = finder.findPath(region, mob, worldByFrame.keySet(), range, accuracy, visitedMultiplier);
        } finally {
            ScaledFrame.deactivate();
        }
        if (path == null) return null;

        BlockPos frameTarget = path.getTarget();
        BlockPos worldTarget = worldByFrame.getOrDefault(frameTarget, targets.iterator().next());
        Vec3 goal = goalByFrame.getOrDefault(frameTarget, Vec3.atBottomCenterOf(worldTarget));
        ((ScaledPath) path).puhu$attach(frame, worldTarget, goal);
        return path;
    }

    public static float frameSpeed(Mob mob, ScaledFrame frame) {
        return (float) (mob.getSpeed() * ScaleSystem.externalMotionScale(mob) / frame.unit);
    }

    // Only the mob's own frame cube counts, as vanilla counts its own block.
    public static VoxelShape footprintShape(Mob mob, Level level, BlockPos pos, VoxelShape vanilla) {
        double unit = unitFor(mob);
        if (unit <= 0.0) return vanilla;

        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos,
                net.minecraft.world.phys.shapes.CollisionContext.of(mob));
        if (shape.isEmpty()) return shape;

        AABB own = cubeAt(mob.getX(), mob.getY(), mob.getZ(), unit).move(-pos.getX(), -pos.getY(), -pos.getZ()).deflate(1.0e-7);
        VoxelShape result = Shapes.empty();
        for (AABB part : shape.toAabbs()) {
            if (part.intersects(own)) result = Shapes.or(result, Shapes.create(part.intersect(own)));
        }
        return result;
    }

    // The floor inside the frame cube under a waypoint, like vanilla's floor level.
    public static double groundY(Level level, Vec3 at, double unit) {
        // A frame cube is many blocks: the floor is the first solid top down the column under the waypoint.
        if (unit > 1.0) {
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int y = Mth.floor(at.y - 1.0e-6); y >= Mth.floor(at.y - unit); y--) {
                cursor.set(Mth.floor(at.x), y, Mth.floor(at.z));
                VoxelShape shape = level.getBlockState(cursor).getCollisionShape(level, cursor);
                if (!shape.isEmpty()) return y + shape.max(net.minecraft.core.Direction.Axis.Y);
            }
            return at.y;
        }
        AABB below = cubeAt(at.x, at.y - unit * 0.5, at.z, unit).deflate(1.0e-7);
        double top = Double.NEGATIVE_INFINITY;
        for (AABB part : net.lostfromsleep.puhu.replica.CarrierShapes.worldBoxes(level, below)) {
            top = Math.max(top, Math.min(part.maxY, below.maxY));
        }
        return top == Double.NEGATIVE_INFINITY ? at.y : top;
    }

    private static AABB cubeAt(double x, double y, double z, double unit) {
        double minX = Math.floor(x / unit) * unit;
        double minY = Math.floor(y / unit) * unit;
        double minZ = Math.floor(z / unit) * unit;
        return new AABB(minX, minY, minZ, minX + unit, minY + unit, minZ + unit);
    }

}
