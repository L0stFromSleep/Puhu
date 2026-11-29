package net.lostfromsleep.puhu.client.renderer;

import net.lostfromsleep.puhu.client.PuhuClientPlatform;
import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.giant.Giants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/*
 * A giant part's share of its giant, as quads, so vanilla's own chunk renderer gives culling,
 * smooth light and AO for free. A full cube shows its faces with a size-th of the texture each, so
 * a giant with holes mined out of it still shows the right pixels on every exposed face; anything
 * else can't be split, so it is the giant's model scaled up and clipped to this one block.
 *
 * The geometry is the same on every loader. What differs is only how a model is asked for its
 * quads, which goes through PuhuClientPlatform.
 */
public final class GiantSlices {

    public static final int UNCULLED = 6;
    private static final float EPSILON = 1.0e-5f;

    // Unit-cube corners per face, in vanilla's own winding.
    private static final float[][][] CUBE = {
            {{0, 0, 1}, {0, 0, 0}, {1, 0, 0}, {1, 0, 1}},
            {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}},
            {{1, 1, 0}, {1, 0, 0}, {0, 0, 0}, {0, 1, 0}},
            {{0, 1, 1}, {0, 0, 1}, {1, 0, 1}, {1, 1, 1}},
            {{0, 1, 0}, {0, 0, 0}, {0, 0, 1}, {0, 1, 1}},
            {{1, 1, 1}, {1, 0, 1}, {1, 0, 0}, {1, 1, 0}}
    };

    private record Key(BlockState state, @Nullable RenderType layer, int size, int x, int y, int z) {}

    private static final Map<Key, List<BakedQuad>[]> SLICES = new ConcurrentHashMap<>();
    private static final Map<TextureAtlasSprite, List<BakedQuad>[]> CUBES = new ConcurrentHashMap<>();

    private GiantSlices() {
    }

    public static void clear() {
        SLICES.clear();
        CUBES.clear();
    }

    public static int index(@Nullable Direction side) {
        return side == null ? UNCULLED : side.ordinal();
    }

    public static BakedModel modelOf(Giant giant) {
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(giant.state());
    }

    /** This part's quads of its giant, per cull face with the unculled ones last. */
    public static List<BakedQuad>[] of(Giant giant, BlockPos pos, @Nullable RenderType layer) {
        int size = giant.size();
        Key key = new Key(giant.state(), layer, size, Math.floorMod(pos.getX(), size),
                Math.floorMod(pos.getY(), size), Math.floorMod(pos.getZ(), size));
        return SLICES.computeIfAbsent(key, GiantSlices::build);
    }

    @SuppressWarnings("unchecked")
    private static List<BakedQuad>[] build(Key key) {
        List<BakedQuad>[] out = new List[UNCULLED + 1];
        for (int i = 0; i < out.length; i++) out[i] = new ArrayList<>();
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(key.state());
        boolean divisible = Giants.divisible(key.state());
        for (int i = 0; i < out.length; i++) {
            Direction side = i == UNCULLED ? null : Direction.values()[i];
            // One variant across every part, or a randomly rotated texture would differ block to block.
            for (BakedQuad quad : PuhuClientPlatform.quads(model, key.state(), side, RandomSource.create(42L), key.layer())) {
                if (divisible) out[i].add(SpanUV.spanned(quad, key.size(), key.x(), key.y(), key.z()));
                else clip(quad, key, out);
            }
        }
        return out;
    }

    // The quad scaled up to the giant, clipped to this part's block, as quads again.
    private static void clip(BakedQuad quad, Key key, List<BakedQuad>[] out) {
        int[] data = quad.getVertices();
        int size = key.size();
        List<float[]> polygon = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            int at = i * SpanUV.STRIDE;
            polygon.add(new float[]{
                    Float.intBitsToFloat(data[at]) * size - key.x(),
                    Float.intBitsToFloat(data[at + 1]) * size - key.y(),
                    Float.intBitsToFloat(data[at + 2]) * size - key.z(),
                    Float.intBitsToFloat(data[at + 4]),
                    Float.intBitsToFloat(data[at + 5])});
        }
        for (int axis = 0; axis < 3 && polygon.size() >= 3; axis++) {
            polygon = clipPlane(polygon, axis, 0.0f, true);
            polygon = clipPlane(polygon, axis, 1.0f, false);
        }
        if (polygon.size() < 3) return;

        int bucket = cullBucket(polygon, quad.getDirection());
        for (int i = 1; i + 1 < polygon.size(); i += 2) {
            float[] last = i + 2 < polygon.size() ? polygon.get(i + 2) : polygon.get(i + 1);
            out[bucket].add(quadOf(quad, polygon.get(0), polygon.get(i), polygon.get(i + 1), last));
        }
    }

    // Sutherland-Hodgman against one face of the unit cube, carrying position and UV.
    private static List<float[]> clipPlane(List<float[]> polygon, int axis, float bound, boolean keepAbove) {
        List<float[]> out = new ArrayList<>(polygon.size() + 2);
        int n = polygon.size();
        for (int i = 0; i < n; i++) {
            float[] here = polygon.get(i);
            float[] next = polygon.get((i + 1) % n);
            boolean hereIn = keepAbove ? here[axis] >= bound - EPSILON : here[axis] <= bound + EPSILON;
            boolean nextIn = keepAbove ? next[axis] >= bound - EPSILON : next[axis] <= bound + EPSILON;
            if (hereIn) out.add(here);
            if (hereIn != nextIn) {
                float t = (bound - here[axis]) / (next[axis] - here[axis]);
                float[] cut = new float[5];
                for (int c = 0; c < 5; c++) cut[c] = here[c] + (next[c] - here[c]) * t;
                out.add(cut);
            }
        }
        return out;
    }

    // Lying on this block's own face, facing out of it: culled against that neighbour like any face.
    private static int cullBucket(List<float[]> polygon, Direction facing) {
        int axis = facing.getAxis().ordinal();
        float plane = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0f : 0.0f;
        for (float[] vertex : polygon) {
            if (Math.abs(vertex[axis] - plane) > EPSILON) return UNCULLED;
        }
        return facing.ordinal();
    }

    private static BakedQuad quadOf(BakedQuad source, float[] a, float[] b, float[] c, float[] d) {
        int[] from = source.getVertices();
        int[] data = new int[4 * SpanUV.STRIDE];
        float[][] corners = {a, b, c, d};
        for (int i = 0; i < 4; i++) {
            int at = i * SpanUV.STRIDE;
            data[at] = Float.floatToRawIntBits(corners[i][0]);
            data[at + 1] = Float.floatToRawIntBits(corners[i][1]);
            data[at + 2] = Float.floatToRawIntBits(corners[i][2]);
            data[at + 3] = from[3];
            data[at + 4] = Float.floatToRawIntBits(corners[i][3]);
            data[at + 5] = Float.floatToRawIntBits(corners[i][4]);
            data[at + 6] = from[6];
            data[at + 7] = from[7];
        }
        return new BakedQuad(data, source.getTintIndex(), source.getDirection(), source.getSprite(), source.isShade());
    }

    /** A plain cube in one sprite, for the breaking overlay, which only needs a surface to crack. */
    @SuppressWarnings("unchecked")
    public static List<BakedQuad>[] cube(TextureAtlasSprite sprite) {
        return CUBES.computeIfAbsent(sprite, icon -> {
            List<BakedQuad>[] faces = new List[UNCULLED + 1];
            for (Direction side : Direction.values()) faces[side.ordinal()] = List.of(face(side, icon));
            faces[UNCULLED] = List.of();
            return faces;
        });
    }

    private static BakedQuad face(Direction side, TextureAtlasSprite sprite) {
        float[][] corners = CUBE[side.ordinal()];
        float[] us = {sprite.getU0(), sprite.getU0(), sprite.getU1(), sprite.getU1()};
        float[] vs = {sprite.getV0(), sprite.getV1(), sprite.getV1(), sprite.getV0()};
        int normal = (side.getStepX() * 127 & 0xFF) | (side.getStepY() * 127 & 0xFF) << 8 | (side.getStepZ() * 127 & 0xFF) << 16;
        int[] data = new int[4 * SpanUV.STRIDE];
        for (int i = 0; i < 4; i++) {
            int at = i * SpanUV.STRIDE;
            data[at] = Float.floatToRawIntBits(corners[i][0]);
            data[at + 1] = Float.floatToRawIntBits(corners[i][1]);
            data[at + 2] = Float.floatToRawIntBits(corners[i][2]);
            data[at + 3] = -1;
            data[at + 4] = Float.floatToRawIntBits(us[i]);
            data[at + 5] = Float.floatToRawIntBits(vs[i]);
            data[at + 6] = 0;
            data[at + 7] = normal;
        }
        return new BakedQuad(data, -1, side, sprite, true);
    }
}
