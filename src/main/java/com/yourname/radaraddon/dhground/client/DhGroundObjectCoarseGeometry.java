package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** A 256-block page of 8-block columns. All data is derived from complete observed chunks, including air gaps. */
final class DhGroundObjectCoarseGeometry {
    static final int CHUNKS = 16, CELLS = 32, BLOCKS = 256;
    private final DhGroundObjectCoarseChunk[] chunks;
    private final BooleanSupplier cancelled;
    private final Map<String, DhGroundObjectFaceMaterial> materials;
    private final DhGroundObjectFaceBatch batch;
    private final int step, cells, detailMask;
    private final DhGroundObjectCoarseColumn[] wide;
    private final int[] minimum;
    private DhGroundObjectCoarseGeometry(DhGroundObjectCoarseChunk[] chunks, BooleanSupplier cancelled, Map<String, DhGroundObjectFaceMaterial> materials, int step, int detailMask) {
        this.detailMask = detailMask;
        if (chunks.length != CHUNKS * CHUNKS) throw new IllegalArgumentException("Coarse page size");
        if (step < 8 || step > 256 || (step & (step - 1)) != 0) throw new IllegalArgumentException("Coarse page detail");
        this.step = step; cells = BLOCKS / step;
        this.chunks = chunks; this.cancelled = cancelled; this.materials = materials;
        batch = new DhGroundObjectFaceBatch(cells, step, cancelled);
        wide = step > 16 ? new DhGroundObjectCoarseColumn[cells * cells] : null;
        minimum = step > 16 ? new int[cells * cells] : null;
        if (wide != null) {
            int scale = step / 16;
            java.util.ArrayList<DhGroundObjectCoarseColumn> selected = new java.util.ArrayList<>(scale * scale);
            for (int x = 0; x < cells; x++) for (int z = 0; z < cells; z++) {
                selected.clear(); int low = Short.MAX_VALUE;
                for (int dx = 0; dx < scale; dx++) for (int dz = 0; dz < scale; dz++) {
                    DhGroundObjectCoarseChunk chunk = chunks[(x * scale + dx) * CHUNKS + z * scale + dz];
                    if (chunk == null || chunk.empty) continue;
                    low = Math.min(low, chunk.aggregateMinimum);
                    if (chunk.aggregate.size() > 0) selected.add(chunk.aggregate);
                }
                selected.sort(java.util.Comparator.comparingInt(c -> c.tops[c.size() - 1]));
                if (!selected.isEmpty()) wide[x * cells + z] = selected.get(selected.size() / 2);
                minimum[x * cells + z] = low;
            }
        }
    }
    static void build(DhGroundObjectCoarseChunk[] chunks, BooleanSupplier cancelled, DhGroundObjectFaceSink sink, Map<String, DhGroundObjectFaceMaterial> materials) {
        build(chunks, cancelled, sink, materials, 8);
    }
    static void build(DhGroundObjectCoarseChunk[] chunks, BooleanSupplier cancelled, DhGroundObjectFaceSink sink, Map<String, DhGroundObjectFaceMaterial> materials, int step) {
        build(chunks, cancelled, sink, materials, step, DhGroundObjectLod.ALL);
    }
    static void build(DhGroundObjectCoarseChunk[] chunks, BooleanSupplier cancelled, DhGroundObjectFaceSink sink,
                      Map<String, DhGroundObjectFaceMaterial> materials, int step, int detailMask) {
        DhGroundObjectCoarseGeometry mesh = new DhGroundObjectCoarseGeometry(chunks, cancelled, materials, step, detailMask);
        mesh.collect(); mesh.batch.emit(sink);
    }
    // Mixed pages share one grid: a compact patch simply repeats the observed
    // aggregate. Adjacent detailed patches can expose faces without T-junction holes.
    private boolean detail(int x, int z) {
        return (detailMask & (1 << ((x >> 3) * 4 + (z >> 3)))) != 0;
    }
    private DhGroundObjectCoarseColumn at(int x, int z) {
        if (x < 0 || z < 0 || x >= cells || z >= cells) return null;
        if (step > 16) return wide[x * cells + z];
        if (step == 16) {
            DhGroundObjectCoarseChunk chunk = chunks[x * CHUNKS + z];
            return chunk == null ? null : chunk.aggregate;
        }
        DhGroundObjectCoarseChunk chunk = chunks[(x >> 1) * CHUNKS + (z >> 1)];
        return chunk == null ? null : detail(x, z) ? chunk.columns[(x & 1) * 2 + (z & 1)] : chunk.aggregate;
    }
    private void collect() {
        for (int x = 0; x < cells; x++) {
            if (cancelled.getAsBoolean()) throw new CancellationException("Retired coarse page");
            for (int z = 0; z < cells; z++) {
                DhGroundObjectCoarseColumn c = at(x, z); if (c == null) continue;
                for (int i = 0; i < c.size(); i++) {
                    int bottom = c.bottoms[i], top = c.tops[i], kind = c.kinds[i];
                    if (i == 0 || c.tops[i - 1] != bottom || !occludes(kind, c.kinds[i - 1])) face(2, bottom, x, z, z + 1, c, i);
                    if (i + 1 == c.size() || c.bottoms[i + 1] != top || !occludes(kind, c.kinds[i + 1])) face(3, top, x, z, z + 1, c, i);
                    side(0, x * step, z, x - 1, z, c, i); side(1, (x + 1) * step, z, x + 1, z, c, i);
                    side(4, z * step, x, x, z - 1, c, i); side(5, (z + 1) * step, x, x, z + 1, c, i);
                }
            }
        }
    }
    private static boolean occludes(int own, int neighbour) { return neighbour != DhGroundObjectChunk.WATER || own == DhGroundObjectChunk.WATER; }
    private void side(int axis, int plane, int u, int nx, int nz, DhGroundObjectCoarseColumn own, int span) {
        int next = own.bottoms[span], top = own.tops[span], kind = own.kinds[span];
        DhGroundObjectCoarseColumn c = at(nx, nz);
        // At a real chunk boundary either side may switch atomically to fine geometry. Retain a short vertical
        // skirt down to the neighbour's lowest real column, so a fine valley cannot open a crack under a coarse median.
        if (c != null && plane % 16 == 0) {
            int low;
            if (step > 16) low = minimum[nx * cells + nz];
            else {
                DhGroundObjectCoarseChunk neighbour = step == 16 ? chunks[nx * CHUNKS + nz] : chunks[(nx >> 1) * CHUNKS + (nz >> 1)];
                low = step == 16 || !detail(nx, nz) || neighbour.compact ? neighbour.aggregateMinimum
                        : neighbour.minimumTop[(nx & 1) * 2 + (nz & 1)];
            }
            int skirt = Math.max(next, low);
            if (skirt < top) exposed(axis, plane, u, skirt, top, own, span, c);
            top = Math.min(top, skirt);
        }
        if (c != null) for (int i = 0; i < c.size() && next < top; i++) {
            if (c.tops[i] <= next || !occludes(kind, c.kinds[i])) continue;
            if (c.bottoms[i] >= top) break;
            if (c.bottoms[i] > next) face(axis, plane, u, next, Math.min(c.bottoms[i], top), own, span);
            next = Math.max(next, c.tops[i]);
        }
        if (next < top) exposed(axis, plane, u, next, top, own, span, c);
    }
    private void exposed(int axis, int plane, int u, int bottom, int top, DhGroundObjectCoarseColumn own,
                         int span, DhGroundObjectCoarseColumn neighbour) {
        int light = Byte.toUnsignedInt(own.lights[span * 6 + axis]);
        // A column from inside a hill can have zero side sky even across several material changes.
        // Only the part above the adjacent surface sees that surface's sky. Keep cavern faces and block light.
        if ((light & 240) == 0 && neighbour != null && neighbour.size() > 0) {
            int last = neighbour.size() - 1;
            int edge = neighbour.tops[last], sky = neighbour.lights[last * 6 + DhGroundObjectChunk.UP] & 240;
            if (sky != 0 && top > edge) {
                if (bottom < edge) face(axis, plane, u, bottom, edge, own, span);
                bottom = Math.max(bottom, edge);
                light |= sky;
            }
        }
        emit(axis, plane, u, bottom, top, own, span, light);
    }

    private void face(int face, int plane, int u, int v0, int v1, DhGroundObjectCoarseColumn c, int span) {
        emit(face, plane, u, v0, v1, c, span, Byte.toUnsignedInt(c.lights[span * 6 + face]));
    }

    private void emit(int face, int plane, int u, int v0, int v1, DhGroundObjectCoarseColumn c, int span, int light) {
        int rgb = DhGroundObjectMaterials.color(materials, c.materials[span], face, c.colors[span], c.tints[span]);
        batch.face(face, plane, u, v0, v1, rgb, c.kinds[span], light, 15);
    }
}
