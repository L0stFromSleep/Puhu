package net.lostfromsleep.puhu.replica;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// One block's grid of cells: a palette, and 16^3 sections stored only where something is.
public class ReplicaCells {

    private static final int SECTION = 16;

    private final int edge;
    private final int sectionEdge;
    private final int sectionsPerAxis;
    private int group = 1;
    // A null section is uniform: every cell holds uniform[i] (0 is air).
    private final short[][] sections;
    private final short[] uniform;
    private int filled;
    private final List<BlockState> palette = new ArrayList<>();
    // Cells one texture stretches across, grid-aligned.
    private final List<Integer> spans = new ArrayList<>();
    private final Map<Key, Short> paletteIndex = new HashMap<>();

    private record Key(BlockState state, int span) {}

    public ReplicaCells(int edge) {
        this.edge = Math.max(1, edge);
        this.sectionEdge = this.edge > SECTION && this.edge % SECTION == 0 ? SECTION : this.edge;
        this.sectionsPerAxis = this.edge / sectionEdge;
        int count = sectionsPerAxis * sectionsPerAxis * sectionsPerAxis;
        this.sections = new short[count][];
        this.uniform = new short[count];
        palette.add(Blocks.AIR.defaultBlockState());
        spans.add(1);
        paletteIndex.put(new Key(Blocks.AIR.defaultBlockState(), 1), (short) 0);
    }

    public int edge() {
        return edge;
    }

    public void clear() {
        Arrays.fill(sections, null);
        Arrays.fill(uniform, (short) 0);
        filled = 0;
        palette.subList(1, palette.size()).clear();
        spans.subList(1, spans.size()).clear();
        paletteIndex.clear();
        paletteIndex.put(new Key(Blocks.AIR.defaultBlockState(), 1), (short) 0);
    }

    // Source blocks per cell edge; above 1 a cell is a downsample.
    public int group() {
        return group;
    }

    public void setGroup(int group) {
        this.group = Math.max(1, group);
    }

    public boolean isEmpty() {
        return filled == 0;
    }

    public int filledCount() {
        return filled;
    }

    public int sectionEdge() {
        return sectionEdge;
    }

    // Lets a full sweep skip whole empty sections.
    public boolean sectionEmpty(int x, int y, int z) {
        int index = sectionIndex(x, y, z);
        return sections[index] == null && uniform[index] == 0;
    }

    // The one state filling a whole section, or null when it is mixed.
    public BlockState sectionUniform(int x, int y, int z) {
        int index = sectionIndex(x, y, z);
        return sections[index] == null ? palette.get(uniform[index]) : null;
    }

    public BlockState get(int x, int y, int z) {
        if (!inside(x, y, z)) return Blocks.AIR.defaultBlockState();
        short id = raw(x, y, z);
        return id >= 0 && id < palette.size() ? palette.get(id) : Blocks.AIR.defaultBlockState();
    }

    public boolean isSolid(int x, int y, int z) {
        return inside(x, y, z) && raw(x, y, z) != 0;
    }

    private short raw(int x, int y, int z) {
        int index = sectionIndex(x, y, z);
        short[] section = sections[index];
        return section == null ? uniform[index] : section[localIndex(x, y, z)];
    }

    public int span(int x, int y, int z) {
        if (!inside(x, y, z)) return 1;
        short id = raw(x, y, z);
        return id >= 0 && id < spans.size() ? spans.get(id) : 1;
    }

    public void set(int x, int y, int z, BlockState state) {
        set(x, y, z, state, 1);
    }

    // Every cell one state: the whole carrier as one uniform block.
    public void fillAll(BlockState state, int span) {
        short id = state == null || state.isAir() ? 0 : intern(state, span);
        Arrays.fill(sections, null);
        Arrays.fill(uniform, id);
        filled = id == 0 ? 0 : edge * edge * edge;
    }

    public void set(int x, int y, int z, BlockState state, int span) {
        if (!inside(x, y, z)) return;
        short id = state == null || state.isAir() ? 0 : intern(state, span);

        int index = sectionIndex(x, y, z);
        short[] section = sections[index];
        if (section == null) {
            if (uniform[index] == id) return;
            section = new short[sectionEdge * sectionEdge * sectionEdge];
            Arrays.fill(section, uniform[index]);
            sections[index] = section;
        }
        int local = localIndex(x, y, z);
        short old = section[local];
        if (old == id) return;
        section[local] = id;
        if (old == 0) filled++;
        if (id == 0) filled--;
    }

    private short intern(BlockState state, int span) {
        Key key = new Key(state, Math.max(1, span));
        Short existing = paletteIndex.get(key);
        if (existing != null) return existing;

        short index = (short) palette.size();
        palette.add(state);
        spans.add(key.span());
        paletteIndex.put(key, index);
        return index;
    }

    private boolean inside(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < edge && y < edge && z < edge;
    }

    private int sectionIndex(int x, int y, int z) {
        return ((y / sectionEdge) * sectionsPerAxis + z / sectionEdge) * sectionsPerAxis + x / sectionEdge;
    }

    private int localIndex(int x, int y, int z) {
        return ((y % sectionEdge) * sectionEdge + z % sectionEdge) * sectionEdge + x % sectionEdge;
    }

    public void save(CompoundTag tag) {
        tag.putInt("edge", edge);
        tag.putInt("group", group);

        ListTag paletteTag = new ListTag();
        for (BlockState state : palette) paletteTag.add(NbtUtils.writeBlockState(state));
        tag.put("palette", paletteTag);
        if (spans.stream().anyMatch(span -> span > 1)) tag.putIntArray("spans", spans.stream().mapToInt(Integer::intValue).toArray());

        // One byte a cell when the palette allows; a section of one block is one number.
        boolean bytes = palette.size() <= 256;
        ListTag list = new ListTag();
        for (int i = 0; i < sections.length; i++) {
            short[] section = sections[i];
            short only = section == null ? uniform[i] : uniformValue(section);
            if (section == null || only >= 0) {
                if (only == 0) continue;
                CompoundTag entry = new CompoundTag();
                entry.putInt("i", i);
                entry.putShort("u", only);
                list.add(entry);
                continue;
            }
            CompoundTag entry = new CompoundTag();
            entry.putInt("i", i);
            if (bytes) {
                byte[] packed = new byte[section.length];
                for (int k = 0; k < section.length; k++) packed[k] = (byte) section[k];
                entry.putByteArray("b", packed);
            } else {
                int[] packed = new int[section.length];
                for (int k = 0; k < section.length; k++) packed[k] = section[k];
                entry.putIntArray("s", packed);
            }
            list.add(entry);
        }
        tag.put("sections", list);
    }

    // The one value a section holds throughout, or -1.
    private static short uniformValue(short[] section) {
        short first = section[0];
        for (short value : section) {
            if (value != first) return -1;
        }
        return first;
    }

    public static ReplicaCells load(CompoundTag tag) {
        ReplicaCells loaded = new ReplicaCells(tag.getInt("edge"));
        loaded.group = Math.max(1, tag.getInt("group"));

        ListTag paletteTag = tag.getList("palette", Tag.TAG_COMPOUND);
        int[] savedSpans = tag.getIntArray("spans");
        for (int i = 1; i < paletteTag.size(); i++) {
            // Appended by position, never deduplicated, or later indices would shift.
            BlockState state = net.lostfromsleep.puhu.Compat.readBlockState(paletteTag.getCompound(i));
            int span = i < savedSpans.length ? Math.max(1, savedSpans[i]) : 1;
            loaded.palette.add(state);
            loaded.spans.add(span);
            loaded.paletteIndex.putIfAbsent(new Key(state, span), (short) i);
        }

        if (tag.contains("sections")) {
            int volume = loaded.sectionEdge * loaded.sectionEdge * loaded.sectionEdge;
            ListTag list = tag.getList("sections", Tag.TAG_COMPOUND);
            for (int n = 0; n < list.size(); n++) {
                CompoundTag entry = list.getCompound(n);
                int i = entry.getInt("i");
                if (i < 0 || i >= loaded.sections.length) continue;
                if (entry.contains("u")) {
                    loaded.uniform[i] = entry.getShort("u");
                    if (loaded.uniform[i] != 0) loaded.filled += volume;
                    continue;
                }
                short[] section = new short[volume];
                if (entry.contains("b")) {
                    byte[] packed = entry.getByteArray("b");
                    for (int k = 0; k < packed.length && k < volume; k++) section[k] = (short) (packed[k] & 0xFF);
                } else {
                    int[] packed = entry.getIntArray("s");
                    for (int k = 0; k < packed.length && k < volume; k++) section[k] = (short) packed[k];
                }
                for (short value : section) {
                    if (value != 0) loaded.filled++;
                }
                loaded.sections[i] = section;
            }
            return loaded;
        }

        // Carriers saved before sections: one dense array, x fastest, then z, then y.
        int edge = loaded.edge;
        if (tag.contains("cellBytes")) {
            byte[] packed = tag.getByteArray("cellBytes");
            for (int i = 0; i < packed.length && i < edge * edge * edge; i++) {
                loaded.setRaw(i, (short) (packed[i] & 0xFF));
            }
        } else {
            int[] packed = tag.getIntArray("cells");
            for (int i = 0; i < packed.length && i < edge * edge * edge; i++) loaded.setRaw(i, (short) packed[i]);
        }
        return loaded;
    }

    private void setRaw(int dense, short id) {
        if (id == 0) return;
        int x = dense % edge;
        int z = (dense / edge) % edge;
        int y = dense / (edge * edge);
        int index = sectionIndex(x, y, z);
        if (sections[index] == null) sections[index] = new short[sectionEdge * sectionEdge * sectionEdge];
        sections[index][localIndex(x, y, z)] = id;
        filled++;
    }
}
