package com.yourname.radaraddon.dhground.client;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Bounded greedy rectangles shared by both physical resolutions. A key includes all material and light attributes. */
final class DhGroundObjectFaceBatch {
    private final int width, step;
    private final BooleanSupplier cancelled;
    private final Map<DhGroundObjectFaceKey, Cells> faces = new HashMap<>();
    // Consecutive terrain columns tend to contribute the same floor and roof planes.
    private DhGroundObjectFaceKey lookup = new DhGroundObjectFaceKey();
    private final Cells[] lastBits = new Cells[6];
    // One side plane spans at most 64 columns. Sparse roof materials and AO
    // often occupy just one machine word even near the far edge of a page.
    // Allocate a full grid only when a second word is actually touched.
    private static final class Cells {
        private final DhGroundObjectFaceKey key;
        private int base;
        private long word;
        private BitSet grid;

        Cells(DhGroundObjectFaceKey key) {
            key.freeze();
            this.key = key;
        }

        void set(int index) {
            if (grid != null) {
                grid.set(index);
                return;
            }
            int offset = index & ~63;
            if (word == 0) base = offset;
            if (offset == base) {
                word |= 1L << (index & 63);
                return;
            }
            grid = new BitSet(Math.max(base, offset) + 64);
            drain(grid);
            grid.set(index);
        }

        void drain(BitSet out) {
            for (long mask = word; mask != 0; mask &= mask - 1)
                out.set(base + Long.numberOfTrailingZeros(mask));
            word = 0;
        }
    }

    private int raw;
    DhGroundObjectFaceBatch(int width, int step, BooleanSupplier cancelled) { this.width = width; this.step = step; this.cancelled = cancelled; }
    void face(int axis, int plane, int u, int v0, int v1, int rgb, int kind, int light, int ao) {
        if (++raw > DhGroundObjectGeometry.MAX_RAW_FACES * (step > 1 ? 2 : 1)) throw new IllegalArgumentException("Object surface face budget");
        boolean horizontal = axis == 2 || axis == 3;
        int index = horizontal ? u * width + v0 : u;
        int bottom = horizontal ? 0 : v0, top = horizontal ? 0 : v1;
        lookup.set(axis, plane, bottom, top, rgb, kind, light, ao);
        Cells bits = lastBits[axis];
        if (bits != null && lookup.equals(bits.key)) {
            bits.set(index);
            return;
        }
        bits = faces.get(lookup);
        if (bits == null) {
            if (faces.size() == DhGroundObjectGeometry.MAX_FACE_KEYS * (step > 1 ? 2 : 1)) throw new IllegalArgumentException("Object material face budget");
            bits = new Cells(lookup);
            faces.put(lookup, bits);
            lookup = new DhGroundObjectFaceKey();
        }
        lastBits[axis] = bits;
        bits.set(index);
    }
    void emit(DhGroundObjectFaceSink sink) {
        // Each iteration consumes all set bits. The scratch grid never escapes this batch.
        BitSet scratch = new BitSet(width * width);
        for (Map.Entry<DhGroundObjectFaceKey, Cells> entry : faces.entrySet()) {
            if (cancelled.getAsBoolean()) throw new CancellationException("Retired object mesh generation");
            DhGroundObjectFaceKey key = entry.getKey();
            Cells cells = entry.getValue();
            BitSet bits = cells.grid;
            if (bits == null) {
                bits = scratch;
                cells.drain(bits);
            }
            for (int first = bits.nextSetBit(0); first >= 0; first = bits.nextSetBit(first)) {
                if (key.axis() == 2 || key.axis() == 3) {
                    int u0 = first / width, v0 = first % width;
                    int v1 = Math.min(width, bits.nextClearBit(first) - u0 * width), u1 = u0 + 1;
                    while (u1 < width && bits.nextClearBit(u1 * width + v0) >= u1 * width + v1) u1++;
                    for (int u = u0; u < u1; u++) bits.clear(u * width + v0, u * width + v1);
                    sink.quadLit(key.axis(), key.plane(), u0 * step, v0 * step, u1 * step, v1 * step, key.rgb(), key.kind(), key.light(), key.ao());
                } else {
                    int until = bits.nextClearBit(first); bits.clear(first, until);
                    sink.quadLit(key.axis(), key.plane(), first * step, key.bottom(), until * step, key.top(), key.rgb(), key.kind(), key.light(), key.ao());
                }
            }
        }
    }
}
