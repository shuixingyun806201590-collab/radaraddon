package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** One four-int face per instance. Coordinates are page relative in X/Z and signed world Y.
 * The fourth component has bit 8 set. Ordinary two-component UV2 attributes have w=1. */
final class DhGroundObjectQuads implements DhGroundObjectFaceSink {
    // Coarse X/Z boundaries are multiples of eight. Store them in four-block units to
    // fit the existing 7-bit layout without rounding Y, materials, light or AO.
    private final boolean coarse;
    DhGroundObjectQuads() { this(false); }
    DhGroundObjectQuads(boolean coarse) { this.coarse = coarse; }
    private int[] words = new int[4096];
    private int size, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
    private boolean water, solid;

    @Override public void quad(int axis, int p, int u, int v, int x, int y, int rgb, int kind) {
        quadLit(axis, p, u, v, x, y, rgb, kind, 240, 15);
    }

    @Override public void quadLit(int axis, int p, int u, int v, int x, int y, int rgb, int kind, int light, int ao) {
        if (size >= DhGroundObjectMeshBuild.MAX_VERTICES / 6 * 4)
            throw new IllegalArgumentException("Object vertex budget");
        boolean horizontal = axis == 2 || axis == 3;
        int lo = horizontal ? p : v, hi = horizontal ? p : y;
        int q = horizontal ? v : p, end = horizontal ? y : p;
        if (coarse) {
            if (((u | x | q | end) & 3) != 0) throw new IllegalArgumentException("Misaligned coarse face");
            u >>= 2; x >>= 2; q >>= 2; end >>= 2;
        }
        if (axis < 0 || axis > 5 || u < 0 || u >= x || x > 64 || v >= y || lo < Short.MIN_VALUE
                || hi > Short.MAX_VALUE || q < 0 || end > 64 || (kind & ~15) != 0 || (ao & ~15) != 0 || (light & ~255) != 0)
            throw new IllegalArgumentException("Invalid packed face");
        if (size == words.length) words = Arrays.copyOf(words, size * 2);
        words[size++] = u | x << 7 | q << 14 | end << 21 | axis << 28;
        words[size++] = (lo & 65535) | hi << 16;
        words[size++] = (rgb & 0xffffff) | kind << 24 | ao << 28;
        words[size++] = (coarse ? 768 : 256) | light;
        minY = Math.min(minY, lo);
        maxY = Math.max(maxY, hi);
        if (kind == DhGroundObjectChunk.WATER) water = true; else solid = true;
    }

    record Data(int[] words, int minY, int maxY, boolean solid, boolean water) {
        int bytes() { return words.length * 4; }
        DhGroundPartBounds bounds() {
            return DhGroundPartBounds.page(minY, maxY, words.length > 0 && (words[3] & 512) != 0 ? 256 : 64);
        }
    }

    Data finish() {
        if (!water || !solid) return new Data(Arrays.copyOf(words, size), minY, maxY, solid, water);
        // Preserve solid-then-water order when both passes share a draw.
        int[] ordered = new int[size];
        int cursor = 0;
        for (int lane = 0; lane < 2; lane++) for (int i = 0; i < size; i += 4) {
            if ((((words[i+2] >>> 24) & 15) == DhGroundObjectChunk.WATER) != (lane == 1)) continue;
            System.arraycopy(words, i, ordered, cursor, 4);
            cursor += 4;
        }
        return new Data(ordered, minY, maxY, solid, water);
    }

    static Data bake(DhGroundObjectChunk[] chunks, Map<String, DhGroundObjectFaceMaterial> materials, BooleanSupplier cancelled) {
        var sink = new DhGroundObjectQuads();
        DhGroundObjectGeometry.build(chunks, cancelled, sink, materials);
        return sink.finish();
    }

    static DhGroundObjectBuilt build(DhGroundObjectJob job, BooleanSupplier cancelled, DhGroundObjectPageCache cache) {
        Data data = cache == null ? bake(job.chunks, job.materials, cancelled) : cache.resolve(job, cancelled);
        long[] members = Arrays.stream(job.chunks).filter(java.util.Objects::nonNull).mapToLong(DhGroundObjectChunk::key).toArray();
        return new DhGroundObjectBuilt(job.generation, job.group, job.version, members,
                data.bytes() == 0 ? List.of() : List.of(new DhGroundObjectBufferPart(data)), members.length,
                DhGroundObjectProof.fine(job.chunks, job.sources));
    }
}
