package com.yourname.radaraddon.campaign.road;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One planning job for a zone: incremental topology (edges whose two vertices are unchanged are kept; edges to vanished or
 * moved vertices are retired, never torn up here), MST + loops for the rest, A* per new edge with reuse of the roads already
 * planned, profile and kinds, bridge-span check with re-routing and the ferry fallback. {@link #step(long)} runs for about
 * the given nanoseconds and returns true when the job is complete; it can run on a worker thread (the terrain it is given must
 * be usable there) or in time slices on the server thread. Pure: no Minecraft types.
 */
public final class RoadPlanner {
    private static final int INIT = 0, ROUTE = 1, DONE = 2;
    private final List<RoadVertex> vertices;
    private final RoadGraph previous;
    private final RoadHeights heights;
    private final RoadParams p;
    private final RoadGraph result = new RoadGraph();
    private final long started = System.nanoTime();
    private int phase = INIT, pairIndex, tries, totalExpansions;
    private List<int[]> pairs = new ArrayList<>();
    /** Pairs [0, mstPairs) are tree edges (always routed); the rest close loops and may be dropped when already served. */
    private int mstPairs;
    private RoadMask reuse, reuseCoarse;
    private RoadRouter router;
    private Set<Long> forbidden = new HashSet<>();
    private final StringBuilder log = new StringBuilder();

    public RoadPlanner(List<RoadVertex> vertices, RoadGraph previous, RoadTerrain terrain, RoadParams p) {
        this.vertices = new ArrayList<>(vertices);
        this.previous = previous;
        this.heights = new RoadHeights(terrain, p.cell);
        this.p = p;
    }

    public boolean step(long nanos) {
        long until = System.nanoTime() + nanos;
        while (!done()) {
            if (Thread.currentThread().isInterrupted()) { phase = DONE; finish(); return true; }
            switch (phase) {
                case INIT -> init();
                case ROUTE -> routeSlice(until);
                default -> {}
            }
            if (System.nanoTime() >= until) break;
        }
        return done();
    }

    public boolean done() {
        return phase == DONE;
    }

    public RoadGraph result() {
        return result;
    }

    public String log() {
        return log.toString();
    }

    public int pairsTotal() {
        return pairs.size();
    }

    public int pairsDone() {
        return pairIndex;
    }

    private void init() {
        result.vertices.addAll(vertices);
        result.signature = RoadGraph.signature(vertices);
        Map<Long, Integer> indexByKey = new HashMap<>();
        for (int i = 0; i < vertices.size(); i++) indexByKey.put(vertices.get(i).key(), i);
        Set<Integer> kept = new HashSet<>();
        if (previous != null) {
            result.nextEdge = Math.max(1, previous.nextEdge);
            Map<Integer, RoadVertex> oldById = new HashMap<>();
            for (RoadVertex v : previous.vertices) oldById.put(v.id, v);
            for (RoadEdge old : previous.edges) {
                RoadVertex va = oldById.get(old.a), vb = oldById.get(old.b);
                Integer ia = va == null ? null : indexByKey.get(va.key()), ib = vb == null ? null : indexByKey.get(vb.key());
                boolean same = ia != null && ib != null && !p.mut(RoadParams.MUT_NO_INCREMENTAL);
                if (old.state == RoadEdge.RETIRED) { if (old.done.length > 0) result.edges.add(old.copyMeta()); continue; } // kept for undo
                if (same && old.usable()) {
                    result.edges.add(old.copyMeta());
                    if (old.state != RoadEdge.FERRY) kept.add(Math.min(ia, ib) * 4096 + Math.max(ia, ib));
                } else if (progress(old) > 0 || old.state == RoadEdge.BUILT) {
                    RoadEdge r = old.copyMeta();
                    r.state = RoadEdge.RETIRED;
                    result.edges.add(r);
                    log.append("retire ").append(old).append('\n');
                }
            }
        }
        int[] treeCount = new int[1];
        pairs = RoadTopology.plan(vertices, kept, p, treeCount);
        mstPairs = treeCount[0];
        reuse = result.cellMask(p.cell);
        reuseCoarse = result.cellMask(p.cell * COARSE);
        phase = pairs.isEmpty() ? DONE : ROUTE;
        if (phase == DONE) finish();
    }

    public static int progress(RoadEdge e) {
        int n = 0;
        for (long w : e.done) n += Long.bitCount(w);
        return n + e.blockedSections;
    }

    /** Coarse cells are COARSE× the fine cell: the coarse pass finds a corridor on few probes, the fine pass refines inside it. */
    static final int COARSE = 4, CORRIDOR = 2;
    private RoadRouter coarse;
    private RoadHeights coarseHeights;
    private RoadMask corridor;

    private void routeSlice(long until) {
        if (pairIndex >= pairs.size()) { phase = DONE; finish(); return; }
        int[] pr = pairs.get(pairIndex);
        RoadVertex a = vertices.get(pr[0]), b = vertices.get(pr[1]);
        if (coarseHeights == null) coarseHeights = new RoadHeights(heights.terrain(), p.cell * COARSE);
        while (System.nanoTime() < until) {
            // stage 1: coarse corridor
            if (router == null && corridor == null && coarse == null && true) {
                Set<Long> coarseForbidden = new HashSet<>();
                for (long k : forbidden) coarseForbidden.add(RoadHeights.key(Math.floorDiv((int) (k >> 32), COARSE), Math.floorDiv((int) k, COARSE)));
                coarse = new RoadRouter(coarseHeights, p, reuseCoarse, coarseForbidden, coarseHeights.cellOf(a.x), coarseHeights.cellOf(a.z), coarseHeights.cellOf(b.x), coarseHeights.cellOf(b.z)).avoid(avoid(a, b));
            }
            if (coarse != null) {
                if (!coarse.step(256)) continue;
                totalExpansions += coarse.expansions();
                if (coarse.found()) {
                    corridor = new RoadMask();
                    for (int[] c : coarse.path()) for (int dx = -CORRIDOR; dx <= CORRIDOR; dx++) for (int dz = -CORRIDOR; dz <= CORRIDOR; dz++) corridor.set(c[0] + dx, c[1] + dz);
                } else log.append("coarse miss ").append(a).append('-').append(b).append('\n');
                coarse = null;
            }
            if (router == null) {
                router = new RoadRouter(heights, p, reuse, forbidden, heights.cellOf(a.x), heights.cellOf(a.z), heights.cellOf(b.x), heights.cellOf(b.z)).avoid(avoid(a, b));
                if (corridor != null && tries < p.rerouteTries) router.corridor(corridor, COARSE); // the last re-route searches the whole grid
            }
            if (!router.step(256)) continue;
            totalExpansions += router.expansions();
            if (!router.found() && corridor != null) { // the corridor was too tight (forbidden cells, cliffs the coarse grid missed): search freely
                log.append("corridor miss ").append(a).append('-').append(b).append('\n');
                corridor = null;
                router = new RoadRouter(heights, p, reuse, forbidden, heights.cellOf(a.x), heights.cellOf(a.z), heights.cellOf(b.x), heights.cellOf(b.z)).avoid(avoid(a, b));
                continue;
            }
            RoadEdge e = new RoadEdge();
            e.id = result.nextEdge++;
            e.a = a.id; e.b = b.id; e.straight = a.dist(b); e.expansions = router.expansions();
            if (!router.found()) {
                e.state = RoadEdge.UNROUTABLE;
                log.append("unroutable ").append(a).append('-').append(b).append(" after ").append(router.expansions()).append('\n');
                result.edges.add(e);
                next();
                return;
            }
            List<int[]> cells = router.path();
            // a loop-closing pair whose route mostly rides roads that already exist adds nothing: not built
            if (pairIndex >= mstPairs && !p.mut(RoadParams.MUT_NO_REUSE)) {
                int onRoad = 0, total = 0;
                for (int[] c : RoadRouter.touched(cells)) { total++; if (reuse.test(c[0], c[1])) onRoad++; }
                if (total > 0 && onRoad > total * p.servedShare) {
                    result.nextEdge--;
                    log.append("served ").append(a).append('-').append(b).append(' ').append(onRoad).append('/').append(total).append('\n');
                    next();
                    return;
                }
            }
            densify(e, cells, a, b);
            // bridge spans over water: re-route round a crossing longer than the limit, else leave it unbuilt (ferry)
            int[] span = longestWaterSpan(e);
            if (span[0] > p.bridgeMaxSpan && !p.mut(RoadParams.MUT_NO_BRIDGE_LIMIT)) {
                if (tries < p.rerouteTries) {
                    for (int i = span[1]; i <= span[2]; i++) forbidden.add(RoadHeights.key(heights.cellOf(e.px[i]), heights.cellOf(e.pz[i])));
                    tries++;
                    result.nextEdge--;
                    router = null;
                    corridor = null;
                    log.append("reroute ").append(a).append('-').append(b).append(" span ").append(span[0]).append('\n');
                    continue;
                }
                e.kind = new byte[e.px.length];
                for (int i = span[1]; i <= span[2]; i++) e.kind[i] = RoadKind.GAP;
                e.state = RoadEdge.FERRY;
                log.append("ferry ").append(a).append('-').append(b).append(" span ").append(span[0]).append('\n');
            } else e.state = RoadEdge.PLANNED;
            RoadProfile.design(e, heights, p);
            result.edges.add(e);
            for (int[] c : RoadRouter.touched(cells)) { reuse.set(c[0], c[1]); reuseCoarse.set(Math.floorDiv(c[0], COARSE), Math.floorDiv(c[1], COARSE)); }
            next();
            return;
        }
    }

    /** Aprons of every vertex but the two ends, as (x, z, radius) discs the router keeps out of. */
    private double[][] avoid(RoadVertex a, RoadVertex b) {
        List<double[]> out = new ArrayList<>();
        for (RoadVertex v : vertices) if (v != a && v != b) out.add(new double[]{v.x, v.z, p.apron + p.halfWidth + 3});
        return out.toArray(new double[0][]);
    }

    /** Cell path → waypoints at most FINE blocks apart (so the profile sees creeks and ridges narrower than a cell), ends on the vertices. */
    static final int FINE = 4;

    private void densify(RoadEdge e, List<int[]> cells, RoadVertex a, RoadVertex b) {
        int n = cells.size();
        int[] cx = new int[n], cz = new int[n];
        for (int i = 0; i < n; i++) { cx[i] = heights.centre(cells.get(i)[0]); cz[i] = heights.centre(cells.get(i)[1]); }
        cx[0] = a.x; cz[0] = a.z; cx[n - 1] = b.x; cz[n - 1] = b.z;
        List<int[]> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (i > 0) {
                double d = Math.hypot(cx[i] - cx[i - 1], cz[i] - cz[i - 1]);
                int sub = (int) Math.ceil(d / FINE);
                for (int s = 1; s < sub; s++) pts.add(new int[]{(int) Math.round(cx[i - 1] + (cx[i] - cx[i - 1]) * s / (double) sub), (int) Math.round(cz[i - 1] + (cz[i] - cz[i - 1]) * s / (double) sub)});
            }
            pts.add(new int[]{cx[i], cz[i]});
        }
        e.px = new int[pts.size()]; e.pz = new int[pts.size()];
        for (int i = 0; i < pts.size(); i++) { e.px[i] = pts.get(i)[0]; e.pz[i] = pts.get(i)[1]; }
    }

    private void next() {
        pairIndex++;
        tries = 0;
        router = null;
        coarse = null;
        corridor = null;
        forbidden = new HashSet<>();
        if (pairIndex >= pairs.size()) { phase = DONE; finish(); }
    }

    /** {length in blocks, first index, last index} of the longest run of deep-water waypoints. */
    int[] longestWaterSpan(RoadEdge e) {
        int best = 0, bs = -1, be = -1, runStart = -1;
        double run = 0;
        for (int i = 0; i <= e.px.length; i++) {
            boolean deep = i < e.px.length && heights.fine(e.px[i], e.pz[i])[1] - heights.fine(e.px[i], e.pz[i])[0] > p.shallowFill;
            if (deep) { if (runStart < 0) { runStart = i; run = 0; } else run += Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]); }
            else if (runStart >= 0) { int len = (int) Math.round(run) + p.cell; if (len > best) { best = len; bs = runStart; be = i - 1; } runStart = -1; }
        }
        return new int[]{best, bs, be};
    }

    private void finish() {
        result.planNanos = System.nanoTime() - started;
        result.planExpansions = totalExpansions;
        result.planProbes = heights.probes();
        result.invalidate();
    }

    public RoadHeights heights() {
        return heights;
    }
}
