package net.lostfromsleep.puhu.replica;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// A carrier's collision from each cell's own block shape.
public final class CellCollision {

    private static final AABB[] NONE = new AABB[0];
    static final AABB[] CUBE = {new AABB(0, 0, 0, 1, 1, 1)};
    private static final Map<BlockState, AABB[]> BOXES = new ConcurrentHashMap<>();

    private CellCollision() {
    }

    public static VoxelShape build(ReplicaCells cells) {
        return shape(cells, false);
    }

    // Every non-air cell as a cube: what is picked and outlined.
    public static VoxelShape outline(ReplicaCells cells) {
        return shape(cells, true);
    }

    // Whole cubes fill one bit grid; only part-filled cells become boxes.
    private static VoxelShape shape(ReplicaCells cells, boolean outline) {
        if (cells.isEmpty()) return Shapes.empty();
        int edge = cells.edge();
        int sectionEdge = cells.sectionEdge();
        double step = 1.0 / edge;
        BitSetDiscreteVoxelShape grid = new BitSetDiscreteVoxelShape(edge, edge, edge);
        boolean anyCube = false;
        List<VoxelShape> parts = new ArrayList<>();

        for (int sy = 0; sy < edge; sy += sectionEdge) {
            for (int sz = 0; sz < edge; sz += sectionEdge) {
                for (int sx = 0; sx < edge; sx += sectionEdge) {
                    if (cells.sectionEmpty(sx, sy, sz)) continue;
                    for (int y = sy; y < sy + sectionEdge; y++) {
                        for (int z = sz; z < sz + sectionEdge; z++) {
                            for (int x = sx; x < sx + sectionEdge; x++) {
                                BlockState state = cells.get(x, y, z);
                                if (state.isAir()) continue;
                                AABB[] boxes = outline ? CUBE : boxesOf(state);
                                if (boxes == CUBE) {
                                    grid.fill(x, y, z);
                                    anyCube = true;
                                    continue;
                                }
                                for (AABB box : boxes) {
                                    parts.add(Shapes.box(
                                            (x + box.minX) * step, (y + box.minY) * step, (z + box.minZ) * step,
                                            (x + box.maxX) * step, (y + box.maxY) * step, (z + box.maxZ) * step));
                                }
                            }
                        }
                    }
                }
            }
        }
        VoxelShape cubes = anyCube ? new CubeVoxelShape(grid) : Shapes.empty();
        if (parts.isEmpty()) return cubes;
        VoxelShape rest = union(parts, 0, parts.size());
        return Shapes.joinUnoptimized(cubes, rest, BooleanOp.OR).optimize();
    }

    // Pairwise, so each join merges shapes of similar size.
    private static VoxelShape union(List<VoxelShape> parts, int from, int to) {
        if (to - from == 1) return parts.get(from);
        int middle = (from + to) >>> 1;
        return Shapes.joinUnoptimized(union(parts, from, middle), union(parts, middle, to), BooleanOp.OR);
    }

    static AABB[] boxesOf(BlockState state) {
        if (state.isAir()) return NONE;
        return BOXES.computeIfAbsent(state, CellCollision::compute);
    }

    private static AABB[] compute(BlockState state) {
        VoxelShape shape;
        try {
            shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
        } catch (RuntimeException error) {
            return CUBE;
        }
        if (shape.isEmpty()) return NONE;

        List<AABB> boxes = shape.toAabbs();
        if (boxes.size() == 1 && isCube(boxes.get(0))) return CUBE;
        return boxes.toArray(AABB[]::new);
    }

    private static boolean isCube(AABB box) {
        return box.minX <= 0 && box.minY <= 0 && box.minZ <= 0 && box.maxX >= 1 && box.maxY >= 1 && box.maxZ >= 1;
    }
}
