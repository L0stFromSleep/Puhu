package net.lostfromsleep.puhu.giant;

import net.lostfromsleep.puhu.Puhu;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * The giants of one level, grouped by the chunk their origin lies in. Server side only; clients get
 * {@link ClientGiants}.
 *
 * <p>This is level-wide {@link SavedData} rather than a per-chunk attachment because chunk
 * attachments are a NeoForge-only API. Giants are rare and keyed by chunk, so the whole index stays
 * small, and grouping by chunk keeps "what does this chunk hold" a single map lookup.
 */
public final class GiantChunkData extends SavedData {

    private static final String FILE = Puhu.MOD_ID + "_giants";

    static final class Entry {
        final Giant giant;
        // Parts still standing; the entry goes when the last one does.
        int parts;

        Entry(Giant giant, int parts) {
            this.giant = giant;
            this.parts = parts;
        }
    }

    private final Map<Long, Map<Long, Entry>> byChunk = new HashMap<>();

    public static GiantChunkData of(ServerLevel level) {
        //? if >=1.20.5 {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<GiantChunkData>(GiantChunkData::new, GiantChunkData::load, null), FILE);
        //?} elif >=1.20.2 {
        /*return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<GiantChunkData>(GiantChunkData::new, GiantChunkData::puhu$load, null), FILE);
        *///?} else {
        /*return level.getDataStorage().computeIfAbsent(GiantChunkData::puhu$load, GiantChunkData::new, FILE);
        *///?}
    }

    @Nullable
    Map<Long, Entry> chunk(ChunkPos pos) {
        return byChunk.get(pos.toLong());
    }

    Map<Long, Entry> chunkOrCreate(ChunkPos pos) {
        return byChunk.computeIfAbsent(pos.toLong(), key -> new HashMap<>());
    }

    void dropChunkIfEmpty(ChunkPos pos) {
        Map<Long, Entry> entries = byChunk.get(pos.toLong());
        if (entries != null && entries.isEmpty()) byChunk.remove(pos.toLong());
    }

    @Nullable
    Giant giant(ChunkPos chunk, long origin) {
        Map<Long, Entry> entries = byChunk.get(chunk.toLong());
        if (entries == null) return null;
        Entry entry = entries.get(origin);
        return entry == null ? null : entry.giant;
    }

    public Map<Long, Giant> giants(ChunkPos chunk) {
        Map<Long, Giant> out = new HashMap<>();
        Map<Long, Entry> entries = byChunk.get(chunk.toLong());
        if (entries != null) entries.forEach((origin, entry) -> out.put(origin, entry.giant));
        return out;
    }

    //? if >=1.20.5 {
    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return puhu$save(tag);
    }
    //?} else {
    /*@Override
    public CompoundTag save(CompoundTag tag) {
        return puhu$save(tag);
    }
    *///?}

    private CompoundTag puhu$save(CompoundTag tag) {
        ListTag list = new ListTag();
        byChunk.forEach((chunk, entries) -> entries.forEach((origin, entry) -> {
            CompoundTag one = new CompoundTag();
            one.putLong("chunk", chunk);
            one.putLong("origin", origin);
            one.put("state", NbtUtils.writeBlockState(entry.giant.state()));
            one.putInt("size", entry.giant.size());
            one.putInt("parts", entry.parts);
            list.add(one);
        }));
        tag.put("giants", list);
        return tag;
    }

    //? if >=1.20.5 {
    private static GiantChunkData load(CompoundTag tag, HolderLookup.Provider registries) {
        return puhu$load(tag);
    }
    //?}

    private static GiantChunkData puhu$load(CompoundTag tag) {
        GiantChunkData data = new GiantChunkData();
        ListTag list = tag.getList("giants", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            Giant giant = new Giant(net.lostfromsleep.puhu.Compat.readBlockState(one.getCompound("state")), one.getInt("size"));
            data.byChunk.computeIfAbsent(one.getLong("chunk"), key -> new HashMap<>())
                    .put(one.getLong("origin"), new Entry(giant, one.getInt("parts")));
        }
        return data;
    }
}
