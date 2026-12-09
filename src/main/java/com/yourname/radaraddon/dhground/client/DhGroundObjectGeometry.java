package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/**
 * Pure, bounded surface mesher for observed vertical runs. Air is never a run:
 * roofs, trunks, canopies and bridge undersides retain their separate faces.
 * Equal coplanar faces are joined without smoothing either height or colour.
 */
final class DhGroundObjectGeometry {
    static final int CHUNKS = 4, BLOCKS = CHUNKS * 16;
    static final int MAX_RAW_FACES = 262144, MAX_FACE_KEYS = 65536;
    private final DhGroundObjectChunk[] chunks;
    private final BooleanSupplier cancelled;
    private final Map<DhGroundObjectFaceKey, BitSet> faces = new HashMap<>();
    private int rawFaces;

    private DhGroundObjectGeometry(DhGroundObjectChunk[] chunks, BooleanSupplier cancelled) {
        if (chunks.length != CHUNKS * CHUNKS) throw new IllegalArgumentException("Object group length");
        this.chunks = chunks;
        this.cancelled = cancelled;
    }

    static void build(DhGroundObjectChunk[] chunks, BooleanSupplier cancelled, DhGroundObjectFaceSink sink) {
        DhGroundObjectGeometry mesh = new DhGroundObjectGeometry(chunks, cancelled);
        mesh.collect();
        mesh.emit(sink);
    }

    private DhGroundObjectChunk at(int x, int z) {
        if (x < 0 || z < 0 || x >= BLOCKS || z >= BLOCKS) return null;
        return chunks[(x >> 4) * CHUNKS + (z >> 4)];
    }

    private static int column(int x, int z) {
        return (x & 15) * DhGroundObjectChunk.SIDE + (z & 15);
    }

    private void collect() {
        for (int x = 0; x < BLOCKS; x++) {
            checkCancelled();
            for (int z = 0; z < BLOCKS; z++) {
                DhGroundObjectChunk chunk = at(x, z);
                if (chunk == null) continue; // Unknown is not a fabricated surface or an ownership claim.
                int col = column(x, z), begin = chunk.offset(col), end = chunk.end(col);
                for (int i = begin; i < end; i++) {
                    int bottom = chunk.bottom(i), top = chunk.top(i), kind = chunk.kind(i), rgb = chunk.color(i);
                    if (i == begin || chunk.top(i - 1) != bottom || !occludes(kind, chunk.kind(i - 1)))
                        face(2, bottom, x, z, x + 1, z + 1, rgb, kind);
                    if (i + 1 == end || chunk.bottom(i + 1) != top || !occludes(kind, chunk.kind(i + 1)))
                        face(3, top, x, z, x + 1, z + 1, rgb, kind);
                    side(0, x, z, x - 1, z, bottom, top, rgb, kind);
                    side(1, x + 1, z, x + 1, z, bottom, top, rgb, kind);
                    side(4, z, x, x, z - 1, bottom, top, rgb, kind);
                    side(5, z + 1, x, x, z + 1, bottom, top, rgb, kind);
                }
            }
        }
    }

    /** Solid faces below water remain available to the solid pass; liquids never hide a solid. */
    private static boolean occludes(int own, int neighbour) {
        return neighbour != DhGroundObjectChunk.WATER || own == DhGroundObjectChunk.WATER;
    }

    private void side(int axis, int plane, int u, int nx, int nz, int bottom, int top, int rgb, int kind) {
        DhGroundObjectChunk neighbour = at(nx, nz);
        int next = bottom;
        if (neighbour != null) {
            int col = column(nx, nz);
            for (int i = neighbour.offset(col); i < neighbour.end(col) && next < top; i++) {
                int nb = neighbour.bottom(i), nt = neighbour.top(i);
                if (nt <= next || !occludes(kind, neighbour.kind(i))) continue;
                if (nb >= top) break;
                if (nb > next) face(axis, plane, u, next, u + 1, Math.min(nb, top), rgb, kind);
                next = Math.max(next, nt);
            }
        }
        if (next < top) face(axis, plane, u, next, u + 1, top, rgb, kind);
    }

    private void face(int axis, int plane, int u0, int v0, int u1, int v1, int rgb, int kind) {
        if (++rawFaces > MAX_RAW_FACES) throw new IllegalArgumentException("Object surface face budget");
        boolean horizontal = axis == 2 || axis == 3;
        DhGroundObjectFaceKey key = new DhGroundObjectFaceKey(axis, plane, horizontal ? 0 : v0,
                horizontal ? 0 : v1, rgb, kind);
        BitSet bits = faces.get(key);
        if (bits == null) {
            if (faces.size() == MAX_FACE_KEYS) throw new IllegalArgumentException("Object material face budget");
            bits = new BitSet();
            faces.put(key, bits);
        }
        // Input rectangles are one block wide. Horizontal input is one square.
        bits.set(horizontal ? u0 * BLOCKS + v0 : u0);
    }

    private void emit(DhGroundObjectFaceSink sink) {
        for (Map.Entry<DhGroundObjectFaceKey, BitSet> entry : faces.entrySet()) {
            checkCancelled();
            DhGroundObjectFaceKey key = entry.getKey();
            BitSet bits = entry.getValue();
            for (int first = bits.nextSetBit(0); first >= 0; first = bits.nextSetBit(first)) {
                if (key.axis() == 2 || key.axis() == 3) {
                    int u0 = first / BLOCKS, v0 = first % BLOCKS;
                    int v1 = Math.min(BLOCKS, bits.nextClearBit(first) - u0 * BLOCKS);
                    int u1 = u0 + 1;
                    while (u1 < BLOCKS && bits.nextClearBit(u1 * BLOCKS + v0) >= u1 * BLOCKS + v1) u1++;
                    for (int u = u0; u < u1; u++) bits.clear(u * BLOCKS + v0, u * BLOCKS + v1);
                    sink.quad(key.axis(), key.plane(), u0, v0, u1, v1, key.rgb(), key.kind());
                } else {
                    int until = bits.nextClearBit(first);
                    bits.clear(first, until);
                    sink.quad(key.axis(), key.plane(), first, key.bottom(), until, key.top(), key.rgb(), key.kind());
                }
            }
        }
    }

    private void checkCancelled() {
        if (cancelled.getAsBoolean()) throw new CancellationException("Retired object mesh generation");
    }
}
