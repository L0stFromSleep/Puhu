package net.lostfromsleep.puhu.replica;

import net.lostfromsleep.puhu.Compat;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// A fine carrier's shape sized to the asker: vanilla scans whole shapes on every check.
public final class CarrierShapes {

    // Carriers up to this edge keep one exact shape; past it, shapes are per asker.
    public static final int EXACT_EDGE = 16;
    private static final int REGION_CELLS = 24;
    private static final int COARSE_EDGE = 16;

    private final MiniReplicaBlockEntity owner;
    private int version = -1;
    private VoxelShape exactCollision;
    private VoxelShape exactOutline;
    private final Map<Integer, VoxelShape> coarse = new HashMap<>();
    private final Map<Integer, BitSetDiscreteVoxelShape> grids = new HashMap<>();
    // Many small askers share a carrier: cache regions per key.
    private final Map<Long, VoxelShape> regions = new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, VoxelShape> eldest) {
            return size() > 96;
        }
    };

    private static final ThreadLocal<int[]> RESIZING = ThreadLocal.withInitial(() -> new int[1]);

    public static int resizeDepth() {
        return RESIZING.get()[0];
    }

    public static void enterResize() {
        RESIZING.get()[0]++;
    }

    public static void leaveResize() {
        int[] depth = RESIZING.get();
        depth[0] = Math.max(0, depth[0] - 1);
    }

    public CarrierShapes(MiniReplicaBlockEntity owner) {
        this.owner = owner;
    }

    private void sync() {
        if (version == owner.version()) return;
        version = owner.version();
        exactCollision = null;
        exactOutline = null;
        coarse.clear();
        grids.clear();
        regions.clear();
    }

    public VoxelShape get(CollisionContext context, boolean outline) {
        sync();
        ReplicaCells cells = owner.cells();
        if (cells.isEmpty()) return Shapes.empty();
        int edge = cells.edge();
        if (edge <= EXACT_EDGE) return exact(outline);
        // Resizing merges and re-optimises shapes: give it the cheapest floor, never no floor.
        if (!outline && RESIZING.get()[0] > 0) return coarse(COARSE_EDGE, false);

        Entity entity = context instanceof EntityCollisionContext entityContext ? entityContext.getEntity() : null;
        if (entity == null) return coarse(COARSE_EDGE, outline);

        // What the asker can touch this tick: body plus motion, or its reach when picking.
        AABB body = entity.getBoundingBox();
        AABB reach = outline && entity instanceof Player player ? body.inflate(Compat.reach(player))
                : body.expandTowards(entity.getDeltaMovement()).inflate(2.0 / edge);
        reach = reach.move(-owner.getBlockPos().getX(), -owner.getBlockPos().getY(), -owner.getBlockPos().getZ());
        if (!reach.intersects(0.0, 0.0, 0.0, 1.0, 1.0, 1.0)) return coarse(COARSE_EDGE, outline);

        int x0 = Mth.clamp(Mth.floor(reach.minX * edge), 0, edge - 1);
        int y0 = Mth.clamp(Mth.floor(reach.minY * edge), 0, edge - 1);
        int z0 = Mth.clamp(Mth.floor(reach.minZ * edge), 0, edge - 1);
        int x1 = Mth.clamp(Mth.floor(reach.maxX * edge), 0, edge - 1);
        int y1 = Mth.clamp(Mth.floor(reach.maxY * edge), 0, edge - 1);
        int z1 = Mth.clamp(Mth.floor(reach.maxZ * edge), 0, edge - 1);
        long volume = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);

        // A thin column is cheap however tall: a tiny player falling fast stays exact.
        if (volume <= (long) REGION_CELLS * REGION_CELLS * REGION_CELLS) {
            // Snapped to 8-cell blocks so moving askers hit the cache.
            int ax0 = x0 & ~7;
            int ay0 = y0 & ~7;
            int az0 = z0 & ~7;
            int ax1 = Math.min(edge - 1, x1 | 7);
            int ay1 = Math.min(edge - 1, y1 | 7);
            int az1 = Math.min(edge - 1, z1 | 7);
            long key = ((((((long) ax0 * 257 + ay0) * 257 + az0) * 257 + ax1) * 257 + ay1) * 257 + az1) * 2 + (outline ? 1 : 0);
            return regions.computeIfAbsent(key, k -> region(ax0, ay0, az0, ax1, ay1, az1, outline));
        }
        // Detail by the asker's size, never its speed, so a shape never jumps between ticks.
        double size = outline ? Math.max(reach.getXsize(), reach.getZsize()) : Math.max(body.getXsize(), body.getZsize());
        int across = Math.max(1, (int) (size * edge / 4.0));
        int ratio = Integer.highestOneBit(across);
        return coarse(Math.max(COARSE_EDGE / 2, edge / ratio), outline);
    }

    // A few cells changed: flip their coarse bits in place rather than rebuild every grid.
    public void edited(int[] positions) {
        if (version != owner.version() - 1) {
            sync();
            return;
        }
        version = owner.version();
        exactCollision = null;
        exactOutline = null;
        regions.clear();

        ReplicaCells cells = owner.cells();
        int edge = cells.edge();
        for (Map.Entry<Integer, BitSetDiscreteVoxelShape> entry : grids.entrySet()) {
            boolean outline = (entry.getKey() & 1) == 1;
            int ratio = Math.max(1, edge / (entry.getKey() / 2));
            int across = edge / ratio;
            int tall = outline ? across : edge;
            int ratioY = outline ? ratio : 1;
            BitSetDiscreteVoxelShape grid = entry.getValue();
            for (int i = 0; i + 2 < positions.length; i += 3) {
                int cx = positions[i] / ratio;
                int cy = positions[i + 1] / ratioY;
                int cz = positions[i + 2] / ratio;
                if (filled(cells, cx, cy, cz, ratio, ratioY, outline)) grid.fill(cx, cy, cz);
                else grid.storage.clear((cx * tall + cy) * across + cz);
            }
        }
        // A grid cached as empty has no bits to flip; rebuild it next time.
        coarse.keySet().removeIf(key -> !grids.containsKey(key));
    }

    private VoxelShape exact(boolean outline) {
        if (outline) {
            if (exactOutline == null) exactOutline = CellCollision.outline(owner.cells());
            return exactOutline;
        }
        if (exactCollision == null) exactCollision = CellCollision.build(owner.cells());
        return exactCollision;
    }

    /*
     * Outline: a coarse cube is there if anything is - generous, it only aims.
     * Collision: coarse across, full height, and solid only where every cell beneath is, so it
     * is always inside the true shape and nothing outside the truth is ever inside it.
     */
    private VoxelShape coarse(int lodEdge, boolean outline) {
        int key = lodEdge * 2 + (outline ? 1 : 0);
        VoxelShape cached = coarse.get(key);
        if (cached != null) return cached;

        ReplicaCells cells = owner.cells();
        int edge = cells.edge();
        int ratio = Math.max(1, edge / lodEdge);
        int across = edge / ratio;
        int tall = outline ? across : edge;
        int ratioY = outline ? ratio : 1;
        BitSetDiscreteVoxelShape grid = new BitSetDiscreteVoxelShape(across, tall, across);
        boolean any = false;
        for (int cy = 0; cy < tall; cy++) {
            for (int cx = 0; cx < across; cx++) {
                for (int cz = 0; cz < across; cz++) {
                    if (filled(cells, cx, cy, cz, ratio, ratioY, outline)) {
                        grid.fill(cx, cy, cz);
                        any = true;
                    }
                }
            }
        }
        VoxelShape shape = any ? new CubeVoxelShape(grid) : Shapes.empty();
        coarse.put(key, shape);
        if (any) grids.put(key, grid);
        return shape;
    }

    private static boolean filled(ReplicaCells cells, int cx, int cy, int cz, int ratio, int ratioY, boolean outline) {
        for (int y = cy * ratioY; y < (cy + 1) * ratioY; y++) {
            for (int x = cx * ratio; x < (cx + 1) * ratio; x++) {
                for (int z = cz * ratio; z < (cz + 1) * ratio; z++) {
                    BlockState state = cells.get(x, y, z);
                    boolean solid = outline ? !state.isAir() : CellCollision.boxesOf(state) == CellCollision.CUBE;
                    if (outline && solid) return true;
                    if (!outline && !solid) return false;
                }
            }
        }
        return !outline;
    }

    // Cubes into one bit grid; only partial cells are joined.
    private VoxelShape region(int x0, int y0, int z0, int x1, int y1, int z1, boolean outline) {
        ReplicaCells cells = owner.cells();
        double step = 1.0 / cells.edge();
        int sx = x1 - x0 + 1;
        int sy = y1 - y0 + 1;
        int sz = z1 - z0 + 1;
        BitSetDiscreteVoxelShape grid = new BitSetDiscreteVoxelShape(sx, sy, sz);
        boolean anyCube = false;
        List<VoxelShape> parts = new ArrayList<>();
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    BlockState state = cells.get(x, y, z);
                    if (state.isAir()) continue;
                    AABB[] shape = outline ? CellCollision.CUBE : CellCollision.boxesOf(state);
                    if (shape == CellCollision.CUBE) {
                        grid.fill(x - x0, y - y0, z - z0);
                        anyCube = true;
                        continue;
                    }
                    for (AABB part : shape) {
                        parts.add(Shapes.create((x + part.minX) * step, (y + part.minY) * step, (z + part.minZ) * step,
                                (x + part.maxX) * step, (y + part.maxY) * step, (z + part.maxZ) * step));
                    }
                }
            }
        }
        VoxelShape cubes = anyCube ? new ArrayVoxelShape(grid, axis(x0, sx, step), axis(y0, sy, step), axis(z0, sz, step)) : Shapes.empty();
        if (parts.isEmpty()) return cubes;
        return Shapes.joinUnoptimized(cubes, union(parts, 0, parts.size()), BooleanOp.OR);
    }

    private static it.unimi.dsi.fastutil.doubles.DoubleList axis(int from, int size, double step) {
        double[] at = new double[size + 1];
        for (int i = 0; i <= size; i++) at[i] = (from + i) * step;
        return it.unimi.dsi.fastutil.doubles.DoubleArrayList.wrap(at);
    }

    // The cells' own boxes in a cell range, in block-local space, cube runs merged along X.
    public static void cellBoxes(ReplicaCells cells, int x0, int y0, int z0, int x1, int y1, int z1,
                                 boolean outline, List<AABB> into) {
        double step = 1.0 / cells.edge();
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                int run = -1;
                for (int x = x0; x <= x1 + 1; x++) {
                    BlockState state = x <= x1 ? cells.get(x, y, z) : null;
                    AABB[] shape = state == null || state.isAir() ? null : outline ? CellCollision.CUBE : CellCollision.boxesOf(state);
                    boolean cube = shape == CellCollision.CUBE;
                    if (run >= 0 && !cube) {
                        into.add(new AABB(run * step, y * step, z * step, x * step, (y + 1) * step, (z + 1) * step));
                        run = -1;
                    }
                    if (cube) {
                        if (run < 0) run = x;
                        continue;
                    }
                    if (shape == null) continue;
                    for (AABB part : shape) {
                        into.add(new AABB((x + part.minX) * step, (y + part.minY) * step, (z + part.minZ) * step,
                                (x + part.maxX) * step, (y + part.maxY) * step, (z + part.maxZ) * step));
                    }
                }
            }
        }
    }

    // Exact world-space collision inside a box, carrier cells read directly.
    public static List<AABB> worldBoxes(BlockGetter level, AABB box) {
        List<AABB> result = new ArrayList<>();
        int bx0 = Mth.floor(box.minX);
        int by0 = Mth.floor(box.minY);
        int bz0 = Mth.floor(box.minZ);
        int bx1 = Mth.floor(box.maxX - 1.0e-9);
        int by1 = Mth.floor(box.maxY - 1.0e-9);
        int bz1 = Mth.floor(box.maxZ - 1.0e-9);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int bx = bx0; bx <= bx1; bx++) {
            for (int by = by0; by <= by1; by++) {
                for (int bz = bz0; bz <= bz1; bz++) {
                    pos.set(bx, by, bz);
                    List<AABB> local = new ArrayList<>();
                    if (level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity carrier) {
                        ReplicaCells cells = carrier.cells();
                        int edge = cells.edge();
                        cellBoxes(cells, cell(box.minX - bx, edge), cell(box.minY - by, edge), cell(box.minZ - bz, edge),
                                cell(box.maxX - bx - 1.0e-9, edge), cell(box.maxY - by - 1.0e-9, edge),
                                cell(box.maxZ - bz - 1.0e-9, edge), false, local);
                    } else {
                        local.addAll(level.getBlockState(pos).getCollisionShape(level, pos).toAabbs());
                    }
                    for (AABB part : local) {
                        AABB moved = part.move(bx, by, bz);
                        if (moved.intersects(box)) result.add(moved);
                    }
                }
            }
        }
        return result;
    }

    private static int cell(double offset, int edge) {
        return Mth.clamp(Mth.floor(offset * edge), 0, edge - 1);
    }

    private static VoxelShape union(List<VoxelShape> parts, int from, int to) {
        if (to - from == 1) return parts.get(from);
        int middle = (from + to) >>> 1;
        return Shapes.joinUnoptimized(union(parts, from, middle), union(parts, middle, to), BooleanOp.OR);
    }
}
