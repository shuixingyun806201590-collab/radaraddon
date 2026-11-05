package com.yourname.radaraddon.campaign.road;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * RD-9 (user 11-03 "把已建好的路接缝补半砖也做了"): the seam where two roads meet is laid again once both are there. A road built
 * before the other road at its junction existed (planned later, or built under the RD-7 rules) never placed the step slabs across
 * that seam, and a junction column it laid may stand at its own height where the other road holds it. Two triggers, one rule:
 * <ul>
 *   <li>a section built for the first time queues the sections of other roads that are done and lie round it ({@link #partners});</li>
 *   <li>an existing world queues every done section near a junction once ({@link #junctions}).</li>
 * </ul>
 * A queued section is laid again with its ops limited to the seam band ({@link #band}: columns on or beside another road's hard
 * width): the rest of the road, built long ago and maybe used since, is not touched. Top-level (project rule: data types of the server
 * tick path are top-level classes).
 */
public final class RoadSeams {
    private RoadSeams() {}

    /**
     * Column (x, z) lies on the hard width of another road, or next to it (4-neighbours): the seam band. The other roads' hard masks
     * ({@link RoadGroundProbe#otherHard}, a superset of the columns they lay hard) as the RD-7 rule used them to leave out a slab: every
     * column that rule passed over is laid again.
     */
    public static boolean band(RoadGroundProbe probe, int x, int z) {
        return probe.otherHard(x, z) || probe.otherHard(x + 1, z) || probe.otherHard(x - 1, z) || probe.otherHard(x, z + 1) || probe.otherHard(x, z - 1);
    }

    /** {@link RoadSection#ops} limited to the seam band; false when the section meets a kept block (as RoadSection.ops). */
    public static boolean ops(RoadLine line, int section, RoadParams p, RoadGroundProbe probe, long seed, RoadOps sink) {
        Map<Long, Boolean> in = new HashMap<>();
        return RoadSection.ops(line, section, p, probe, seed, (x, y, z, kind, lateral) -> {
            if (in.computeIfAbsent(((long) x << 32) ^ (z & 0xffffffffL), k -> band(probe, x, z))) sink.op(x, y, z, kind, lateral);
        });
    }

    /** Box {minX, minZ, maxX, maxZ} of a section's built samples grown by {@code grow}; null when it has none. */
    static int[] box(RoadLine line, int section, int grow) {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int i = section * RoadSection.SECTION, end = Math.min(line.n, i + RoadSection.SECTION); i < end; i++) {
            if (!RoadKind.built(line.kind[i])) continue;
            x0 = Math.min(x0, line.x[i]); z0 = Math.min(z0, line.z[i]); x1 = Math.max(x1, line.x[i]); z1 = Math.max(z1, line.z[i]);
        }
        return x0 == Integer.MAX_VALUE ? null : new int[]{x0 - grow, z0 - grow, x1 + grow, z1 + grow};
    }

    static boolean meets(int[] a, int[] b) {
        return a != null && b != null && a[0] <= b[2] && b[0] <= a[2] && a[1] <= b[3] && b[1] <= a[3];
    }

    /** How far a section's hard columns (bridge rails included) reach past its centerline samples, plus the band's neighbour. */
    static int reach(RoadParams p) {
        return Math.max(p.halfWidth + 3, p.halfWidth + p.shoulders()) + 2;
    }

    /**
     * The sections of other usable roads, done already, whose hard width may meet section {@code section} of edge {@code edgeId}
     * (boxes of the built samples, each grown by the hard reach, overlap): edge id << 32 | section. Only edges with hard columns in
     * the chunks of the box are looked at ({@link RoadGraph#hardChunks}).
     */
    public static List<Long> partners(RoadGraph g, RoadParams p, int edgeId, int section, IntFunction<RoadLine> lines) {
        List<Long> out = new ArrayList<>();
        RoadEdge self = g.edge(edgeId);
        if (self == null) return out;
        int r = reach(p);
        int[] b = box(lines.apply(edgeId), section, r);
        if (b == null) return out;
        Map<Long, RoadEdge[]> chunks = g.hardChunks(p);
        java.util.Set<Integer> near = new java.util.TreeSet<>();
        for (int cx = b[0] >> 4; cx <= b[2] >> 4; cx++)
            for (int cz = b[1] >> 4; cz <= b[3] >> 4; cz++) {
                RoadEdge[] es = chunks.get(RoadMask.chunkKey(cx << 4, cz << 4));
                if (es != null) for (RoadEdge e : es) if (e.id != edgeId && e.usable()) near.add(e.id);
            }
        for (int id : near) {
            RoadEdge e = g.edge(id);
            RoadLine l = lines.apply(id);
            for (int s = 0; s < l.sections(RoadSection.SECTION); s++)
                if (RoadLevels.done(e, s) && meets(b, box(l, s, r))) out.add(((long) id << 32) | s);
        }
        return out;
    }

    /**
     * Every done section of a usable road whose hard width may meet another road's (an existing world's one-time pass): sections
     * whose grown box overlaps a chunk where the hard widths of two or more roads lie, and the box of a section of another road.
     */
    public static List<Long> junctions(RoadGraph g, RoadParams p, IntFunction<RoadLine> lines) {
        List<Long> out = new ArrayList<>();
        int r = reach(p);
        Map<Long, RoadEdge[]> chunks = g.hardChunks(p);
        Map<Integer, List<int[]>> boxes = new HashMap<>();   // edge -> its sections' grown boxes (null where none)
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine l = lines.apply(e.id);
            List<int[]> bs = new ArrayList<>();
            for (int s = 0; s < l.sections(RoadSection.SECTION); s++) bs.add(box(l, s, r));
            boxes.put(e.id, bs);
        }
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            List<int[]> bs = boxes.get(e.id);
            for (int s = 0; s < bs.size(); s++) {
                int[] b = bs.get(s);
                if (b == null || !RoadLevels.done(e, s)) continue;
                java.util.Set<Integer> near = new java.util.TreeSet<>();
                for (int cx = b[0] >> 4; cx <= b[2] >> 4; cx++)
                    for (int cz = b[1] >> 4; cz <= b[3] >> 4; cz++) {
                        RoadEdge[] es = chunks.get(RoadMask.chunkKey(cx << 4, cz << 4));
                        if (es != null) for (RoadEdge o : es) if (o.id != e.id && o.usable()) near.add(o.id);
                    }
                boolean hit = false;
                for (int id : near) {
                    for (int[] ob : boxes.get(id)) if (meets(b, ob)) { hit = true; break; }
                    if (hit) break;
                }
                if (hit) out.add(((long) e.id << 32) | s);
            }
        }
        return out;
    }
}
