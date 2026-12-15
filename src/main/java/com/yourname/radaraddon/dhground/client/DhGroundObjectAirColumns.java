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
        boolean[] built = builtPalette(chunk);
        for (int col = 0; col < 256; col++) {
            int first = chunk.offset(col), i = chunk.end(col) - 1;
            for (int n = 0; n < DEPTH && i >= first; n++) {
                int high = i, kind = chunk.kind(i);
                // Side lighting splits walls into many runs. Never collapse an air gap.
                while (i > first && chunk.bottom(i) == chunk.top(i - 1)
                        && kind == chunk.kind(i - 1) && (n == DEPTH - 1 ||
                        (chunk.materialIndex(i) == chunk.materialIndex(i - 1) && chunk.color(i) == chunk.color(i - 1)))) i--;
                int light = chunk.light(high, DhGroundObjectChunk.UP);
                long alpha = kind == DhGroundObjectChunk.WATER ? 10 : 15;
                runs[col * DEPTH + n] = alpha << 56 | (rgb.applyAsInt(high) & 0xffffffL) << 32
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

    static boolean[] builtPalette(DhGroundObjectChunk chunk) {
        boolean[] result = new boolean[chunk.materialCount()];
        for (int i = 0; i < result.length; i++) {
            String id = chunk.materialName(i);
            int properties = id.indexOf('[');
            if (properties >= 0) id = id.substring(0, properties);
            result[i] = id.endsWith(":dirt_path") || id.endsWith(":gravel") || id.contains("asphalt")
                    || id.contains("concrete") || id.contains("brick") || id.contains("cobblestone")
                    || id.endsWith("_slab") || id.endsWith("_stairs") || id.endsWith("_planks")
                    || id.endsWith(":packed_mud") || id.endsWith(":smooth_stone") || id.contains("pavement");
        }
        return result;
    }

    // Preserve real strips and roofs covering >= 1/4 of a sample, without magnifying a single block.
    static int select(DhGroundObjectChunk chunk, boolean[] built, long[] sorted, int count) {
        int median = (int) sorted[count / 2] & 65535, hits = 0;
        for (int i = 0; i < count; i++) {
            int col = (int) sorted[i] & 65535, last = chunk.end(col) - 1;
            if (last >= chunk.offset(col) && built[chunk.materialIndex(last)]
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
            System.arraycopy(runs, col * DEPTH, target, offset, Math.min(depth, DEPTH));
            if (depth > DEPTH) Arrays.fill(target, offset + DEPTH, offset + depth, 0L);
        }
    }
}
