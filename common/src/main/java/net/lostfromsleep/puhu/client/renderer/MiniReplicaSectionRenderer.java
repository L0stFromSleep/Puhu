package net.lostfromsleep.puhu.client.renderer;

import net.lostfromsleep.puhu.Compat;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.lostfromsleep.puhu.replica.MiniReplicaIndex;
import net.lostfromsleep.puhu.replica.ReplicaCells;
import net.lostfromsleep.puhu.replica.ReplicaGhost;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.lostfromsleep.puhu.client.LevelRenderPass;
import net.lostfromsleep.puhu.client.PuhuClientPlatform;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Draws every mini replica the way vanilla draws terrain: each chunk section's carrier blocks are
 * baked once into a vertex buffer per render layer, and a frame is one bind-and-draw per section
 * per layer, with the chunk shaders, the block atlas and its mipmaps, fog and the lightmap.
 *
 * <p>Baking runs on a background thread from a snapshot of the cells, and at most a couple of
 * sections are uploaded a frame, so a large structure of replicas fills in over a few frames
 * instead of stalling one. A section is only baked again when a carrier in it changes.
 */
public final class MiniReplicaSectionRenderer {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int MAX_IN_FLIGHT = 2;
    private static final int MAX_UPLOADS_PER_FRAME = 2;
    private static final List<RenderType> OPAQUE_LAYERS =
            List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout());
    private static final List<RenderType> ALL_LAYERS =
            List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout(), RenderType.translucent());

    // A little extra fog reach so a replica reads clearly even in thick weather or murky water.
    private static final float FOG_REACH = 3.0F;

    private static final Map<Long, SectionMesh> MESHES = new HashMap<>();
    private static final Map<Long, CompletableFuture<Baked>> PENDING = new HashMap<>();
    private static ClientLevel meshLevel;

    // At 1/16 a chest is a pixel; past this they are not worth a renderer call.
    private static final double GHOST_DISTANCE = 64.0;

    // Figures for the visual check, which logs them; nothing else reads these.
    public static int ghostsDrawn;
    public static long bakeNanos;
    public static volatile long lightNanos;
    public static volatile int lightPasses;
    public static int bakes;
    public static long drawNanos;
    public static int drawFrames;

    private MiniReplicaSectionRenderer() {
    }

    private static final class SectionMesh {
        final BlockPos origin;
        final AABB bounds;
        int version = -1;
        int quads;
        final Map<RenderType, VertexBuffer> buffers = new HashMap<>();

        SectionMesh(BlockPos origin) {
            this.origin = origin;
            this.bounds = new AABB(origin.getX(), origin.getY(), origin.getZ(),
                    origin.getX() + 16, origin.getY() + 16, origin.getZ() + 16);
        }

        void close() {
            buffers.values().forEach(VertexBuffer::close);
            buffers.clear();
        }
    }

    /** One section's cells, copied out on the render thread so the bake can run anywhere. */
    private record Snapshot(long section, int version, BlockPos origin,
                            Map<BlockPos, ReplicaCells> carriers, Map<BlockPos, Integer> light,
                            Map<BlockPos, Group> groups, float[] shade) {}

    // Touching same-size carriers, lit as one volume: no seams.
    private record Group(BlockPos origin, int blocksX, int blocksY, int blocksZ, int edge, ReplicaCells[] carriers,
                         long versions, CellLight.World world, long worldHash) {}

    private record LitGroup(long versions, long world, int size, CellLight light) {}

    // Reused until a carrier or the world light changes.
    private static final Map<BlockPos, LitGroup> CELL_LIGHT = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int MAX_GROUP = 4096;

    private static CellLight.View cellLight(Group group, BlockPos pos) {
        int size = group.carriers().length;
        LitGroup lit = CELL_LIGHT.get(group.origin());
        CellLight light;
        if (lit != null && lit.versions() == group.versions() && lit.world() == group.worldHash() && lit.size() == size) {
            light = lit.light();
        } else {
            long start = System.nanoTime();
            light = CellLight.compute(group.carriers(), group.blocksX(), group.blocksY(), group.blocksZ(), group.edge(), group.world());
            lightNanos += System.nanoTime() - start;
            lightPasses++;
            LOGGER.debug("[MiniReplica] cell light for {} carriers at edge {}: {}", size, group.edge(), light.timing);
            CELL_LIGHT.put(group.origin(), new LitGroup(group.versions(), group.worldHash(), size, light));
        }
        int edge = group.edge();
        return new CellLight.View(light, (pos.getX() - group.origin().getX()) * edge,
                (pos.getY() - group.origin().getY()) * edge, (pos.getZ() - group.origin().getZ()) * edge);
    }

    // Flood-fills touching carriers of the same cell size.
    private static Group groupOf(ClientLevel level, BlockPos start, int edge) {
        java.util.ArrayDeque<BlockPos> open = new java.util.ArrayDeque<>();
        Map<BlockPos, MiniReplicaBlockEntity> found = new HashMap<>();
        open.add(start);
        while (!open.isEmpty() && found.size() < MAX_GROUP) {
            BlockPos at = open.poll();
            if (found.containsKey(at)) continue;
            if (!(level.getBlockEntity(at) instanceof MiniReplicaBlockEntity replica) || replica.cells().edge() != edge) continue;
            found.put(at, replica);
            for (Direction face : Direction.values()) {
                BlockPos next = at.relative(face);
                if (!found.containsKey(next)) open.add(next);
            }
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos at : found.keySet()) {
            minX = Math.min(minX, at.getX());
            minY = Math.min(minY, at.getY());
            minZ = Math.min(minZ, at.getZ());
            maxX = Math.max(maxX, at.getX());
            maxY = Math.max(maxY, at.getY());
            maxZ = Math.max(maxZ, at.getZ());
        }
        int bx = maxX - minX + 1;
        int by = maxY - minY + 1;
        int bz = maxZ - minZ + 1;
        // Too big to index as one volume: light alone.
        if ((long) bx * by * bz * edge * edge * edge > (1L << 30)) {
            found.keySet().retainAll(java.util.Set.of(start));
            minX = maxX = start.getX();
            minY = maxY = start.getY();
            minZ = maxZ = start.getZ();
            bx = by = bz = 1;
        }
        BlockPos origin = new BlockPos(minX, minY, minZ);
        ReplicaCells[] carriers = new ReplicaCells[bx * by * bz];
        long versions = 17;
        for (Map.Entry<BlockPos, MiniReplicaBlockEntity> entry : found.entrySet()) {
            BlockPos at = entry.getKey();
            carriers[((at.getY() - minY) * bz + (at.getZ() - minZ)) * bx + (at.getX() - minX)] = entry.getValue().cells();
            versions = versions * 31 + at.asLong() * 7 + entry.getValue().version();
        }
        // The real world's light in and around the group, read here on the render thread.
        int wx = bx + 2;
        int wy = by + 2;
        int wz = bz + 2;
        byte[] sky = new byte[wx * wy * wz];
        byte[] block = new byte[sky.length];
        boolean[] opaque = new boolean[sky.length];
        long worldHash = 7;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = 0; y < wy; y++) {
            for (int z = 0; z < wz; z++) {
                for (int x = 0; x < wx; x++) {
                    cursor.set(minX + x - 1, minY + y - 1, minZ + z - 1);
                    int i = (y * wz + z) * wx + x;
                    sky[i] = (byte) level.getBrightness(net.minecraft.world.level.LightLayer.SKY, cursor);
                    block[i] = (byte) level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, cursor);
                    opaque[i] = level.getBlockState(cursor).isSolidRender(level, cursor);
                    worldHash = worldHash * 31 + sky[i] * 17 + block[i] + (opaque[i] ? 1000 : 0);
                }
            }
        }
        return new Group(origin, bx, by, bz, edge, carriers, versions, new CellLight.World(sky, block, opaque), worldHash);
    }

    // Meshes and their staging memory are opaque here; their types differ by version (see Meshes).
    private record Baked(long section, int version, Map<RenderType, Object> layers,
                         Map<RenderType, AutoCloseable> memory, int quads, long nanos) {}

    // Drawn after translucent terrain, so a carrier's own translucent cells still sort
    // correctly against the world around it.
    public static void onRenderLevel(LevelRenderPass event) {
        if (net.lostfromsleep.puhu.api.ReplicaAPI.skipRendering.getAsBoolean()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        if (level != meshLevel) {
            closeAll();
            meshLevel = level;
        }

        refresh(level, mc, event.cameraPos());
        if (MESHES.isEmpty()) return;

        long start = System.nanoTime();
        for (RenderType layer : OPAQUE_LAYERS) draw(layer, event, mc);
        draw(RenderType.translucent(), event, mc);
        drawGhosts(event, mc, level);
        drawNanos += System.nanoTime() - start;
        drawFrames++;
    }

    public static int sectionCount() {
        return MESHES.size();
    }

    public static String describeMeshes() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<Long, SectionMesh> entry : MESHES.entrySet()) {
            if (out.length() > 0) out.append("; ");
            out.append(SectionPos.of(entry.getKey()).origin().toShortString()).append(": ").append(entry.getValue().quads).append(" quads");
        }
        return out.toString();
    }

    public static int quadCount() {
        int total = 0;
        for (SectionMesh mesh : MESHES.values()) total += mesh.quads;
        return total;
    }

    private static void refresh(ClientLevel level, Minecraft mc, Vec3 camera) {
        Map<Long, Set<BlockPos>> sections = MiniReplicaIndex.sections();

        Iterator<Map.Entry<Long, SectionMesh>> stale = MESHES.entrySet().iterator();
        while (stale.hasNext()) {
            Map.Entry<Long, SectionMesh> entry = stale.next();
            if (!sections.containsKey(entry.getKey())) {
                entry.getValue().close();
                stale.remove();
            }
        }

        int uploads = 0;
        Iterator<Map.Entry<Long, CompletableFuture<Baked>>> done = PENDING.entrySet().iterator();
        while (done.hasNext() && uploads < MAX_UPLOADS_PER_FRAME) {
            Map.Entry<Long, CompletableFuture<Baked>> entry = done.next();
            if (!entry.getValue().isDone()) continue;
            done.remove();

            Baked baked = entry.getValue().getNow(null);
            if (baked == null) continue;
            upload(baked);
            uploads++;
        }

        if (PENDING.size() >= MAX_IN_FLIGHT) return;

        // World light around a replica changed (a torch placed, a roof built): rebake its sections.
        if (++lightCheck % 20 == 0) {
            for (Map.Entry<Long, Set<BlockPos>> entry : sections.entrySet()) {
                long hash = 0;
                for (BlockPos pos : entry.getValue()) hash = hash * 31 + aroundHash(level, pos);
                Long before = AROUND.put(entry.getKey(), hash);
                SectionMesh mesh = MESHES.get(entry.getKey());
                if (before != null && before != hash && mesh != null) mesh.version = -1;
            }
            AROUND.keySet().retainAll(sections.keySet());
        }

        // Nearest stale section first, so the part being looked at fills in before the rest.
        List<Long> wanted = new ArrayList<>();
        for (Long section : sections.keySet()) {
            if (PENDING.containsKey(section)) continue;
            SectionMesh mesh = MESHES.get(section);
            if (mesh == null || mesh.version != MiniReplicaIndex.version(section)) wanted.add(section);
        }
        wanted.sort((a, b) -> Double.compare(distanceSq(a, camera), distanceSq(b, camera)));

        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        BlockColors colors = mc.getBlockColors();
        for (Long section : wanted) {
            if (PENDING.size() >= MAX_IN_FLIGHT) break;

            Snapshot snapshot = snapshot(level, section, sections.get(section));
            if (snapshot == null) continue;
            PENDING.put(section, CompletableFuture.supplyAsync(() -> bake(snapshot, blocks, colors),
                    Util.backgroundExecutor()));
        }
    }

    private static final Map<Long, Long> AROUND = new HashMap<>();
    private static int lightCheck;

    private static long aroundHash(ClientLevel level, BlockPos pos) {
        long hash = 1;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    cursor.setWithOffset(pos, dx, dy, dz);
                    hash = hash * 31 + level.getBrightness(net.minecraft.world.level.LightLayer.SKY, cursor) * 16L
                            + level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, cursor);
                }
            }
        }
        return hash;
    }

    private static double distanceSq(long section, Vec3 camera) {
        BlockPos origin = SectionPos.of(section).origin();
        double dx = origin.getX() + 8 - camera.x;
        double dy = origin.getY() + 8 - camera.y;
        double dz = origin.getZ() + 8 - camera.z;
        return dx * dx + dy * dy + dz * dz;
    }

    private static Snapshot snapshot(ClientLevel level, long section, Set<BlockPos> positions) {
        if (positions == null || positions.isEmpty()) return null;

        BlockPos origin = SectionPos.of(section).origin();
        Map<BlockPos, ReplicaCells> carriers = new HashMap<>();
        Map<BlockPos, Integer> light = new HashMap<>();
        Map<BlockPos, Group> groups = new HashMap<>();
        for (BlockPos pos : positions) {
            if (!(level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity replica)) {
                // Left over from a previous world or an unload that never said goodbye.
                MiniReplicaIndex.untrack(pos);
                continue;
            }
            addCarrier(level, pos, carriers);
            light.put(pos, 0);
            if (!groups.containsKey(pos)) {
                Group group = groupOf(level, pos, replica.cells().edge());
                for (int i = 0; i < group.carriers().length; i++) {
                    if (group.carriers()[i] == null) continue;
                    int bx = i % group.blocksX();
                    int bz = (i / group.blocksX()) % group.blocksZ();
                    int by = i / group.blocksX() / group.blocksZ();
                    BlockPos member = group.origin().offset(bx, by, bz);
                    if (positions.contains(member) || member.equals(pos)) groups.put(member, group);
                }
                groups.put(pos, group);
            }
            // Neighbours across the section edge, so faces against them are culled too.
            for (Direction face : Direction.values()) addCarrier(level, pos.relative(face), carriers);
        }

        if (light.isEmpty()) return null;

        float[] shade = new float[Direction.values().length * 2];
        for (Direction face : Direction.values()) {
            shade[face.ordinal() * 2] = level.getShade(face, false);
            shade[face.ordinal() * 2 + 1] = level.getShade(face, true);
        }
        return new Snapshot(section, MiniReplicaIndex.version(section), origin, carriers, light, groups, shade);
    }


    private static void addCarrier(ClientLevel level, BlockPos pos, Map<BlockPos, ReplicaCells> into) {
        if (into.containsKey(pos)) return;
        if (level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity replica) into.put(pos, replica.cells());
    }

    private static Baked bake(Snapshot snapshot, BlockRenderDispatcher blocks, BlockColors colors) {
        long start = System.nanoTime();
        Map<RenderType, AutoCloseable> memory = new LinkedHashMap<>();
        Map<RenderType, BufferBuilder> builders = new LinkedHashMap<>();
        RandomSource random = RandomSource.create();
        PoseStack pose = new PoseStack();
        Map<BlockState, FaceLook[]> looks = new HashMap<>();
        int quads = 0;

        for (Map.Entry<BlockPos, Integer> lit : snapshot.light().entrySet()) {
            BlockPos pos = lit.getKey();
            ReplicaCells cells = snapshot.carriers().get(pos);
            if (cells == null) continue;

            int edge = cells.edge();
            float step = 1.0F / edge;
            Group group = snapshot.groups().get(pos);
            if (group == null) continue;
            CellLight.View light = cellLight(group, pos);
            float baseX = pos.getX() - snapshot.origin().getX();
            float baseY = pos.getY() - snapshot.origin().getY();
            float baseZ = pos.getZ() - snapshot.origin().getZ();

            boolean lod = cells.group() > 1;
            int sectionEdge = cells.sectionEdge();
            for (int section = 0; section < edge * edge * edge; section += sectionEdge * sectionEdge * sectionEdge) {
                int sx = (section / (sectionEdge * sectionEdge * sectionEdge)) % (edge / sectionEdge) * sectionEdge;
                int sz = (section / (sectionEdge * sectionEdge * sectionEdge) / (edge / sectionEdge)) % (edge / sectionEdge) * sectionEdge;
                int sy = section / (sectionEdge * sectionEdge * sectionEdge) / (edge / sectionEdge) / (edge / sectionEdge) * sectionEdge;
                // Whole empty sections are skipped: a 128-cell board is mostly air.
                if (cells.sectionEmpty(sx, sy, sz)) continue;
            for (int x = sx; x < sx + sectionEdge; x++) {
                for (int y = sy; y < sy + sectionEdge; y++) {
                    for (int z = sz; z < sz + sectionEdge; z++) {
                        BlockState state = cells.get(x, y, z);
                        if (state.isAir()) continue;

                        // Water and lava have no block model; they are drawn as their own tinted cubes.
                        if (state.getBlock() instanceof LiquidBlock) {
                            RenderType fluidLayer = state.getFluidState().is(FluidTags.WATER)
                                    ? RenderType.translucent() : RenderType.solid();
                            BufferBuilder fluidBuilder = builderFor(fluidLayer, builders, memory);
                            FaceLook[] look = looks.computeIfAbsent(state, key -> fluidLookOf(key, blocks));
                            quads += emitCube(fluidBuilder, look, snapshot, pos, cells, state, x, y, z,
                                    baseX + x * step, baseY + y * step, baseZ + z * step, step, light, true);
                            continue;
                        }

                        // Only true full cubes become cubes; stairs, slabs, fences and flowers keep
                        // their own model so they keep their shape and the way they face.
                        if (lod && cubeVoxel(state)) {
                            RenderType cubeLayer = lodLayerOf(state);
                            BufferBuilder cubeBuilder = builderFor(cubeLayer, builders, memory);
                            FaceLook[] look = looks.computeIfAbsent(state, key -> lookOf(key, blocks, colors, random));
                            quads += emitCube(cubeBuilder, look, snapshot, pos, cells, state, x, y, z,
                                    baseX + x * step, baseY + y * step, baseZ + z * step, step, light, false);
                            continue;
                        }

                        RenderType layer = layerOf(state);
                        BufferBuilder builder = builderFor(layer, builders, memory);

                        pose.pushPose();
                        pose.translate(baseX + x * step, baseY + y * step, baseZ + z * step);
                        pose.scale(step, step, step);

                        BakedModel model = blocks.getBlockModel(state);
                        // Bits show their share of their block's texture.
                        int span = cells.span(x, y, z);
                        if (span > 1 && !cubeVoxel(state)) span = 1;
                        long wx = (long) pos.getX() * edge + x;
                        long wy = (long) pos.getY() * edge + y;
                        long wz = (long) pos.getZ() * edge + z;
                        for (Direction face : Direction.values()) {
                            if (occluded(snapshot, pos, cells, state, x, y, z, face)) continue;
                            random.setSeed(42L);
                            quads += emit(builder, pose, SpanUV.spanned(PuhuClientPlatform.quads(model, state, face, random, layer), span, wx, wy, wz),
                                    state, colors, snapshot.shade(), light, x, y, z, model.useAmbientOcclusion());
                        }
                        random.setSeed(42L);
                        quads += emit(builder, pose, SpanUV.spanned(PuhuClientPlatform.quads(model, state, null, random, layer), span, wx, wy, wz),
                                state, colors, snapshot.shade(), light, x, y, z, model.useAmbientOcclusion());

                        pose.popPose();
                    }
                }
            }
            }
        }

        Map<RenderType, Object> layers = new LinkedHashMap<>();
        for (Map.Entry<RenderType, BufferBuilder> entry : builders.entrySet()) {
            Object mesh = Meshes.finish(entry.getValue());
            if (mesh != null) layers.put(entry.getKey(), mesh);
        }
        return new Baked(snapshot.section(), snapshot.version(), layers, memory, quads, System.nanoTime() - start);
    }

    private static BufferBuilder builderFor(RenderType layer, Map<RenderType, BufferBuilder> builders,
                                            Map<RenderType, AutoCloseable> memory) {
        return builders.computeIfAbsent(layer, ignored -> {
            Meshes.Buffers buffers = Meshes.begin();
            if (buffers.memory() != null) memory.put(layer, buffers.memory());
            return buffers.builder();
        });
    }

    /** How one face of a downsampled cube looks: the sprite that face of the real block uses, tinted. */
    /** One face of a downsampled cube: per-corner UVs taken from the real block's same face, tinted. */
    private record FaceLook(float[] u, float[] v, int color) {}

    // BakedQuad vertex layout (DefaultVertexFormat.BLOCK): x, y, z, colour, u, v, light, normal.
    private static final int QUAD_STRIDE = 8;

    // Unit-cube corners per face, in vanilla's own winding, so back-face culling agrees.
    private static final float[][][] CUBE = {
            {{0, 0, 1}, {0, 0, 0}, {1, 0, 0}, {1, 0, 1}},
            {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}},
            {{1, 1, 0}, {1, 0, 0}, {0, 0, 0}, {0, 1, 0}},
            {{0, 1, 1}, {0, 0, 1}, {1, 0, 1}, {1, 1, 1}},
            {{0, 1, 0}, {0, 0, 0}, {0, 0, 1}, {0, 1, 1}},
            {{1, 1, 1}, {1, 0, 1}, {1, 0, 0}, {1, 1, 0}}
    };

    private static FaceLook[] lookOf(BlockState state, BlockRenderDispatcher blocks, BlockColors colors,
                                     RandomSource random) {
        BakedModel model = blocks.getBlockModel(state);
        FaceLook[] looks = new FaceLook[Direction.values().length];
        for (Direction face : Direction.values()) {
            random.setSeed(42L);
            BakedQuad chosen = first(PuhuClientPlatform.quads(model, state, face, random, null));
            if (chosen == null) {
                random.setSeed(42L);
                for (BakedQuad quad : PuhuClientPlatform.quads(model, state, null, random, null)) {
                    if (quad.getDirection() == face) {
                        chosen = quad;
                        break;
                    }
                }
            }

            int tint = -1;
            if (chosen != null && chosen.isTinted()) {
                tint = colors.getColor(state, null, null, chosen.getTintIndex());
                if (tint == -1) tint = Compat.defaultGrass();
            } else if (chosen == null) {
                tint = colors.getColor(state, null, null, 0);
            }

            float[] u = new float[4];
            float[] v = new float[4];
            float[][] corners = CUBE[face.ordinal()];
            if (chosen != null) {
                // Each cube corner takes the UV of the real quad's nearest corner, so a log on its
                // side keeps its grain running the right way instead of the sprite's default.
                int[] data = chosen.getVertices();
                for (int i = 0; i < 4; i++) {
                    int best = 0;
                    float bestDistance = Float.MAX_VALUE;
                    for (int j = 0; j < 4; j++) {
                        float dx = Float.intBitsToFloat(data[j * QUAD_STRIDE]) - corners[i][0];
                        float dy = Float.intBitsToFloat(data[j * QUAD_STRIDE + 1]) - corners[i][1];
                        float dz = Float.intBitsToFloat(data[j * QUAD_STRIDE + 2]) - corners[i][2];
                        float distance = dx * dx + dy * dy + dz * dz;
                        if (distance < bestDistance) {
                            bestDistance = distance;
                            best = j;
                        }
                    }
                    u[i] = Float.intBitsToFloat(data[best * QUAD_STRIDE + 4]);
                    v[i] = Float.intBitsToFloat(data[best * QUAD_STRIDE + 5]);
                }
            } else {
                TextureAtlasSprite sprite = PuhuClientPlatform.particleIcon(model, state);
                u = new float[] {sprite.getU0(), sprite.getU0(), sprite.getU1(), sprite.getU1()};
                v = new float[] {sprite.getV0(), sprite.getV1(), sprite.getV1(), sprite.getV0()};
            }
            looks[face.ordinal()] = new FaceLook(u, v, tint == -1 ? 0xFFFFFF : tint);
        }
        return looks;
    }

    private static BakedQuad first(List<BakedQuad> quads) {
        return quads.isEmpty() ? null : quads.get(0);
    }

    private static int emitCube(BufferBuilder builder, FaceLook[] look, Snapshot snapshot, BlockPos pos,
                                ReplicaCells cells, BlockState state, int x, int y, int z,
                                float ox, float oy, float oz, float size, CellLight.View light, boolean fluid) {
        int emitted = 0;
        float[] ao = new float[4];
        int[] lights = new int[4];
        for (Direction face : Direction.values()) {
            boolean hidden = fluid
                    ? fluidOccluded(snapshot, pos, cells, state, x, y, z, face)
                    : cubeOccluded(snapshot, pos, cells, state, x, y, z, face);
            if (hidden) continue;

            FaceLook faceLook = look[face.ordinal()];
            float brightness = snapshot.shade()[face.ordinal() * 2 + 1];
            int r = (int) (((faceLook.color() >> 16) & 0xFF) * brightness);
            int g = (int) (((faceLook.color() >> 8) & 0xFF) * brightness);
            int b = (int) ((faceLook.color() & 0xFF) * brightness);
            int color = 0xFF000000 | (r << 16) | (g << 8) | b;

            float[][] corners = CUBE[face.ordinal()];
            float[] us = faceLook.u();
            float[] vs = faceLook.v();
            int span = fluid ? 1 : cells.span(x, y, z);
            if (span > 1) {
                us = us.clone();
                vs = vs.clone();
                int edge = cells.edge();
                SpanUV.remap(face, corners, us, vs, span, (long) pos.getX() * edge + x, (long) pos.getY() * edge + y,
                        (long) pos.getZ() * edge + z);
            }
            int fx = x + face.getStepX();
            int fy = y + face.getStepY();
            int fz = z + face.getStepZ();
            for (int i = 0; i < 4; i++) {
                float[] c = corners[i];
                light.corner(fx, fy, fz, face, CellLight.lean(face, true, c[0], c[1], c[2]),
                        CellLight.lean(face, false, c[0], c[1], c[2]), ao, lights, i);
            }
            for (int i = 0; i < 4; i++) {
                float a = fluid ? 1.0f : ao[i];
                int shaded = 0xFF000000 | ((int) (((color >> 16) & 0xFF) * a) << 16) | ((int) (((color >> 8) & 0xFF) * a) << 8)
                        | (int) ((color & 0xFF) * a);
                Meshes.vertex(builder, ox + corners[i][0] * size, oy + corners[i][1] * size, oz + corners[i][2] * size,
                        shaded, us[i], vs[i], OverlayTexture.NO_OVERLAY, lights[i],
                        face.getStepX(), face.getStepY(), face.getStepZ());
            }
            emitted++;
        }
        return emitted;
    }

    /**
     * A cube face is hidden by a neighbour drawn as a cube itself, by its own kind (water in water),
     * or by a neighbour whose real model covers the whole face - a stair's back, not its step.
     */
    private static boolean cubeOccluded(Snapshot snapshot, BlockPos pos, ReplicaCells cells, BlockState state,
                                        int x, int y, int z, Direction face) {
        BlockState neighbour = neighbourOf(snapshot, pos, cells, x, y, z, face);
        if (neighbour.isAir()) return false;
        if (neighbour == state) return true;
        // A leaf cube is see-through, so it must not hide what is behind it.
        if (cubeVoxel(neighbour)) return lodLayerOf(neighbour) == RenderType.solid();
        if (!neighbour.canOcclude()) return false;

        VoxelShape theirs = neighbour.getFaceOcclusionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, face.getOpposite());
        return !Shapes.joinIsNotEmpty(Shapes.block(), theirs, BooleanOp.ONLY_FIRST);
    }

    /** Full-cube blocks, which lose nothing by being drawn as a plain cube below the detail floor. */
    private static boolean cubeVoxel(BlockState state) {
        if (layerOf(state) == RenderType.translucent()) return false;
        return Block.isShapeFullBlock(state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
    }

    /**
     * Cut-outs keep their transparency below the detail floor. Drawn solid, a leaf texture's
     * see-through pixels came out black: the reported black boxes with a leaf pattern on them.
     */
    private static RenderType lodLayerOf(BlockState state) {
        RenderType layer = layerOf(state);
        if (layer == RenderType.translucent()) return RenderType.translucent();
        if (layer == RenderType.cutout() || layer == RenderType.cutoutMipped()) return RenderType.cutoutMipped();
        return RenderType.solid();
    }

    /** Water hides against water, waterlogged blocks and anything opaque; its surface shows to the air. */
    private static boolean fluidOccluded(Snapshot snapshot, BlockPos pos, ReplicaCells cells, BlockState state,
                                         int x, int y, int z, Direction face) {
        BlockState neighbour = neighbourOf(snapshot, pos, cells, x, y, z, face);
        if (neighbour.isAir()) return false;
        if (neighbour.getFluidState().getType().isSame(state.getFluidState().getType())) return true;
        if (cubeVoxel(neighbour)) return lodLayerOf(neighbour) == RenderType.solid();
        if (!neighbour.canOcclude()) return false;

        VoxelShape theirs = neighbour.getFaceOcclusionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, face.getOpposite());
        return !Shapes.joinIsNotEmpty(Shapes.block(), theirs, BooleanOp.ONLY_FIRST);
    }

    // Vanilla's plains water; a replica has no biome to ask.
    private static final int WATER_TINT = 0x3F76E4;

    private static FaceLook[] fluidLookOf(BlockState state, BlockRenderDispatcher blocks) {
        TextureAtlasSprite sprite = blocks.getBlockModelShaper().getParticleIcon(state);
        int tint = state.getFluidState().is(FluidTags.WATER) ? WATER_TINT : 0xFFFFFF;
        FaceLook look = new FaceLook(new float[] {sprite.getU0(), sprite.getU0(), sprite.getU1(), sprite.getU1()},
                new float[] {sprite.getV0(), sprite.getV1(), sprite.getV1(), sprite.getV0()}, tint);
        FaceLook[] looks = new FaceLook[Direction.values().length];
        java.util.Arrays.fill(looks, look);
        return looks;
    }

    private static int emit(BufferBuilder builder, PoseStack pose, List<BakedQuad> quads, BlockState state,
                            BlockColors colors, float[] shade, CellLight.View light, int x, int y, int z, boolean useAo) {
        float[] ao = new float[4];
        int[] lights = new int[4];
        float[] brightness = new float[4];
        for (BakedQuad quad : quads) {
            Direction face = quad.getDirection();
            // Vanilla's own per-face shade: tops bright, sides and undersides darker.
            float faceShade = shade[face.ordinal() * 2 + (quad.isShade() ? 1 : 0)];
            int[] data = quad.getVertices();
            // Boundary quads take light from beyond; inner ones from the cell.
            boolean flush = true;
            for (int i = 0; i < 4; i++) {
                float along = axisOf(face, data, i);
                flush &= face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? along >= 0.999f : along <= 0.001f;
            }
            int fx = x + (flush ? face.getStepX() : 0);
            int fy = y + (flush ? face.getStepY() : 0);
            int fz = z + (flush ? face.getStepZ() : 0);
            for (int i = 0; i < 4; i++) {
                float vx = Float.intBitsToFloat(data[i * QUAD_STRIDE]);
                float vy = Float.intBitsToFloat(data[i * QUAD_STRIDE + 1]);
                float vz = Float.intBitsToFloat(data[i * QUAD_STRIDE + 2]);
                light.corner(fx, fy, fz, face, CellLight.lean(face, true, vx, vy, vz), CellLight.lean(face, false, vx, vy, vz),
                        ao, lights, i);
                brightness[i] = faceShade * (useAo ? ao[i] : 1.0f);
            }
            float r = 1.0F;
            float g = 1.0F;
            float b = 1.0F;
            if (quad.isTinted()) {
                int tint = colors.getColor(state, null, null, quad.getTintIndex());
                // Grass and ferns ask the biome; with none to ask they answer -1, which drew them grey.
                if (tint == -1) tint = Compat.defaultGrass();
                r *= ((tint >> 16) & 0xFF) / 255.0F;
                g *= ((tint >> 8) & 0xFF) / 255.0F;
                b *= (tint & 0xFF) / 255.0F;
            }
            Meshes.bulk(builder, pose.last(), quad, brightness, r, g, b, lights, OverlayTexture.NO_OVERLAY);
        }
        return quads.size();
    }

    private static float axisOf(Direction face, int[] data, int vertex) {
        int offset = switch (face.getAxis()) {
            case X -> 0;
            case Y -> 1;
            case Z -> 2;
        };
        return Float.intBitsToFloat(data[vertex * QUAD_STRIDE + offset]);
    }

    /** The cell beyond this face, inside this carrier or the next one; air if there is none. */
    private static BlockState neighbourOf(Snapshot snapshot, BlockPos pos, ReplicaCells cells,
                                          int x, int y, int z, Direction face) {
        int edge = cells.edge();
        int nx = x + face.getStepX();
        int ny = y + face.getStepY();
        int nz = z + face.getStepZ();

        if (nx >= 0 && ny >= 0 && nz >= 0 && nx < edge && ny < edge && nz < edge) return cells.get(nx, ny, nz);

        ReplicaCells other = snapshot.carriers().get(pos.relative(face));
        if (other == null || other.edge() != edge) return Blocks.AIR.defaultBlockState();
        return other.get(Math.floorMod(nx, edge), Math.floorMod(ny, edge), Math.floorMod(nz, edge));
    }

    /**
     * Vanilla's own test, by shape. A stair or slab "can occlude" but covers only part of a face,
     * so hiding the face behind it whenever it could occlude at all left holes you saw straight
     * through - the gaps reported in stair roofs.
     */
    private static boolean occluded(Snapshot snapshot, BlockPos pos, ReplicaCells cells, BlockState state,
                                    int x, int y, int z, Direction face) {
        BlockState neighbour = neighbourOf(snapshot, pos, cells, x, y, z, face);
        if (neighbour.isAir()) return false;
        if (state.skipRendering(neighbour, face)) return true;
        // Leaves against leaves, as Fast graphics draws them: invisible at this size, and most of a canopy's faces.
        if (state.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock
                && neighbour.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock) return true;
        if (!neighbour.canOcclude()) return false;

        VoxelShape mine = state.getFaceOcclusionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, face);
        if (mine.isEmpty()) return false;
        VoxelShape theirs = neighbour.getFaceOcclusionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, face.getOpposite());
        return !Shapes.joinIsNotEmpty(mine, theirs, BooleanOp.ONLY_FIRST);
    }

    private static RenderType layerOf(BlockState state) {
        RenderType layer = ItemBlockRenderTypes.getChunkRenderType(state);
        return ALL_LAYERS.contains(layer) ? layer : RenderType.cutout();
    }

    private static void upload(Baked baked) {
        SectionMesh mesh = MESHES.computeIfAbsent(baked.section(),
                section -> new SectionMesh(SectionPos.of(section).origin()));
        mesh.close();

        for (Map.Entry<RenderType, Object> layer : baked.layers().entrySet()) {
            //? if >=1.20 {
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            //?} else
            /*VertexBuffer buffer = new VertexBuffer();*/
            buffer.bind();
            Meshes.upload(buffer, layer.getValue());
            mesh.buffers.put(layer.getKey(), buffer);
        }
        VertexBuffer.unbind();
        baked.memory().values().forEach(Meshes::close);

        mesh.version = baked.version();
        mesh.quads = baked.quads();
        bakeNanos += baked.nanos();
        bakes++;
    }

    private static void draw(RenderType layer, LevelRenderPass event, Minecraft mc) {
        Frustum frustum = event.frustum();
        Vec3 camera = event.cameraPos();

        boolean any = false;
        for (SectionMesh mesh : MESHES.values()) {
            if (mesh.buffers.containsKey(layer) && (frustum == null || frustum.isVisible(mesh.bounds))) {
                any = true;
                break;
            }
        }
        if (!any) return;

        layer.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        if (shader == null) {
            layer.clearRenderState();
            return;
        }
        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(fogStart * FOG_REACH);
        RenderSystem.setShaderFogEnd(fogEnd * FOG_REACH);
        Meshes.defaultUniforms(shader, event.modelView(), event.projection(), mc.getWindow());
        shader.apply();

        Uniform offset = shader.CHUNK_OFFSET;
        for (SectionMesh mesh : MESHES.values()) {
            VertexBuffer buffer = mesh.buffers.get(layer);
            if (buffer == null) continue;
            if (frustum != null && !frustum.isVisible(mesh.bounds)) continue;

            if (offset != null) {
                offset.set((float) (mesh.origin.getX() - camera.x), (float) (mesh.origin.getY() - camera.y),
                        (float) (mesh.origin.getZ() - camera.z));
                offset.upload();
            }
            buffer.bind();
            buffer.draw();
        }

        if (offset != null) offset.set(0.0F, 0.0F, 0.0F);
        shader.clear();
        VertexBuffer.unbind();
        layer.clearRenderState();
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderFogEnd(fogEnd);
    }

    /** A ghost brought to life on the client for drawing: a block entity no level ever holds. */
    private static final class LiveGhost {
        final int x;
        final int y;
        final int z;
        final BlockEntity entity;
        final BlockEntityRenderer<BlockEntity> renderer;
        boolean broken;

        LiveGhost(int x, int y, int z, BlockEntity entity, BlockEntityRenderer<BlockEntity> renderer) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.entity = entity;
            this.renderer = renderer;
        }
    }

    private static void drawGhosts(LevelRenderPass event, Minecraft mc, ClientLevel level) {
        Vec3 camera = event.cameraPos();
        Frustum frustum = event.frustum();
        PoseStack pose = event.pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float partialTick = event.partialTick();
        double reach = GHOST_DISTANCE * GHOST_DISTANCE;

        int drawn = 0;
        for (Set<BlockPos> carriers : MiniReplicaIndex.sections().values()) {
            for (BlockPos pos : carriers) {
                if (camera.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > reach) continue;
                if (!(level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity carrier)) continue;
                if (carrier.ghosts().isEmpty()) continue;
                if (frustum != null && !frustum.isVisible(new AABB(pos))) continue;

                // Source blocks per carrier edge: cells per edge times source blocks per cell.
                float step = 1.0F / (carrier.cells().edge() * carrier.cells().group());
                for (LiveGhost ghost : liveGhosts(carrier, level, mc)) {
                    if (ghost.broken) continue;

                    pose.pushPose();
                    pose.translate(pos.getX() - camera.x + ghost.x * step, pos.getY() - camera.y + ghost.y * step,
                            pos.getZ() - camera.z + ghost.z * step);
                    pose.scale(step, step, step);
                    try {
                        ghost.renderer.render(ghost.entity, partialTick, pose, buffers,
                                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                        drawn++;
                    } catch (RuntimeException failure) {
                        // A renderer that cannot cope with a level-less block entity is skipped, not retried.
                        ghost.broken = true;
                        LOGGER.warn("[MiniReplica] could not draw a {} in a replica: {}",
                                ghost.entity.getType(), failure.toString());
                    }
                    pose.popPose();
                }
            }
        }
        buffers.endBatch();
        ghostsDrawn = drawn;
    }

    @SuppressWarnings("unchecked")
    private static List<LiveGhost> liveGhosts(MiniReplicaBlockEntity carrier, ClientLevel level, Minecraft mc) {
        Object cached = carrier.ghostCache(carrier.version());
        if (cached instanceof List<?> list) return (List<LiveGhost>) list;

        List<LiveGhost> live = new ArrayList<>();
        for (ReplicaGhost ghost : carrier.ghosts()) {
            if (!(ghost.state().getBlock() instanceof EntityBlock maker)) continue;

            BlockEntity entity = maker.newBlockEntity(carrier.getBlockPos(), ghost.state());
            if (entity == null) continue;
            entity.setLevel(level);
            try {
                Meshes.loadBlockEntity(entity, ghost.data(), level);
            } catch (RuntimeException ignored) {
                // Drawn with whatever loaded; a sign with no text still beats a missing sign.
            }

            BlockEntityRenderer<BlockEntity> renderer = mc.getBlockEntityRenderDispatcher().getRenderer(entity);
            if (renderer != null) live.add(new LiveGhost(ghost.x(), ghost.y(), ghost.z(), entity, renderer));
        }
        carrier.setGhostCache(live, carrier.version());
        return live;
    }

    private static void closeAll() {
        MESHES.values().forEach(SectionMesh::close);
        MESHES.clear();
        CELL_LIGHT.clear();
        // In-flight bakes hold memory the GPU never saw; let them finish and drop it.
        for (CompletableFuture<Baked> pending : PENDING.values()) {
            pending.thenAccept(baked -> baked.memory().values().forEach(Meshes::close));
        }
        PENDING.clear();
        if (meshLevel != null) LOGGER.debug("[MiniReplica] dropped meshes for the previous level");
    }
}
