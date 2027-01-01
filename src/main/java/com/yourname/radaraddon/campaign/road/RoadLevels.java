package com.yourname.radaraddon.campaign.road;

import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * RD-8 (user 11-03 "把路口两条路高度不同的台阶也做了"): one edge's columns as its own sections lay them ({@link RoadSection#columns},
 * lowest lateral, ties to the lower section: the answer {@link RoadSection#owners} gives inside the road), so another road can
 * tell at a junction which of the two lays a column, at what height, and whether that section is built yet. One packed long per
 * column ({@link #pack}), 256 per 16x16 chunk, only columns within the road footprint of the road. Filled lazily: a chunk is completed (every
 * section whose footprint can reach it merged) the first time it is asked for, and only junctions ask (callers test the edge's
 * hard mask first), so memory stays with the junctions. Cached per edge in {@link RoadGraph} until invalidate().
 * Top-level (project rule: a data type the server tick path uses is a top-level class).
 */
final class RoadLevels {
    private final RoadLine line;
    private final RoadParams p;
    private final int[] box;          // per section: minX, minZ, maxX, maxZ of its built samples (minX MAX_VALUE: none)
    private final boolean[] merged;
    private final Set<Long> complete = new HashSet<>();
    private final Map<Long, long[]> chunks = new HashMap<>();
    private final int reach, keep;

    RoadLevels(RoadEdge e, RoadParams p) {
        this.p = p;
        line = RoadCenterline.build(e, p);
        int sections = line.sections(RoadSection.SECTION);
        box = new int[sections * 4];
        merged = new boolean[sections];
        for (int t = 0; t < sections; t++) {
            int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
            for (int i = t * RoadSection.SECTION, end = Math.min(line.n, i + RoadSection.SECTION); i < end; i++) {
                if (!RoadKind.built(line.kind[i])) continue;
                x0 = Math.min(x0, line.x[i]); x1 = Math.max(x1, line.x[i]); z0 = Math.min(z0, line.z[i]); z1 = Math.max(z1, line.z[i]);
            }
            box[t * 4] = x0; box[t * 4 + 1] = z0; box[t * 4 + 2] = x1; box[t * 4 + 3] = z1;
        }
        reach = RoadSection.columnReach(p);
        keep = Math.max(p.v9Bridges ? TrunkBridgeSpan.ROAD_EDGE : 6, p.halfWidth + p.shoulders());
    }

    /** The column's packed entry (y, lateral, kind, laying section), 0 when no section of the edge lays it within the road footprint. */
    long get(int x, int z) {
        long k = RoadMask.chunkKey(x, z);
        if (!complete.contains(k)) fill(k, x >> 4, z >> 4);
        long[] a = chunks.get(k);
        return a == null ? 0 : a[((x & 15) << 4) | (z & 15)];
    }

    private void fill(long k, int cx, int cz) {
        int x0 = cx << 4, z0 = cz << 4, x1 = x0 + 15, z1 = z0 + 15;
        for (int t = 0; t < merged.length; t++) {
            if (merged[t] || box[t * 4] == Integer.MAX_VALUE) continue;
            if (box[t * 4] - reach > x1 || box[t * 4 + 2] + reach < x0 || box[t * 4 + 1] - reach > z1 || box[t * 4 + 3] + reach < z0) continue;
            merge(t);
        }
        complete.add(k);
    }

    private void merge(int t) {
        merged[t] = true;
        for (int[] c : RoadSection.columns(line, t, p).values()) {
            if (c[0] > keep) continue;   // never hard, and never lower than a column that is
            long ck = RoadMask.chunkKey(c[4], c[5]);
            long[] a = chunks.computeIfAbsent(ck, q -> new long[256]);
            int i = ((c[4] & 15) << 4) | (c[5] & 15);
            long o = a[i];
            if (o == 0 || c[0] < lateral(o) || (c[0] == lateral(o) && t < section(o))) a[i] = pack(c[1], c[0], (byte) c[2], t);
        }
    }

    // ---- packed column: bits 0-15 y + 32768, 16-23 lateral, 24-30 waypoint kind, 31 built (in a probe's answer), 32-63 section
    // (stored) or edge id (a probe's answer, RoadGroundProbe#others)

    static long pack(int y, int lateral, byte kind, int section) {
        return ((long) section << 32) | ((kind & 0x7fL) << 24) | ((lateral & 0xffL) << 16) | ((y + 32768) & 0xffffL);
    }

    /** A stored entry as another edge's answer: the edge id in place of the section, and whether that section is built. */
    static long answer(long stored, int edge, boolean built) {
        return ((long) edge << 32) | (built ? 1L << 31 : 0) | (stored & 0x7fffffffL);
    }

    static int y(long c) { return (int) (c & 0xffff) - 32768; }

    static int lateral(long c) { return (int) (c >>> 16) & 0xff; }

    static byte kind(long c) { return (byte) ((c >>> 24) & 0x7f); }

    static boolean built(long c) { return (c & (1L << 31)) != 0; }

    static int section(long c) { return (int) (c >>> 32); }

    static int edge(long c) { return (int) (c >>> 32); }

    static int deckEdge(byte kind, RoadParams p) {
        return p.v9Bridges ? TrunkBridgeSpan.ROAD_EDGE : kind == RoadKind.STRAIT ? 6 : 5;
    }

    /** Pavement and shoulders of a ground road; deck and rail columns of a bridge (where its sections lay the road body). */
    static boolean hard(long c, RoadParams p) {
        return lateral(c) <= (RoadKind.elevated(kind(c)) ? deckEdge(kind(c), p) : p.halfWidth + p.shoulders());
    }

    static boolean drivable(long c, RoadParams p) {
        return lateral(c) <= (RoadKind.elevated(kind(c)) ? deckEdge(kind(c), p) - 1 : p.halfWidth);
    }

    /** Which road lays a column several roads' hard widths cover: a drivable column before a shoulder or rail column, then the
     *  lower lateral, then the lower edge id. The lower rank wins. */
    static long rank(boolean drivable, int lateral, int edge) {
        return (drivable ? 0L : 1L << 48) | ((long) lateral << 32) | (edge & 0xffffffffL);
    }

    static long rank(long answer, RoadParams p) {
        return rank(drivable(answer, p), lateral(answer), edge(answer));
    }

    /** Section {@code s} of {@code e} is done (built, or stopped as blocked: the builder marks both). */
    static boolean done(RoadEdge e, int s) {
        return s >= 0 && s >> 6 < e.done.length && (e.done[s >> 6] & (1L << (s & 63))) != 0;
    }
}
