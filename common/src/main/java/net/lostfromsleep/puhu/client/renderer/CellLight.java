package net.lostfromsleep.puhu.client.renderer;

import it.unimi.dsi.fastutil.ints.Int2ByteOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.lostfromsleep.puhu.replica.ReplicaCells;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;


// Sky and block light over touching carriers' cells.
public final class CellLight {

    private static final int[][] STEPS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private final ReplicaCells[] carriers;
    private final int blocksX;
    private final int blocksY;
    private final int blocksZ;
    private final int edge;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final int sectionEdge;
    // Hot path: one carrier skips lookup; powers of two shift.
    private final ReplicaCells single;
    private final int shift;
    // Highest light-dampening cell per column, or -1.
    private final int[] top;
    private final Int2ByteOpenHashMap sky = new Int2ByteOpenHashMap();
    private final Int2ByteOpenHashMap block = new Int2ByteOpenHashMap();
    private final World world;

    /**
     * The real world one block around the group, x fastest, from (-1,-1,-1) to blocks+1: light per
     * block and whether it is a full opaque block. Cells take light from the block they sit in, and
     * real blocks at the group's edge shade and occlude the cells beside them.
     */
    public record World(byte[] sky, byte[] block, boolean[] opaque) {}

    // Carriers by block, x fastest; null where the group has a gap.
    private CellLight(ReplicaCells[] carriers, int blocksX, int blocksY, int blocksZ, int edge, World world) {
        this.carriers = carriers;
        this.blocksX = blocksX;
        this.blocksY = blocksY;
        this.blocksZ = blocksZ;
        this.edge = edge;
        this.sizeX = blocksX * edge;
        this.sizeY = blocksY * edge;
        this.sizeZ = blocksZ * edge;
        int smallest = edge;
        for (ReplicaCells cells : carriers) if (cells != null) smallest = Math.min(smallest, cells.sectionEdge());
        this.sectionEdge = smallest;
        this.top = new int[sizeX * sizeZ];
        this.single = carriers.length == 1 ? carriers[0] : null;
        this.shift = Integer.bitCount(edge) == 1 ? Integer.numberOfTrailingZeros(edge) : -1;
        this.world = world;
    }

    public static CellLight compute(ReplicaCells[] carriers, int blocksX, int blocksY, int blocksZ, int edge, World world) {
        CellLight light = new CellLight(carriers, blocksX, blocksY, blocksZ, edge, world);
        light.propagate();
        return light;
    }

    private ReplicaCells carrierAt(int x, int y, int z) {
        if (shift >= 0) return carriers[((y >> shift) * blocksZ + (z >> shift)) * blocksX + (x >> shift)];
        return carriers[((y / edge) * blocksZ + z / edge) * blocksX + x / edge];
    }

    private int local(int v) {
        return shift >= 0 ? v & (edge - 1) : v % edge;
    }

    private BlockState get(int x, int y, int z) {
        if (single != null) return single.get(x, y, z);
        ReplicaCells cells = carrierAt(x, y, z);
        return cells == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : cells.get(local(x), local(y), local(z));
    }

    private boolean sectionEmpty(int x, int y, int z) {
        if (single != null) return single.sectionEmpty(x, y, z);
        ReplicaCells cells = carrierAt(x, y, z);
        return cells == null || cells.sectionEmpty(local(x), local(y), local(z));
    }

    // Both read the block state's own precomputed cache.
    public static int lightBlock(BlockState state) {
        if (state.isAir()) return 0;
        return state.getLightBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    // Vanilla's AO weight: a full-cube neighbour darkens a corner.
    public static float aoWeight(BlockState state) {
        if (state.isAir()) return 1.0f;
        return state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? 0.2f : 1.0f;
    }

    private boolean sectionOpaque(int x, int y, int z) {
        ReplicaCells cells = single != null ? single : carrierAt(x, y, z);
        if (cells == null) return false;
        BlockState uniform = single != null ? cells.sectionUniform(x, y, z) : cells.sectionUniform(local(x), local(y), local(z));
        return uniform != null && lightBlock(uniform) >= 15;
    }

    private int index(int x, int y, int z) {
        return (y * sizeZ + z) * sizeX + x;
    }

    public String timing = "";

    private void propagate() {
        long t0 = System.nanoTime();
        IntArrayList[] skyQueue = buckets();
        IntArrayList[] blockQueue = buckets();

        for (int x = 0; x < sizeX; x++) {
            for (int z = 0; z < sizeZ; z++) {
                int column = -1;
                int y = sizeY - 1;
                while (y >= 0) {
                    // Skip empty sections: a board is mostly air.
                    if (sectionEmpty(x, y, z)) {
                        y = (y / sectionEdge) * sectionEdge - 1;
                        continue;
                    }
                    BlockState state = get(x, y, z);
                    if (!state.isAir()) {
                        int emission = state.getLightEmission();
                        if (emission > 0) {
                            int at = index(x, y, z);
                            if (emission > (block.get(at) & 0xFF)) {
                                block.put(at, (byte) emission);
                                blockQueue[emission].add(at);
                            }
                        }
                        if (column < 0 && lightBlock(state) > 0) column = y;
                    }
                    y--;
                }
                top[z * sizeX + x] = column;
            }
        }
        long t1 = System.nanoTime();
        // Below the sky line, seed cells beside open sky.
        for (int x = 0; x < sizeX; x++) {
            for (int z = 0; z < sizeZ; z++) {
                int y = top[z * sizeX + x];
                while (y >= 0) {
                    if (sectionEmpty(x, y, z)) {
                        int floor = (y / sectionEdge) * sectionEdge;
                        for (int ey = y; ey >= floor; ey--) seedSky(x, ey, z, 0, skyQueue);
                        y = floor - 1;
                        continue;
                    }
                    if (sectionOpaque(x, y, z)) {
                        y = (y / sectionEdge) * sectionEdge - 1;
                        continue;
                    }
                    int dampen = lightBlock(get(x, y, z));
                    if (dampen < 15) seedSky(x, y, z, dampen, skyQueue);
                    y--;
                }
            }
        }
        long t2 = System.nanoTime();
        int seeds = 0;
        for (IntArrayList q : skyQueue) seeds += q.size();
        spread(sky, skyQueue, true);
        long t3 = System.nanoTime();
        spread(block, blockQueue, false);
        long t4 = System.nanoTime();
        timing = String.format("columns %.0f ms, seeds %.0f ms (%d), sky %.0f ms (%d), block %.0f ms (%d)", (t1 - t0) / 1e6,
                (t2 - t1) / 1e6, seeds, (t3 - t2) / 1e6, sky.size(), (t4 - t3) / 1e6, block.size());
    }

    private static IntArrayList[] buckets() {
        IntArrayList[] queue = new IntArrayList[16];
        for (int i = 0; i < 16; i++) queue[i] = new IntArrayList();
        return queue;
    }

    // Next to open sky: one step below full light.
    private void seedSky(int x, int y, int z, int dampen, IntArrayList[] queue) {
        int best = 0;
        for (int[] d : STEPS) {
            int nx = x + d[0];
            int ny = y + d[1];
            int nz = z + d[2];
            if (openSky(nx, ny, nz)) {
                best = 15;
                break;
            }
        }
        if (best == 0) return;
        int value = Math.max(0, best - Math.max(1, dampen));
        int at = index(x, y, z);
        if (value > (sky.get(at) & 0xFF)) {
            sky.put(at, (byte) value);
            queue[value].add(at);
        }
    }

    // Index into the world grid for the block holding a cell, the ring around the group included.
    private int worldIndex(int x, int y, int z) {
        int bx = Math.floorDiv(x, edge) + 1;
        int by = Math.floorDiv(y, edge) + 1;
        int bz = Math.floorDiv(z, edge) + 1;
        bx = Math.max(0, Math.min(blocksX + 1, bx));
        by = Math.max(0, Math.min(blocksY + 1, by));
        bz = Math.max(0, Math.min(blocksZ + 1, bz));
        return (by * (blocksZ + 2) + bz) * (blocksX + 2) + bx;
    }

    private boolean openSky(int x, int y, int z) {
        if (y < 0) return false;
        if (x < 0 || z < 0 || x >= sizeX || z >= sizeZ || y >= sizeY) return !world.opaque()[worldIndex(x, y, z)];
        return y > top[z * sizeX + x];
    }

    private boolean outside(int x, int y, int z) {
        return x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ;
    }

    private void spread(Int2ByteOpenHashMap field, IntArrayList[] queue, boolean skyField) {
        int plane = sizeX * sizeZ;
        for (int level = 15; level > 1; level--) {
            IntArrayList here = queue[level];
            for (int i = 0; i < here.size(); i++) {
                int at = here.getInt(i);
                if ((field.get(at) & 0xFF) != level) continue;
                int x = at % sizeX;
                int z = (at / sizeX) % sizeZ;
                int y = at / plane;
                for (int[] d : STEPS) {
                    int nx = x + d[0];
                    int ny = y + d[1];
                    int nz = z + d[2];
                    if (outside(nx, ny, nz)) continue;
                    if (skyField && openSky(nx, ny, nz)) continue;
                    int dampen = lightBlock(get(nx, ny, nz));
                    if (dampen >= 15) continue;
                    int value = level - Math.max(1, dampen);
                    if (value <= 0) continue;
                    int next = index(nx, ny, nz);
                    if (value > (field.get(next) & 0xFF)) {
                        field.put(next, (byte) value);
                        queue[value].add(next);
                    }
                }
            }
            here.clear();
        }
    }

    // World light outside the group; -1 inside opaque cells.
    public int sky(int x, int y, int z) {
        int w = worldIndex(x, y, z);
        if (outside(x, y, z)) return world.opaque()[w] ? -1 : world.sky()[w];
        if (lightBlock(get(x, y, z)) >= 15) return -1;
        int value = y > top[z * sizeX + x] ? 15 : sky.get(index(x, y, z)) & 0xFF;
        return Math.min(value, world.sky()[w]);
    }

    public int block(int x, int y, int z) {
        int w = worldIndex(x, y, z);
        if (outside(x, y, z)) return world.block()[w];
        return Math.max(block.get(index(x, y, z)) & 0xFF, world.block()[w]);
    }

    public float ao(int x, int y, int z) {
        if (outside(x, y, z)) return world.opaque()[worldIndex(x, y, z)] ? 0.2f : 1.0f;
        return aoWeight(get(x, y, z));
    }

    // Vanilla-style smooth light and AO for one face corner.
    public void corner(int fx, int fy, int fz, Direction face, int du, int dv, float[] aoOut, int[] lightOut, int slot) {
        int[] u = tangent(face, true);
        int[] v = tangent(face, false);
        int ax = fx + u[0] * du;
        int ay = fy + u[1] * du;
        int az = fz + u[2] * du;
        int bx = fx + v[0] * dv;
        int by = fy + v[1] * dv;
        int bz = fz + v[2] * dv;
        int cx = ax + v[0] * dv;
        int cy = ay + v[1] * dv;
        int cz = az + v[2] * dv;

        float frontAo = ao(fx, fy, fz);
        float sideA = ao(ax, ay, az);
        float sideB = ao(bx, by, bz);
        boolean cornerHidden = sideA < 1.0f && sideB < 1.0f;
        float cornerAo = cornerHidden ? 0.2f : ao(cx, cy, cz);
        aoOut[slot] = (frontAo + sideA + sideB + cornerAo) * 0.25f;

        int frontSky = Math.max(0, sky(fx, fy, fz));
        int frontBlock = block(fx, fy, fz);
        float skySum = frontSky;
        float blockSum = frontBlock;
        int[][] around = cornerHidden
                ? new int[][]{{ax, ay, az}, {bx, by, bz}}
                : new int[][]{{ax, ay, az}, {bx, by, bz}, {cx, cy, cz}};
        int count = 1;
        for (int[] c : around) {
            int s = sky(c[0], c[1], c[2]);
            if (s < 0) {
                skySum += frontSky;
                blockSum += frontBlock;
            } else {
                skySum += s;
                blockSum += block(c[0], c[1], c[2]);
            }
            count++;
        }
        if (cornerHidden) {
            skySum += frontSky;
            blockSum += frontBlock;
            count++;
        }
        int packedSky = Math.min(240, (int) (skySum / count * 16.0f));
        int packedBlock = Math.min(240, (int) (blockSum / count * 16.0f));
        lightOut[slot] = packedBlock | packedSky << 16;
    }

    // A face's two in-plane axes.
    public static int[] tangent(Direction face, boolean first) {
        return switch (face.getAxis()) {
            case X -> first ? new int[]{0, 1, 0} : new int[]{0, 0, 1};
            case Y -> first ? new int[]{1, 0, 0} : new int[]{0, 0, 1};
            case Z -> first ? new int[]{1, 0, 0} : new int[]{0, 1, 0};
        };
    }

    // A carrier's cell offset within its group.
    public record View(CellLight light, int ox, int oy, int oz) {
        public void corner(int fx, int fy, int fz, Direction face, int du, int dv, float[] aoOut, int[] lightOut, int slot) {
            light.corner(fx + ox, fy + oy, fz + oz, face, du, dv, aoOut, lightOut, slot);
        }
    }

    // Which corner a model-space point leans toward.
    public static int lean(Direction face, boolean first, float x, float y, float z) {
        int[] axis = tangent(face, first);
        float along = axis[0] * x + axis[1] * y + axis[2] * z;
        return along >= 0.5f ? 1 : -1;
    }
}
