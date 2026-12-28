package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.Arrays;
import java.util.function.IntUnaryOperator;

/** Detached X-major DH 2.4.5b data. Resolve textures only on the client thread. */
final class DhGroundObjectAirColumns {
    static final int DEPTH = 4;
    final long revision;
    private final long[] runs = new long[256 * DEPTH];
    private final byte[] representatives = new byte[64 + 16 + 4 + 1];

    DhGroundObjectAirColumns(DhGroundObjectChunk chunk, IntUnaryOperator rgb) {
        revision = chunk.revision;
        var built = chunk.builtPalette();
        for (int col = 0; col < 256; col++) {
            int first = chunk.offset(col), i = chunk.end(col) - 1;
            for (int n = 0; n < DEPTH && i >= first; n++) {
                int high = i, kind = chunk.kind(i);
                // Side lighting splits walls into many runs. Never collapse an air gap.
                while (i > first && chunk.bottom(i) == chunk.top(i - 1)
                        && kind == chunk.kind(i - 1) && (n == DEPTH - 1 ||
                        (chunk.materialIndex(i) == chunk.materialIndex(i - 1) && chunk.color(i) == chunk.color(i - 1)))) i--;
                int light = chunk.light(high, DhGroundObjectChunk.UP);
                runs[col * DEPTH + n] = material(kind, rgb.applyAsInt(high))
                        | (long) (chunk.top(high) - chunk.minY) << 20 | (long) (chunk.bottom(i) - chunk.minY) << 8
                        | (light & 15) << 4 | (light >>> 4);
                i--;
            }
        }
        long[] order = new long[256];
        int index = 0;
        for (int step = 2; step <= 16; step *= 2)
            for (int x = 0; x < 16; x += step) for (int z = 0; z < 16; z += step) {
                int n = 0;
                for (int dx = 0; dx < step; dx++) for (int dz = 0; dz < step; dz++) {
                    int col = (x + dx) * 16 + z + dz;
                    order[n++] = (runs[col * DEPTH] >>> 20 & 4095L) << 16 | col;
                }
                Arrays.sort(order, 0, n);
                representatives[index++] = (byte) select(chunk, built, order, n);
            }
    }

    // Do not turn single observations in open sea into free-standing DH boxes. The native page
    // and contiguous FarMesh surface already cover them. Shores, lakes and structures still overlay.
    static boolean openSea(DhGroundObjectChunk chunk, int sea) {
        for (int col = 0; col < 256; col++) {
            int i = chunk.end(col) - 1, first = chunk.offset(col);
            if (i < first || chunk.kind(i) != DhGroundObjectChunk.WATER || chunk.top(i) != sea) return false;
            int bottom = chunk.bottom(i);
            while (bottom > sea - 16 && i > first && chunk.top(i-1) == bottom
                    && chunk.kind(i-1) == DhGroundObjectChunk.WATER) bottom = chunk.bottom(--i);
            if (bottom > sea - 16) return false;
        }
        return true;
    }

    // DH 2.4.5b RenderDataPointUtil packs material in bits 60..63 and alpha in 56..59.
    // Keep the water type even on an isolated page. Never feed the pre-darkened FarMesh colour to DH.
    static long material(int kind, int argb) {
        long rgba = (argb & 0xffffffL) << 32;
        if (kind != DhGroundObjectChunk.WATER) return 15L << 56 | rgba;
        int alpha = argb >>> 24 == 0 ? 11 : argb >>> 28;
        return (12L << 60) | ((long)alpha << 56) | rgba;
    }

    // Preserve real strips and roofs covering >= 1/4 of a sample, without magnifying a single block.
    static int select(DhGroundObjectChunk chunk, java.util.function.IntPredicate built, long[] sorted, int count) {
        int median = (int) sorted[count / 2] & 65535, hits = 0;
        for (int i = 0; i < count; i++) {
            int col = (int) sorted[i] & 65535, last = chunk.end(col) - 1;
            if (last >= chunk.offset(col) && built.test(chunk.materialIndex(last))
                    && ++hits == Math.max(2, count / 4)) return col;
        }
        return median;
    }

    /** Compare exactly the selected runs for this level, including light,
     * alpha and vertical gaps. Revision zero has different native merge rules. */
    boolean sameAt(DhGroundObjectAirColumns other, int step) {
        if ((revision == 0) != (other.revision == 0)) return false;
        if (step == 1) return Arrays.equals(runs, other.runs);
        int index = start(step);
        int cells = (16 / step) * (16 / step);
        for (int i = index; i < index + cells; i++) {
            int a = Byte.toUnsignedInt(representatives[i]) * DEPTH;
            int b = Byte.toUnsignedInt(other.representatives[i]) * DEPTH;
            if (!Arrays.equals(runs, a, a + DEPTH, other.runs, b, b + DEPTH)) return false;
        }
        return true;
    }

    private static int start(int step) {
        return switch (step) { case 1, 2 -> 0; case 4 -> 64; case 8 -> 80; default -> 84; };
    }

    void write(long[] target, int depth, int x, int z, int step) {
        write(target, depth, x, z, step, -1);
    }

    void write(long[] target, int depth, int x, int z, int step, int edge) {
        int side = 16 / step;
        int index = start(step);
        int cells = edge < 0 ? side * side : side;
        for (int i = 0; i < cells; i++) {
            int n = DhGroundObjectAirEdges.index(edge, i, side);
            int dx = n / side, dz = n % side;
            int col = step == 1 ? n : Byte.toUnsignedInt(representatives[index + n]);
            int offset = ((x + dx) * 64 + z + dz) * depth;
            if (revision == 0 && target[offset] != 0L) continue;
            int src = col * DEPTH;
            long original = target[offset], overlay = runs[src];
            // DH already blended neighbouring biomes on an identical water surface. Keep that RGB only.
            // The authoritative heights, wet/dry transitions, light and submerged runs still win.
            boolean sameWater = (overlay >>> 60) == 12 && (original >>> 60) == 12
                    && ((original ^ overlay) & 0xfff00000L) == 0;
            System.arraycopy(runs, src, target, offset, Math.min(depth, DEPTH));
            if (sameWater) target[offset] = (original & 0xffffffff00000000L) | (overlay & 0xffffffffL);
            if (depth > DEPTH) Arrays.fill(target, offset + DEPTH, offset + depth, 0L);
        }
    }
}
