package com.yourname.radaraddon.campaign.road;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

/**
 * RD-4 (user 11-02: "read the data and run it virtually; if it does not get through change the route; only when it gets through
 * build it for good, and then it must not change"): before an edge is built, every section of it is generated against the real
 * ground with the very code the builder runs ({@link RoadSection#ops}, all planned roads' hard mask included). An edge whose
 * sections all pass is verified and may be built; one that meets a kept block fails with nothing built, and is planned again round
 * it ({@code keepX/keepZ}). Edges already started are the player's road now and are never verified, retired or changed again.
 * One section per {@link #step}; the caller makes the footprint's chunks readable (game: short chunk leases) when it answers WAIT.
 */
public final class RoadVerifier {
    public static final int IDLE = 0, WAIT = 1, PASS = 2, VERIFIED = 3, BLOCKED = 4;

    private final RoadParams p;
    private final long salt;
    private RoadGraph g;
    private final Map<Integer, RoadLine> lines = new HashMap<>();
    /** Verified / failed edges by id and shape: an edge planned again under the same id is a new edge. */
    private final Set<Long> verified = new HashSet<>(), failed = new HashSet<>();
    /** Shape keys by edge object (the builder asks for every section it looks at; long edges are not hashed again each time). */
    private final Map<RoadEdge, Long> keys = new java.util.IdentityHashMap<>();
    private RoadEdge edge;
    private int section;
    /** The kept block that stopped the last failed edge, and why (the probe's words when it has them). */
    public int keepX, keepZ;
    public String why = "";

    public RoadVerifier(RoadParams p, long salt) {
        this.p = p;
        this.salt = salt;
    }

    /** A new plan: verdicts on edges it kept unchanged stand, the rest are dropped. */
    public void reset(RoadGraph graph) {
        g = graph;
        lines.clear();
        keys.clear();
        edge = null;
        section = 0;
        Set<Long> now = new HashSet<>();
        if (graph != null) for (RoadEdge e : graph.edges) if (e.usable()) now.add(key(e));
        verified.retainAll(now);
        failed.clear();
    }

    /** Has a finished (or blocked) section: blocks of it may stand in the world. Never retired, re-planned or verified again. */
    public static boolean started(RoadEdge e) {
        for (long w : e.done) if (w != 0) return true;
        return e.blockedSections > 0 || e.state == RoadEdge.BUILT;
    }

    /** May the builder work on this edge. */
    public static boolean sameRoute(RoadEdge a,RoadEdge b){
        return a.a==b.a && a.b==b.b && a.arcProfile==b.arcProfile
            && java.util.Arrays.equals(a.px,b.px) && java.util.Arrays.equals(a.pz,b.pz)
            && java.util.Arrays.equals(a.py,b.py) && java.util.Arrays.equals(a.kind,b.kind);
    }

    private int preferred=-1;
    /** Return true if the caller should release the previous footprint's leases. */
    public boolean prefer(int id, IntPredicate settled) {
        preferred = id;
        if (id < 0 || edge == null || edge.id == id || g == null) return false;
        RoadEdge next = g.edge(id);
        if (next == null || !next.usable() || next.px.length == 0 || allowed(next)
                || failed.contains(key(next)) || !settled.test(next.a) || !settled.test(next.b)) return false;
        edge = next;
        section = 0;
        return true;
    }

    public boolean allowed(RoadEdge e) {
        return started(e) || verified.contains(key(e));
    }

    public boolean verified(RoadEdge e) {
        return verified.contains(key(e));
    }

    /** Ids of the edges that failed since the last plan (none of them started). */
    public Set<Integer> failedIds() {
        Set<Integer> out = new HashSet<>();
        if (g != null) for (RoadEdge e : g.edges) if (e.usable() && failed.contains(key(e)) && !started(e)) out.add(e.id);
        return out;
    }

    public int verifiedCount() {
        return verified.size();
    }

    /** The edge in progress (null between edges). */
    public RoadEdge current() {
        return edge;
    }

    public int section() {
        return section;
    }

    /** {minX, minZ, maxX, maxZ} of the columns the current section may touch (its chunks must be readable), or null. */
    public int[] footprint() {
        if (edge == null) return null;
        RoadLine line = line(edge);
        int from = section * RoadSection.SECTION, to = Math.min(line.n, from + RoadSection.SECTION), r = reach(p);
        if (from >= to) return null;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int i = from; i < to; i++) { minX = Math.min(minX, line.x[i] - r); maxX = Math.max(maxX, line.x[i] + r); minZ = Math.min(minZ, line.z[i] - r); maxZ = Math.max(maxZ, line.z[i] + r); }
        return new int[]{minX, minZ, maxX, maxZ};
    }

    /** Footprint half-width a section can touch (verge, shelf + batter, felled trees, portal headwall, + 1 for missed-column fill). */
    public static int reach(RoadParams p) {
        return p.halfWidth + 4 + Math.max(p.verge + Math.max(p.cutWiden + p.batterCols(), p.treeReach), p.treeReach + 1);
    }

    /**
     * One step. {@code settled}: both ends of an edge must stand where they will stay (a node laid out on the ground) before its road
     * is fixed. {@code near}: {x, z} of players; the nearest candidate goes first. Returns IDLE (nothing to verify), WAIT (make
     * {@link #footprint()} readable and call again), PASS (a section passed), VERIFIED (the edge's last section passed), BLOCKED (the
     * edge failed at {@link #keepX}/{@link #keepZ}).
     */
    public int step(IntPredicate settled, int[][] near, RoadGroundProbe ground) {
        if (g == null) return IDLE;
        if (edge != null && (g.edge(edge.id) != edge || !edge.usable() || started(edge))) edge = null;  // re-planned or begun meanwhile
        if (edge == null) {
            edge = pick(settled, near);
            section = 0;
            if (edge == null) return IDLE;
        }
        RoadLine line = line(edge);
        int sections = line.sections(RoadSection.SECTION);
        if (section >= sections) return finish();
        int[] f = footprint();
        if (f != null)
            for (int x = f[0]; x <= f[2] + 15; x += 16) for (int z = f[1]; z <= f[3] + 15; z += 16)
                if (!ground.loaded(Math.min(x, f[2]), Math.min(z, f[3]))) return WAIT;
        int[] keep = {Integer.MIN_VALUE, 0};
        RoadGroundProbe watched = new RoadGroundProbe() {
            @Override public int floor(int x, int z) { return ground.floor(x, z); }
            @Override public int classify(int x, int y, int z) { int c = ground.classify(x, y, z); if (c == KEEP) { keep[0] = x; keep[1] = z; } return c; }
            @Override public boolean tree(int x, int y, int z) { return ground.tree(x, y, z); }
            @Override public boolean falls(int x, int y, int z) { return ground.falls(x, y, z); }
            @Override public boolean loaded(int x, int z) { return ground.loaded(x, z); }
            @Override public boolean road(int x, int z) { return ground.road(x, z); }
            @Override public int minY() { return ground.minY(); }
            @Override public int maxY() { return ground.maxY(); }
        };
        boolean ok = p.mut(RoadParams.MUT_BUILD_UNVERIFIED) || RoadSection.ops(line, section, p, RoadGroundProbe.forEdge(watched, g, edge.id, p), edge.id * 977L + salt, (x, y, z, kind, lateral) -> { });
        if (!ok) {
            int i = Math.min(line.n - 1, section * RoadSection.SECTION);
            keepX = keep[0] == Integer.MIN_VALUE ? line.x[i] : keep[0];
            keepZ = keep[0] == Integer.MIN_VALUE ? line.z[i] : keep[1];
            why = "edge " + edge.id + " section " + section + "/" + sections + " kept block near " + keepX + "," + keepZ;
            failed.add(key(edge));
            edge = null;
            return BLOCKED;
        }
        section++;
        return section >= sections ? finish() : PASS;
    }

    private int finish() {
        verified.add(key(edge));
        edge = null;
        return VERIFIED;
    }

    private RoadEdge pick(IntPredicate settled, int[][] near) {
        RoadEdge best = null;
        double bestD = Double.MAX_VALUE;
        for (RoadEdge e : g.edges) {
            if (!e.usable() || started(e) || e.px.length == 0) continue;
            long k = key(e);
            if (verified.contains(k) || failed.contains(k) || !settled.test(e.a) || !settled.test(e.b)) continue;
            if(e.id==preferred)return e;
            double d = Double.MAX_VALUE / 2;
            if (near != null) for (int[] q : near) for (int i = 0; i < e.px.length; i += 8) d = Math.min(d, Math.hypot(e.px[i] - q[0], e.pz[i] - q[1]));
            if (best == null || d < bestD || (d == bestD && e.id < best.id)) { best = e; bestD = d; }
        }
        return best;
    }

    /**
     * A copy of {@code g} to plan again from: the given edges (null: every edge) retire so their pairs are routed anew, but only
     * those not started; a started edge stays exactly as it is (the road the player sees does not change). Returns how many retired.
     */
    public static int retireUnstarted(RoadGraph g, Set<Integer> ids, RoadParams p) {
        int n = 0;
        for (RoadEdge e : g.edges) {
            if (!e.usable() || (ids != null && !ids.contains(e.id))) continue;
            if (started(e) && !p.mut(RoadParams.MUT_RETIRE_STARTED)) continue;
            e.state = RoadEdge.RETIRED;
            n++;
        }
        return n;
    }

    private RoadLine line(RoadEdge e) {
        return lines.computeIfAbsent(e.id, k -> RoadCenterline.build(e, p));
    }

    private long key(RoadEdge e) {
        return keys.computeIfAbsent(e, RoadVerifier::shape);
    }

    static long shape(RoadEdge e) {
        int h = java.util.Arrays.hashCode(e.px) * 31 + java.util.Arrays.hashCode(e.pz) * 17 + java.util.Arrays.hashCode(e.py);
        return ((long) e.id << 32) | (h & 0xffffffffL);
    }
}
