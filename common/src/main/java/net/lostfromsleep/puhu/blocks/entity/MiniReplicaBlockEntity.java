package net.lostfromsleep.puhu.blocks.entity;

import net.lostfromsleep.puhu.replica.MiniReplicaIndex;
import net.lostfromsleep.puhu.replica.ReplicaCells;
import net.lostfromsleep.puhu.replica.ReplicaGhost;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.lostfromsleep.puhu.registry.BlockEntityRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One block of a shrunken mini replica. Holds the source blocks that fall inside it, draws them
 * at 1/edge through its renderer, and turns the same cells into a real sub-block collision shape.
 */
public class MiniReplicaBlockEntity extends BlockEntity {

    private ReplicaCells cells = new ReplicaCells(8);
    private final Map<Integer, ReplicaGhost> ghosts = new LinkedHashMap<>();
    private int build;
    private boolean editable;
    private int denominator;

    // Client-side live block entities built from the ghosts, as Object so common code needs no client types.
    private Object ghostCache;
    private int ghostCacheVersion = -1;
    private int version;


    public MiniReplicaBlockEntity(BlockPos pos, BlockState state) {
        super(BlockEntityRegistry.MINI_REPLICA.get(), pos, state);
    }

    public ReplicaCells cells() {
        return cells;
    }

    public int version() {
        return version;
    }

    public Collection<ReplicaGhost> ghosts() {
        return ghosts.values();
    }

    /** Same spot again replaces, so a rebuild never doubles a ghost up. */
    public void putGhostQuiet(ReplicaGhost ghost) {
        ghosts.put(ghost.key(), ghost);
        version++;
    }

    public Object ghostCache(int forVersion) {
        return ghostCacheVersion == forVersion ? ghostCache : null;
    }

    public void setGhostCache(Object cache, int forVersion) {
        this.ghostCache = cache;
        this.ghostCacheVersion = forVersion;
    }

    // NeoForge's onLoad() fires from here; this is the vanilla hook it hangs off.
    @Override
    public void clearRemoved() {
        super.clearRemoved();
        if (level != null && level.isClientSide) {
            var waiting = net.lostfromsleep.puhu.scale.building.ReplicaCellSync.claimWaiting(getBlockPos());
            if (waiting != null) replaceCells(waiting);
            MiniReplicaIndex.track(getBlockPos());
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) MiniReplicaIndex.untrack(getBlockPos());
    }

    // Player-built carriers can be edited at scale; captured/decorative replicas cannot.
    public boolean isEditable() {
        return editable;
    }

    public void setEditable(boolean editable) {
        this.editable = editable;
    }

    // The scale this carrier's contents stand at, as 1/denominator.
    public int denominator() {
        return denominator > 0 ? denominator : cells.edge() * cells.group();
    }

    public void setDenominator(int denominator) {
        this.denominator = denominator;
    }

    // Finer cells for a smaller builder: every cell split into k^3 of itself.
    public void upsample(int newEdge) {
        int edge = cells.edge();
        if (newEdge <= edge || newEdge % edge != 0) return;
        int k = newEdge / edge;
        if (denominator <= 0) denominator = edge * cells.group();
        ReplicaCells finer = new ReplicaCells(newEdge);
        finer.setGroup(cells.group());
        for (int y = 0; y < edge; y++) {
            for (int z = 0; z < edge; z++) {
                for (int x = 0; x < edge; x++) {
                    BlockState state = cells.get(x, y, z);
                    if (state.isAir()) continue;
                    // Split cells keep the look of the block they came from.
                    int span = cells.span(x, y, z);
                    for (int dy = 0; dy < k; dy++) {
                        for (int dz = 0; dz < k; dz++) {
                            for (int dx = 0; dx < k; dx++) finer.set(x * k + dx, y * k + dy, z * k + dz, state, span * k);
                        }
                    }
                }
            }
        }
        cells = finer;
        markChanged();
    }

    // Edits that sync as just the changed cells, not the whole grid.
    public void editCells(int[] positions, BlockState[] states) {
        editCells(positions, states, null);
    }

    // Null spans: plain cells, one texture each.
    public void editCells(int[] positions, BlockState[] states, @org.jetbrains.annotations.Nullable int[] spans) {
        int[] packed = new int[states.length * 4];
        for (int i = 0; i < states.length; i++) {
            int x = positions[i * 3];
            int y = positions[i * 3 + 1];
            int z = positions[i * 3 + 2];
            int span = spans == null ? 1 : Math.max(1, spans[i]);
            cells.set(x, y, z, states[i], span);
            packed[i * 4] = x;
            packed[i * 4 + 1] = y;
            packed[i * 4 + 2] = z;
            packed[i * 4 + 3] = packState(states[i], span);
        }
        version++;
        shapes.edited(positions);
        setChanged();
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            net.lostfromsleep.puhu.scale.building.ReplicaCellSync.send(server, getBlockPos(), cells.edge(), packed);
        }
    }

    // State id in the low 24 bits, log2 of the span above.
    private static int packState(BlockState state, int span) {
        return net.minecraft.world.level.block.Block.getId(state) | Integer.numberOfTrailingZeros(Integer.highestOneBit(span)) << 24;
    }

    public void applyRemoteEdits(int edge, int[] packed) {
        if (edge != cells.edge()) return;
        for (int i = 0; i + 3 < packed.length; i += 4) {
            int value = packed[i + 3];
            cells.set(packed[i], packed[i + 1], packed[i + 2], net.minecraft.world.level.block.Block.stateById(value & 0xFFFFFF),
                    1 << (value >>> 24));
        }
        int[] positions = new int[packed.length / 4 * 3];
        for (int i = 0, j = 0; i + 3 < packed.length; i += 4, j += 3) {
            positions[j] = packed[i];
            positions[j + 1] = packed[i + 1];
            positions[j + 2] = packed[i + 2];
        }
        version++;
        shapes.edited(positions);
        if (level != null && level.isClientSide) MiniReplicaIndex.touch(getBlockPos());
    }

    public void initCells(int edge) {
        if (cells.edge() == edge) return;

        cells = new ReplicaCells(edge);
        markChanged();
    }

    /**
     * Readies this carrier for a capture. A rebuild only writes the cells it finds solid, so
     * without this a carrier kept whatever an earlier capture left there - stale blocks facing
     * every which way.
     */
    public void beginBuild(int edge, int build) {
        if (this.build == build && cells.edge() == edge) return;

        if (cells.edge() == edge) cells.clear();
        else cells = new ReplicaCells(edge);
        ghosts.clear();
        this.build = build;
        version++;
    }

    public void setCell(int x, int y, int z, BlockState state) {
        cells.set(x, y, z, state);
        markChanged();
    }

    /** Writes a cell without syncing; the capture flushes once per block instead of per cell. */
    public void setCellQuiet(int x, int y, int z, BlockState state) {
        cells.set(x, y, z, state);
        version++;
    }

    public void flush() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 3);
            if (level instanceof net.minecraft.server.level.ServerLevel server
                    && net.lostfromsleep.puhu.scale.building.ReplicaCellSync.sentSeparately(this)) {
                net.lostfromsleep.puhu.scale.building.ReplicaCellSync.sendBulkToTrackers(server, this);
            }
        }
    }

    // A whole grid arriving from the server beside its chunk.
    public void replaceCells(ReplicaCells replacement) {
        cells = replacement;
        version++;
        if (level != null && level.isClientSide) MiniReplicaIndex.touch(getBlockPos());
    }

    // After bulk writes into cells(): rebuild shapes and resend the grid.
    public void resync() {
        markChanged();
    }

    private void markChanged() {
        version++;
        flush();
    }

    private final net.lostfromsleep.puhu.replica.CarrierShapes shapes = new net.lostfromsleep.puhu.replica.CarrierShapes(this);

    public VoxelShape collisionShape(net.minecraft.world.phys.shapes.CollisionContext context) {
        return shapes.get(context, false);
    }

    public VoxelShape shape(net.minecraft.world.phys.shapes.CollisionContext context) {
        return shapes.get(context, true);
    }

    public VoxelShape collisionShape() {
        return collisionShape(net.minecraft.world.phys.shapes.CollisionContext.empty());
    }

    public VoxelShape shape() {
        return shape(net.minecraft.world.phys.shapes.CollisionContext.empty());
    }

    //? if >=1.20.5 {
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        puhu$save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        puhu$load(tag);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return puhu$updateTag(super.getUpdateTag(registries));
    }
    //?} else {
    /*@Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        puhu$save(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        puhu$load(tag);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return puhu$updateTag(super.getUpdateTag());
    }
    *///?}

    private CompoundTag puhu$updateTag(CompoundTag tag) {
        puhu$save(tag);
        // A fine carrier's cells go beside the chunk (ReplicaCellSync bulk), not inside it.
        if (net.lostfromsleep.puhu.scale.building.ReplicaCellSync.sentSeparately(this)) tag.remove("cells");
        return tag;
    }

    private void puhu$save(CompoundTag tag) {
        CompoundTag cellsTag = new CompoundTag();
        cells.save(cellsTag);
        tag.put("cells", cellsTag);
        tag.putInt("build", build);
        if (editable) tag.putBoolean("editable", true);
        if (denominator > 0) tag.putInt("denominator", denominator);

        if (!ghosts.isEmpty()) {
            ListTag list = new ListTag();
            for (ReplicaGhost ghost : ghosts.values()) {
                CompoundTag entry = new CompoundTag();
                entry.putByte("x", (byte) ghost.x());
                entry.putByte("y", (byte) ghost.y());
                entry.putByte("z", (byte) ghost.z());
                entry.put("state", NbtUtils.writeBlockState(ghost.state()));
                entry.put("data", ghost.data());
                list.add(entry);
            }
            tag.put("ghosts", list);
        }
    }

    private void puhu$load(CompoundTag tag) {
        if (tag.contains("cells")) cells = ReplicaCells.load(tag.getCompound("cells"));
        build = tag.getInt("build");
        editable = tag.getBoolean("editable");
        denominator = tag.getInt("denominator");

        ghosts.clear();
        ListTag list = tag.getList("ghosts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            ReplicaGhost ghost = new ReplicaGhost(entry.getByte("x") & 0xFF, entry.getByte("y") & 0xFF,
                    entry.getByte("z") & 0xFF, net.lostfromsleep.puhu.Compat.readBlockState(entry.getCompound("state")),
                    entry.getCompound("data"));
            ghosts.put(ghost.key(), ghost);
        }
        version++;
        // A sync from the server: the section holding this carrier has to be baked again.
        if (level != null && level.isClientSide) MiniReplicaIndex.touch(getBlockPos());
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
