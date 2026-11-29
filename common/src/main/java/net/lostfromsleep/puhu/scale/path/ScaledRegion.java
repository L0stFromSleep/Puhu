package net.lostfromsleep.puhu.scale.path;

import net.lostfromsleep.puhu.Compat;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.giant.Giants;
import net.lostfromsleep.puhu.replica.ReplicaCells;
import net.lostfromsleep.puhu.registry.BlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.jetbrains.annotations.Nullable;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

// The world in frame blocks: real states where they fit, clipped proxies elsewhere.
final class ScaledRegion extends PathNavigationRegion {

    private record Cube(BlockState state, FluidState fluid, @Nullable VoxelShape shape) {}

    private static final double EPSILON = 1.0e-7;

    private final Level world;
    private final ScaledFrame frame;
    private final Long2ObjectOpenHashMap<Cube> cubes = new Long2ObjectOpenHashMap<>();

    ScaledRegion(Level world, ScaledFrame frame) {
        super(world, frame.mob.blockPosition(), frame.mob.blockPosition());
        this.world = world;
        this.frame = frame;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return cube(pos).state();
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return cube(pos).fluid();
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public BlockGetter getChunkForCollisions(int chunkX, int chunkZ) {
        return this;
    }

    @Override
    public List<VoxelShape> getEntityCollisions(@Nullable Entity entity, AABB box) {
        return List.of();
    }

    // Asked of the world at world scale, no entity context.
    @Override
    public boolean noCollision(@Nullable Entity entity, AABB box) {
        AABB world = frame.toWorld(box);
        if (!this.world.getWorldBorder().isWithinBounds(world)) return false;
        if (frame.unit <= 1.0) return net.lostfromsleep.puhu.replica.CarrierShapes.worldBoxes(this.world, world.deflate(EPSILON)).isEmpty();

        // A grown mob's box covers thousands of blocks; ask the frame cubes, already worked out.
        VoxelShape asked = Shapes.create(box.deflate(EPSILON));
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                Mth.floor(box.maxX - EPSILON), Mth.floor(box.maxY - EPSILON), Mth.floor(box.maxZ - EPSILON))) {
            Cube cube = cube(pos);
            VoxelShape shape = cube.shape() != null ? cube.shape()
                    : cube.state().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (!shape.isEmpty() && Shapes.joinIsNotEmpty(shape.move(pos.getX(), pos.getY(), pos.getZ()), asked, BooleanOp.AND)) {
                return false;
            }
        }
        return true;
    }

    boolean isOpen(BlockPos pos) {
        Cube cube = cube(pos);
        return cube.shape() == null && cube.state().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    VoxelShape shapeAt(BlockPos pos) {
        VoxelShape shape = cube(pos).shape();
        return shape == null ? Shapes.empty() : shape;
    }

    private Cube cube(BlockPos pos) {
        long key = pos.asLong();
        Cube cube = cubes.get(key);
        if (cube == null) {
            cube = compute(pos.getX(), pos.getY(), pos.getZ());
            cubes.put(key, cube);
        }
        return cube;
    }

    private Cube compute(int x, int y, int z) {
        if (frame.unit > 1.0) return computeCoarse(x, y, z);
        AABB box = frame.worldCube(x, y, z);
        Vec3 centre = box.getCenter();
        BlockPos at = Compat.blockPos(centre);
        if (world.isOutsideBuildHeight(at)) return new Cube(Blocks.AIR.defaultBlockState(), Fluids.EMPTY.defaultFluidState(), null);
        if (!world.hasChunkAt(at)) return new Cube(Blocks.BEDROCK.defaultBlockState(), Fluids.EMPTY.defaultFluidState(), null);

        BlockState source = world.getBlockState(at);
        double sourceSize = 1.0;
        // A giant's part is its giant's block, as far as anything walking on it can tell.
        if (Giants.isPart(source)) {
            Giant giant = Giants.find(world, at, source);
            source = giant == null ? Blocks.STONE.defaultBlockState() : giant.state();
        }
        if (source.is(BlockRegistry.MINI_REPLICA.get()) && world.getBlockEntity(at) instanceof MiniReplicaBlockEntity carrier) {
            ReplicaCells cells = carrier.cells();
            int edge = cells.edge();
            source = cells.get(cellIndex(centre.x - at.getX(), edge), cellIndex(centre.y - at.getY(), edge),
                    cellIndex(centre.z - at.getZ(), edge));
            sourceSize = 1.0 / edge;
        }
        FluidState fluid = source.getFluidState();

        // Exactly one replica cell: that cell's own block.
        if (sourceSize < 1.0 && Math.abs(sourceSize - frame.unit) < EPSILON) return new Cube(source, fluid, null);

        VoxelShape clipped = clip(box);
        if (clipped.isEmpty()) {
            boolean passable = source.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
            return new Cube(passable ? source : Blocks.AIR.defaultBlockState(), fluid, null);
        }
        if (Block.isShapeFullBlock(clipped)) {
            boolean cube = Block.isShapeFullBlock(source.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
            return new Cube(cube ? source : Blocks.STONE.defaultBlockState(), fluid, null);
        }
        return new Cube(BlockRegistry.SCALED_PATH_PROXY.get().defaultBlockState(), fluid, clipped);
    }

    /*
     * A grown mob's frame cube is unit^3 real blocks, each one cell of its shape: solid if the
     * block stands at least half its height, so slabs and fences are steps, carpets are floor.
     * Frames sit on the unit lattice, so a cube is always inside one chunk section, and a section
     * of nothing but air or nothing but full blocks answers without looking at a single block.
     */
    private Cube computeCoarse(int x, int y, int z) {
        AABB box = frame.worldCube(x, y, z);
        BlockPos origin = Compat.blockPos(box.minX + EPSILON, box.minY + EPSILON, box.minZ + EPSILON);
        int unit = (int) Math.round(frame.unit);
        BlockPos centre = origin.offset(unit / 2, unit / 2, unit / 2);
        if (!world.hasChunkAt(origin)) return new Cube(Blocks.BEDROCK.defaultBlockState(), Fluids.EMPTY.defaultFluidState(), null);
        FluidState fluid = world.getFluidState(centre);
        BlockState open = fluid.isEmpty() ? Blocks.AIR.defaultBlockState() : fluid.createLegacyBlock();

        int sectionIndex = world.getSectionIndex(origin.getY());
        LevelChunkSection section = null;
        if (sectionIndex >= 0 && sectionIndex < world.getSectionsCount()) {
            section = world.getChunkAt(origin).getSection(sectionIndex);
            if (section.hasOnlyAir()) return new Cube(Blocks.AIR.defaultBlockState(), Fluids.EMPTY.defaultFluidState(), null);
            if (!section.maybeHas(state -> !state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO))) {
                return new Cube(Blocks.STONE.defaultBlockState(), fluid, null);
            }
        }

        BitSetDiscreteVoxelShape grid = new BitSetDiscreteVoxelShape(unit, unit, unit);
        int solid = 0;
        // Most blocks are the same few states; only position-dependent shapes need asking each time.
        Map<BlockState, Boolean> solidity = new IdentityHashMap<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy < unit; dy++) {
            for (int dz = 0; dz < unit; dz++) {
                for (int dx = 0; dx < unit; dx++) {
                    cursor.setWithOffset(origin, dx, dy, dz);
                    BlockState state = section != null
                            ? section.getBlockState(cursor.getX() & 15, cursor.getY() & 15, cursor.getZ() & 15)
                            : world.getBlockState(cursor);
                    if (state.isAir()) continue;
                    boolean filled = state.getBlock().hasDynamicShape() || state.hasBlockEntity() ? standsHalf(state.getCollisionShape(world, cursor))
                            : solidity.computeIfAbsent(state, s -> standsHalf(s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)));
                    if (!filled) continue;
                    grid.fill(dx, dy, dz);
                    solid++;
                }
            }
        }
        if (solid == 0) return new Cube(open, fluid, null);
        if (solid == unit * unit * unit) return new Cube(Blocks.STONE.defaultBlockState(), fluid, null);
        return new Cube(BlockRegistry.SCALED_PATH_PROXY.get().defaultBlockState(), fluid, new CubeVoxelShape(grid));
    }

    private static boolean standsHalf(VoxelShape shape) {
        return !shape.isEmpty() && shape.max(net.minecraft.core.Direction.Axis.Y) >= 0.5;
    }

    private static int cellIndex(double offset, int edge) {
        return Mth.clamp(Mth.floor(offset * edge), 0, edge - 1);
    }

    private VoxelShape clip(AABB box) {
        double unit = frame.unit;
        VoxelShape result = Shapes.empty();
        {
            for (AABB part : net.lostfromsleep.puhu.replica.CarrierShapes.worldBoxes(world, box.deflate(EPSILON))) {
                double minX = Math.max(part.minX, box.minX);
                double minY = Math.max(part.minY, box.minY);
                double minZ = Math.max(part.minZ, box.minZ);
                double maxX = Math.min(part.maxX, box.maxX);
                double maxY = Math.min(part.maxY, box.maxY);
                double maxZ = Math.min(part.maxZ, box.maxZ);
                if (maxX - minX < EPSILON || maxY - minY < EPSILON || maxZ - minZ < EPSILON) continue;
                result = Shapes.joinUnoptimized(result, Shapes.box(
                        clamp01((minX - box.minX) / unit), clamp01((minY - box.minY) / unit), clamp01((minZ - box.minZ) / unit),
                        clamp01((maxX - box.minX) / unit), clamp01((maxY - box.minY) / unit), clamp01((maxZ - box.minZ) / unit)),
                        BooleanOp.OR);
            }
        }
        return result.isEmpty() ? Shapes.empty() : result.optimize();
    }

    private static double clamp01(double value) {
        return Mth.clamp(value, 0.0, 1.0);
    }
}
