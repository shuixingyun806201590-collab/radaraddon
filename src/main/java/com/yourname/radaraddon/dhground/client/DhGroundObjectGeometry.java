package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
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
    private final Map<String, DhGroundObjectFaceMaterial> materials;
    private final DhGroundObjectFaceBatch batch;

    // One cell of padding around the group keeps all side and AO probes within bounds.
    // Zero means empty. A non-empty solid interval has bottom < top, so it can never equal
    // either sentinel. Water and gaps require the original per-run visibility checks.
    private static final int STRIDE = BLOCKS + 2, COMPLEX = -1;
    private final int[] solids = new int[STRIDE * STRIDE];

    private void indexSolids() {
        for (int x = 0; x < BLOCKS; x++) {
            checkCancelled();
            for (int z = 0; z < BLOCKS; z++) {
                DhGroundObjectChunk chunk = at(x, z);
                if (chunk == null) continue;
                int col = column(x, z), start = chunk.offset(col), end = chunk.end(col);
                if (start == end) continue;
                int bottom = chunk.bottom(start), top = bottom;
                int idx = (x + 1) * STRIDE + z + 1;
                for (int i = start; i < end; i++) {
                    if (chunk.bottom(i) != top || chunk.kind(i) == DhGroundObjectChunk.WATER) {
                        solids[idx] = COMPLEX;
                        break;
                    }
                    top = chunk.top(i);
                }
                if (solids[idx] != COMPLEX) solids[idx] = (bottom << 16) | (top & 65535);
            }
        }
    }

    private DhGroundObjectGeometry(DhGroundObjectChunk[] chunks, BooleanSupplier cancelled, Map<String, DhGroundObjectFaceMaterial> materials) {
        if (chunks.length != CHUNKS * CHUNKS) throw new IllegalArgumentException("Object group length");
        this.chunks = chunks;
        this.cancelled = cancelled;
        this.materials = materials;
        this.batch = new DhGroundObjectFaceBatch(BLOCKS, 1, cancelled);
    }

    static void build(DhGroundObjectChunk[] chunks, BooleanSupplier cancelled, DhGroundObjectFaceSink sink) {
        build(chunks, cancelled, sink, Map.of());
    }

    static void build(DhGroundObjectChunk[] chunks, BooleanSupplier cancelled, DhGroundObjectFaceSink sink, Map<String, DhGroundObjectFaceMaterial> materials) {
        DhGroundObjectGeometry mesh = new DhGroundObjectGeometry(chunks, cancelled, materials);
        mesh.indexSolids();
        mesh.collect();
        mesh.batch.emit(sink);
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
                    int bottom = chunk.bottom(i), top = chunk.top(i), kind = chunk.kind(i);
                    if (i == begin || chunk.top(i - 1) != bottom || !occludes(kind, chunk.kind(i - 1)))
                        face(2, bottom, x, z, z + 1, chunk, i, x, z, bottom);
                    if (i + 1 == end || chunk.bottom(i + 1) != top || !occludes(kind, chunk.kind(i + 1)))
                        face(3, top, x, z, z + 1, chunk, i, x, z, top - 1);
                    side(0, x, z, x - 1, z, bottom, top, chunk, i);
                    side(1, x + 1, z, x + 1, z, bottom, top, chunk, i);
                    side(4, z, x, x, z - 1, bottom, top, chunk, i);
                    side(5, z + 1, x, x, z + 1, bottom, top, chunk, i);
                }
            }
        }
    }

    /** Solid faces below water remain available to the solid pass; liquids never hide a solid. */
    private static boolean occludes(int own, int neighbour) {
        return neighbour != DhGroundObjectChunk.WATER || own == DhGroundObjectChunk.WATER;
    }

    private void side(int axis, int plane, int u, int nx, int nz, int bottom, int top, DhGroundObjectChunk own, int span) {
        int solid = solids[(nx + 1) * STRIDE + nz + 1];
        if ((solid >> 16) <= bottom && (short) solid >= top) return;
        int kind = own.kind(span);
        DhGroundObjectChunk neighbour = at(nx, nz);
        int next = bottom;
        if (neighbour != null) {
            int col = column(nx, nz);
            for (int i = neighbour.offset(col); i < neighbour.end(col) && next < top; i++) {
                int nb = neighbour.bottom(i), nt = neighbour.top(i);
                if (nt <= next || !occludes(kind, neighbour.kind(i))) continue;
                if (nb >= top) break;
                if (nb > next) face(axis, plane, u, next, Math.min(nb, top), own, span, nx - (axis == 0 ? -1 : axis == 1 ? 1 : 0), nz - (axis == 4 ? -1 : axis == 5 ? 1 : 0), (next + Math.min(nb, top)) / 2);
                next = Math.max(next, nt);
            }
        }
        if (next < top) face(axis, plane, u, next, top, own, span, nx - (axis == 0 ? -1 : axis == 1 ? 1 : 0), nz - (axis == 4 ? -1 : axis == 5 ? 1 : 0), (next + top) / 2);
    }

    private void face(int axis, int plane, int u, int v0, int v1, DhGroundObjectChunk chunk, int span, int x, int z, int y) {
        int rgb = DhGroundObjectMaterials.color(materials, chunk.material(span), axis, chunk.color(span), chunk.tintKind(span));
        int ao = ambient(axis, x, y, z);
        batch.face(axis, plane, u, v0, v1, rgb, chunk.kind(span), chunk.light(span, axis), ao);
    }

    private int covered(int index, int y) {
        int solid = solids[index];
        if (solid != COMPLEX) return (solid >> 16) <= y && (short) solid > y ? 1 : 0;
        int x = index / STRIDE - 1, z = index % STRIDE - 1;
        DhGroundObjectChunk chunk = at(x, z);
        int col = column(x, z);
        for (int i = chunk.offset(col); i < chunk.end(col); i++) {
            if (chunk.bottom(i) > y) break;
            if (chunk.top(i) > y && chunk.kind(i) != DhGroundObjectChunk.WATER) return 1;
        }
        return 0;
    }

    /** Local contact occlusion on the outward side of the face. Unknown neighbours never manufacture darkness. */
    private int ambient(int face, int x, int y, int z) {
        int nx = face == 0 ? -1 : face == 1 ? 1 : 0;
        int ny = face == 2 ? -1 : face == 3 ? 1 : 0;
        int nz = face == 4 ? -1 : face == 5 ? 1 : 0;
        int index = (x + 1 + nx) * STRIDE + z + 1 + nz;
        int occupied = 0;
        if (ny != 0) {
            int h = y + ny;
            for (int a = index - STRIDE; a <= index + STRIDE; a += STRIDE) {
                occupied += covered(a - 1, h) + covered(a + 1, h);
                if (a != index) occupied += covered(a, h);
            }
        } else {
            int step = nx != 0 ? 1 : STRIDE;
            for (int h = y - 1; h <= y + 1; h++) {
                occupied += covered(index - step, h) + covered(index + step, h);
                if (h != y) occupied += covered(index, h);
            }
        }
        return Math.max(9, 15 - occupied);
    }

    private void checkCancelled() {
        if (cancelled.getAsBoolean()) throw new CancellationException("Retired object mesh generation");
    }
}
