package net.lostfromsleep.puhu.giant;

import net.lostfromsleep.puhu.blocks.MiniReplicaBlock;
import net.lostfromsleep.puhu.registry.BlockRegistry;
import net.lostfromsleep.puhu.scale.building.MiningCredit;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
//? if >=1.20.5 {
import net.minecraft.world.level.chunk.status.ChunkStatus;
//?} else
/*import net.minecraft.world.level.chunk.ChunkStatus;*/
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import dev.architectury.platform.Platform;
import dev.architectury.utils.Env;

import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

// Giant blocks: one block state spread over a size^3 lattice cube of real part blocks.
public final class Giants {

    public static final int MAX_SIZE = 16;

    private record SliceKey(BlockState state, int size, int x, int y, int z, boolean collision) {}

    private static final Map<SliceKey, VoxelShape> SLICES = new ConcurrentHashMap<>();
    // Origins whose parts are being torn down together, so each removal doesn't start another.
    private static final Set<Long> CASCADING = ConcurrentHashMap.newKeySet();

    private Giants() {
    }

    public static boolean validSize(int size) {
        return size >= 2 && size <= MAX_SIZE && Integer.bitCount(size) == 1;
    }

    public static BlockPos origin(BlockPos pos, int size) {
        return new BlockPos(Math.floorDiv(pos.getX(), size) * size, Math.floorDiv(pos.getY(), size) * size,
                Math.floorDiv(pos.getZ(), size) * size);
    }

    public static Iterable<BlockPos> cube(BlockPos origin, int size) {
        return BlockPos.betweenClosed(origin, origin.offset(size - 1, size - 1, size - 1));
    }

    public static boolean isPart(BlockState state) {
        return state.getBlock() instanceof GiantPartBlock;
    }

    // Full cubes can lose parts and stay themselves; anything else breaks whole.
    public static boolean divisible(BlockState state) {
        return Block.isShapeFullBlock(state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
    }

    public static boolean canBeGiant(BlockState state) {
        return !state.isAir() && !state.hasBlockEntity() && !(state.getBlock() instanceof LiquidBlock)
                && !isPart(state) && !(state.getBlock() instanceof MiniReplicaBlock);
    }

    // A giant holds no water: the lattice cube is the block.
    public static BlockState normalize(BlockState state) {
        return state.hasProperty(BlockStateProperties.WATERLOGGED) ? state.setValue(BlockStateProperties.WATERLOGGED, false) : state;
    }

    static BlockState partState(BlockState state, int size) {
        boolean solid = divisible(state) && state.canOcclude() && state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        Block part = solid ? BlockRegistry.GIANT_PART_SOLID.get() : BlockRegistry.GIANT_PART.get();
        return part.defaultBlockState().setValue(GiantPartBlock.SIZE, Integer.numberOfTrailingZeros(size));
    }

    @Nullable
    public static Giant find(BlockGetter getter, BlockPos pos, BlockState part) {
        if (!isPart(part)) return null;
        int size = GiantPartBlock.size(part);
        Giant giant = lookup(getter, pos, origin(pos, size).asLong());
        return giant != null && giant.size() == size ? giant : null;
    }

    @Nullable
    private static Giant lookup(BlockGetter getter, BlockPos pos, long origin) {
        ChunkAccess chunk = chunkOf(getter, pos);
        if (chunk instanceof LevelChunk levelChunk) {
            if (levelChunk.getLevel().isClientSide) return ClientGiants.get(origin);
            if (!(levelChunk.getLevel() instanceof ServerLevel server)) return null;
            return GiantChunkData.of(server).giant(levelChunk.getPos(), origin);
        }
        // Client-only getters (chunk meshing regions) have no chunk to hand.
        return Platform.getEnvironment() == Env.CLIENT ? ClientGiants.get(origin) : null;
    }

    @Nullable
    private static ChunkAccess chunkOf(BlockGetter getter, BlockPos pos) {
        int x = SectionPos.blockToSectionCoord(pos.getX());
        int z = SectionPos.blockToSectionCoord(pos.getZ());
        if (getter instanceof ChunkAccess chunk) return chunk;
        if (getter instanceof Level level) return level.getChunk(x, z, ChunkStatus.FULL, false);
        if (getter instanceof PathNavigationRegion region && region.getChunkForCollisions(x, z) instanceof ChunkAccess chunk) {
            return chunk;
        }
        return null;
    }

    /**
     * Fills the free spots of a lattice cube with parts of a new giant.
     *
     * @return parts placed; 0 if none were, or a giant already stands there
     */
    public static int place(ServerLevel level, BlockPos origin, int size, BlockState state, Predicate<BlockPos> free) {
        ChunkPos chunkPos = new ChunkPos(origin);
        GiantChunkData data = GiantChunkData.of(level);
        java.util.Map<Long, GiantChunkData.Entry> entries = data.chunkOrCreate(chunkPos);
        long key = origin.asLong();
        if (entries.containsKey(key)) return 0;

        List<BlockPos> spots = new ArrayList<>();
        for (BlockPos pos : cube(origin, size)) {
            if (free.test(pos)) spots.add(pos.immutable());
        }
        if (spots.isEmpty()) return 0;

        Giant giant = new Giant(normalize(state), size);
        GiantChunkData.Entry entry = new GiantChunkData.Entry(giant, 0);
        entries.put(key, entry);
        data.setDirty();
        // Ahead of the blocks, so clients can draw each part as it arrives.
        GiantSync.sendUpdate(level, origin, size, giant);

        BlockState part = partState(giant.state(), size);
        for (BlockPos pos : spots) {
            // The part's own light level rides in its blockstate, so vanilla lights, saves and
            // syncs it like any other block - no loader-specific auxiliary light store.
            if (!level.setBlock(pos, part.setValue(GiantPartBlock.LIGHT, emission(giant, pos)), Block.UPDATE_ALL)) continue;
            entry.parts++;
        }
        if (entry.parts == 0) forget(level, data, chunkPos, key, entry);
        return entry.parts;
    }

    // Takes out every remaining part of the giant at origin.
    public static void remove(ServerLevel level, BlockPos origin, int size) {
        for (BlockPos pos : cube(origin, size)) {
            BlockState state = level.getBlockState(pos);
            if (isPart(state) && GiantPartBlock.size(state) == size) level.removeBlock(pos, false);
        }
    }

    static void partRemoved(Level level, BlockPos pos, BlockState part) {
        if (level.isClientSide) return;
        int size = GiantPartBlock.size(part);
        BlockPos origin = origin(pos, size);
        if (!(level instanceof ServerLevel server)) return;
        ChunkPos chunkPos = new ChunkPos(origin);
        GiantChunkData data = GiantChunkData.of(server);
        java.util.Map<Long, GiantChunkData.Entry> entries = data.chunk(chunkPos);
        if (entries == null) return;
        long key = origin.asLong();
        GiantChunkData.Entry entry = entries.get(key);
        if (entry == null || entry.giant.size() != size) return;

        entry.parts--;
        data.setDirty();
        if (!divisible(entry.giant.state()) && CASCADING.add(key)) {
            try {
                for (BlockPos other : cube(origin, size)) {
                    if (other.equals(pos)) continue;
                    BlockState there = level.getBlockState(other);
                    if (isPart(there) && GiantPartBlock.size(there) == size) level.removeBlock(other, false);
                }
            } finally {
                CASCADING.remove(key);
            }
        }
        if (entry.parts <= 0 && entries.get(key) == entry) forget(server, data, chunkPos, key, entry);
    }

    private static void forget(ServerLevel level, GiantChunkData data, ChunkPos chunkPos, long key, GiantChunkData.Entry entry) {
        java.util.Map<Long, GiantChunkData.Entry> entries = data.chunk(chunkPos);
        if (entries != null) entries.remove(key);
        data.dropChunkIfEmpty(chunkPos);
        data.setDirty();
        GiantSync.sendUpdate(level, BlockPos.of(key), entry.giant.size(), null);
    }

    // Parts holding some of the giant's shape glow as its block does; the empty ones stay dark.
    public static int emission(Giant giant, BlockPos pos) {
        int light = giant.state().getLightEmission();
        return light > 0 && !slice(giant, pos, false).isEmpty() ? light : 0;
    }

    // A player broke one part the vanilla way: their share of the giant, or all of it if it can't split.
    static void creditBreak(Player player, Level level, BlockPos pos, BlockState part) {
        if (level.isClientSide || player.getAbilities().instabuild) return;
        Giant giant = find(level, pos, part);
        if (giant == null || !player.hasCorrectToolForDrops(giant.state())) return;
        double fraction = divisible(giant.state()) ? 1.0 / Math.pow(giant.size(), 3) : 1.0;
        MiningCredit.credit(player, giant.state(), fraction);
    }

    // The part of the giant's own shape, scaled up, that falls inside the part block at pos.
    public static VoxelShape slice(Giant giant, BlockPos pos, boolean collision) {
        BlockState state = giant.state();
        VoxelShape whole = collision ? state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                : state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (whole.isEmpty()) return Shapes.empty();
        if (Block.isShapeFullBlock(whole)) return Shapes.block();
        int size = giant.size();
        SliceKey key = new SliceKey(state, size, Math.floorMod(pos.getX(), size), Math.floorMod(pos.getY(), size),
                Math.floorMod(pos.getZ(), size), collision);
        return SLICES.computeIfAbsent(key, k -> cut(whole, size, k.x(), k.y(), k.z()));
    }

    private static VoxelShape cut(VoxelShape whole, int size, int dx, int dy, int dz) {
        VoxelShape out = Shapes.empty();
        for (AABB box : whole.toAabbs()) {
            double x0 = Math.max(0.0, box.minX * size - dx);
            double y0 = Math.max(0.0, box.minY * size - dy);
            double z0 = Math.max(0.0, box.minZ * size - dz);
            double x1 = Math.min(1.0, box.maxX * size - dx);
            double y1 = Math.min(1.0, box.maxY * size - dy);
            double z1 = Math.min(1.0, box.maxZ * size - dz);
            if (x1 - x0 < 1.0e-7 || y1 - y0 < 1.0e-7 || z1 - z0 < 1.0e-7) continue;
            out = Shapes.joinUnoptimized(out, Shapes.box(x0, y0, z0, x1, y1, z1), BooleanOp.OR);
        }
        return out.optimize();
    }
}
