package net.lostfromsleep.puhu.client.renderer;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/*
 * One block's texture stretched over a span of cells, each cell showing its share. The share is
 * read from the cell's world-lattice coordinates, so a span bigger than a block - a giant's -
 * lines up across every block it covers, and a giant part chipped into cells keeps its pixels.
 */
final class SpanUV {

    // BakedQuad vertex layout (DefaultVertexFormat.BLOCK): x, y, z, colour, u, v, light, normal.
    static final int STRIDE = 8;

    private SpanUV() {
    }

    static List<BakedQuad> spanned(List<BakedQuad> quads, int span, long x, long y, long z) {
        if (span <= 1 || quads.isEmpty()) return quads;
        List<BakedQuad> out = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) out.add(spanned(quad, span, x, y, z));
        return out;
    }

    static BakedQuad spanned(BakedQuad quad, int span, long x, long y, long z) {
        int[] data = quad.getVertices().clone();
        float[][] positions = new float[4][3];
        float[] us = new float[4];
        float[] vs = new float[4];
        for (int i = 0; i < 4; i++) {
            for (int c = 0; c < 3; c++) positions[i][c] = Float.intBitsToFloat(data[i * STRIDE + c]);
            us[i] = Float.intBitsToFloat(data[i * STRIDE + 4]);
            vs[i] = Float.intBitsToFloat(data[i * STRIDE + 5]);
        }
        remap(quad.getDirection(), positions, us, vs, span, x, y, z);
        for (int i = 0; i < 4; i++) {
            data[i * STRIDE + 4] = Float.floatToRawIntBits(us[i]);
            data[i * STRIDE + 5] = Float.floatToRawIntBits(vs[i]);
        }
        return new BakedQuad(data, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade());
    }

    // UVs as an affine map of face position, re-read at the cell's place in its span.
    static void remap(Direction face, float[][] positions, float[] us, float[] vs, int span, long x, long y, long z) {
        int[] ta = CellLight.tangent(face, true);
        int[] tb = CellLight.tangent(face, false);
        float[] a = new float[4];
        float[] b = new float[4];
        for (int i = 0; i < 4; i++) {
            a[i] = ta[0] * positions[i][0] + ta[1] * positions[i][1] + ta[2] * positions[i][2];
            b[i] = tb[0] * positions[i][0] + tb[1] * positions[i][1] + tb[2] * positions[i][2];
        }
        float det = (a[1] - a[0]) * (b[2] - b[0]) - (a[2] - a[0]) * (b[1] - b[0]);
        if (Math.abs(det) < 1.0e-6f) return;
        float uA = ((us[1] - us[0]) * (b[2] - b[0]) - (us[2] - us[0]) * (b[1] - b[0])) / det;
        float uB = ((a[1] - a[0]) * (us[2] - us[0]) - (a[2] - a[0]) * (us[1] - us[0])) / det;
        float vA = ((vs[1] - vs[0]) * (b[2] - b[0]) - (vs[2] - vs[0]) * (b[1] - b[0])) / det;
        float vB = ((a[1] - a[0]) * (vs[2] - vs[0]) - (a[2] - a[0]) * (vs[1] - vs[0])) / det;
        int oa = (int) Math.floorMod(ta[0] * x + ta[1] * y + ta[2] * z, (long) span);
        int ob = (int) Math.floorMod(tb[0] * x + tb[1] * y + tb[2] * z, (long) span);
        float u0 = us[0];
        float v0 = vs[0];
        for (int i = 0; i < 4; i++) {
            float qa = (oa + a[i]) / span;
            float qb = (ob + b[i]) / span;
            us[i] = u0 + uA * (qa - a[0]) + uB * (qb - b[0]);
            vs[i] = v0 + vA * (qa - a[0]) + vB * (qb - b[0]);
        }
    }
}
