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
    private static final int INIT = 0, ROUTE = 1, LINKS = 2, DONE = 3;
    private final List<RoadVertex> vertices;
    private final RoadGraph previous;
    private final RoadHeights heights;
    private final RoadParams p;
    private final RoadGraph result = new RoadGraph();
    private volatile RoadGraph firstRoad;
    private boolean previewRequested;
    private int expansionBatch = 256;

    /** Yield to the detached worker budget before a long run of expensive worldgen probes. */
    public void shortBatches() { expansionBatch = 8; }

    /** Opt in before starting the detached worker. Publish once, after the complete elevation profile. */
    public void requestFirstRoad() { previewRequested = true; }
    public RoadGraph firstRoad() { return firstRoad; }
    private final long started = System.nanoTime();
    private volatile int phase = INIT, pairIndex;
    private int tries, totalExpansions;
    private volatile List<int[]> pairs = new ArrayList<>();
    /** Pairs [0, mstPairs) are tree edges (always routed); the rest close loops and may be dropped when already served. */
    private int mstPairs;
    private RoadMask reuse, reuseCoarse;
    private RoadRouter router;
    private RoadNodeLinks nodeLinks;
    private Set<Long> forbidden = new HashSet<>();
    private final StringBuilder log = new StringBuilder();

    public RoadPlanner(List<RoadVertex> vertices, RoadGraph previous, RoadTerrain terrain, RoadParams p) {
        this.vertices = new ArrayList<>(vertices);
        this.previous = previous;
        this.heights = new RoadHeights(terrain, p.cell, new RoadHeights.Columns(), p);
        this.p = p;
    }

    /**
     * CAMP-PERF B: the server-thread fallback (CampaignRoadJob.stepMain) holds its slice to the deadline also inside a router
     * step (no new column past it, see RoadHeights.Columns#deadline). Off by default: the worker and the offline checks route
     * exactly as before, whatever the machine's speed.
     */
    private boolean holdSlice;

    public RoadPlanner holdSlice(boolean on) {
        this.holdSlice = on;
        return this;
    }

    public boolean step(long nanos) {
        long until = System.nanoTime() + nanos;
        while (!done()) {
            if (Thread.currentThread().isInterrupted()) { phase = DONE; finish(); return true; }
            switch (phase) {
                case INIT -> init();
                case ROUTE -> routeSlice(until);
                case LINKS -> linkSlice(until);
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
        Set<Integer> kept = new HashSet<>(), ferries = new HashSet<>(), seen = new HashSet<>();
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
                    int key = Math.min(ia, ib) * 4096 + Math.max(ia, ib);
                    // RD-5 (log 11-02: zone 1 went 4 -> 8 -> 12 usable edges on 4 vertices): a second unstarted edge of a pair already
                    // served is a duplicate an earlier re-plan made; it is dropped (a started one stays: it is the player's road now)
                    if (!seen.add(key) && progress(old) == 0 && old.state != RoadEdge.BUILT && !p.mut(RoadParams.MUT_FERRY_REROUTE)) { log.append("duplicate ").append(old).append(" dropped\n"); continue; }
                    result.edges.add(old.copyMeta());
                    if (old.state != RoadEdge.FERRY) kept.add(key);
                    else ferries.add(key);
                } else if (progress(old) > 0 || old.state == RoadEdge.BUILT) {
                    RoadEdge r = old.copyMeta();
                    r.state = RoadEdge.RETIRED;
                    result.edges.add(r);
                    log.append("retire ").append(old).append('\n');
                }
            }
        }
        land = new int[vertices.size()];
        for (int i = 0; i < land.length; i++) land[i] = i;
        for (int k : kept) RoadTopology.union(land, k / 4096, k % 4096);
        // RD-5: a kept ferry pair is linked for the topology (it was routed already; routing it again added a second ferry with
        // its own land stretches next to the first on every re-plan) but its two shores stay separate land
        Set<Integer> linked = new HashSet<>(kept);
        if (!p.mut(RoadParams.MUT_FERRY_REROUTE)) {
            linked.addAll(ferries);
            for (int k : ferries) separated.add(new int[]{k / 4096, k % 4096});
        }
        int[] treeCount = new int[1];
        pairs = RoadTopology.plan(vertices, linked, p, treeCount);
        mstPairs = treeCount[0];
        reuse = result.cellMask(p.cell);
        reuseCoarse = result.cellMask(p.cell * COARSE);
        for (RoadEdge e : result.edges) if (e.usable()) noteHeights(e);
        phase = pairs.isEmpty() ? LINKS : ROUTE;
    }

    public static int progress(RoadEdge e) {
        int n = 0;
        for (long w : e.done) n += Long.bitCount(w);
        return n + e.blockedSections;
    }

    /** Coarse cells are COARSE× the fine cell: the coarse pass finds a corridor on few probes, the fine pass refines inside it. */
    static final int COARSE = 4;
    private RoadRouter coarse;
    private RoadHeights coarseHeights;
    private RoadMask corridor;
    private boolean wide, ferryMode, detour;
    /**
     * RD-3 round 13b (user: "the far shore is 200 blocks away and it still will not build a bridge"): after no way round with
     * crossings of at most bridgeMaxSpan, the pair is searched once more for crossings a sea bridge can span (builtSpan) before it
     * becomes a ferry. The ferry search prices water at 2x land and so crossed 1-4 km straight over the sea, never going round by
     * land to a narrows; this search does.
     */
    private boolean seaMode;
    /** RD-3: sea bridges longer than trussMin planned in this zone so far. */
    private int trussBridges;
    private Set<Long> coarseForbidden = new HashSet<>();
    private int edgeProbes0 = -1;
    /** Vertices joined by land roads (planned or kept, not ferries) and component pairs a short-crossing search failed between. */
    private int[] land;
    private final List<int[]> separated = new ArrayList<>();
    /** Live progress for /campaign roads status (written by the planning thread, read by the server thread). */
    private volatile String stage = "init";
    private volatile double edgeProgress;


    private void routeSlice(long until) {
        if (pairIndex >= pairs.size()) { phase = LINKS; return; }
        int[] pr = pairs.get(pairIndex);
        RoadVertex a = vertices.get(pr[0]), b = vertices.get(pr[1]);
        if (coarseHeights == null) coarseHeights = heights.withCell(p.cell * COARSE);
        if (edgeProbes0 < 0) {
            edgeProbes0 = heights.probes();
            // the search for a short crossing already failed between these land components: do not flood them again
            if (!p.mut(RoadParams.MUT_FULL_GRID) && separated(pr[0], pr[1])) {
                if (pairIndex >= mstPairs) { log.append("separated ").append(a).append('-').append(b).append(", loop dropped\n"); next(); return; }
                log.append("separated ").append(a).append('-').append(b).append(", ferry route\n");
                ferryMode = true;
            }
        }
        while (System.nanoTime() < until) {
            if (!p.mut(RoadParams.MUT_FULL_GRID) && heights.probes() - edgeProbes0 > p.maxEdgeProbes) { unroutable(a, b, "probe budget " + (heights.probes() - edgeProbes0)); return; }
            // stage 1: coarse corridor
            if (router == null && corridor == null && coarse == null) {
                coarse = new RoadRouter(coarseHeights, p, reuseCoarse, coarseForbidden, coarseHeights.cellOf(a.x), coarseHeights.cellOf(a.z), coarseHeights.cellOf(b.x), coarseHeights.cellOf(b.z))
                        .avoid(avoid(a, b)).weight(pairIndex >= mstPairs ? p.loopHeuristicWeight : p.heuristicWeight);
                if (p.mut(RoadParams.MUT_FULL_GRID)) coarse.limit(p.maxExpansions);
                else {
                    // bounded by the pair's length: a search that floods a land component looking for a short crossing gives up early
                    int cells = (int) Math.ceil(a.dist(b) / (p.cell * COARSE));
                    int probes = Math.max(3000, cells * p.coarseProbesPerCell);
                    // RD-3 (screenshot: a coast the road could have followed was crossed as a ferry): the retry looks further round
                    boolean wider = detour && !seaMode; // the narrows search keeps the base budget (full-size zones: columns over their cap)
                    if (wider) probes = probes + Math.min(probes * (p.coastDetourFactor - 1), 8000); // bounded: a sea that really separates must still leave the ferry search its budget
                    coarse.limit(wider ? p.coarseMaxExpansions * p.coastDetourFactor : p.coarseMaxExpansions).probeLimit(probes).ferry(ferryMode);
                    if (!ferryMode && !p.mut(RoadParams.MUT_NO_BRIDGE_LIMIT)) coarse.spanLimit(seaMode ? p.builtSpan() : p.bridgeMaxSpan);
                }
                stage = ferryMode ? "coarse-ferry" : seaMode ? "coarse-narrows" : "coarse";
            }
            if (coarse != null) {
                boolean fin;
                try { if (holdSlice) heights.deadline(until); fin = coarse.step(expansionBatch); }
                catch (RoadHeights.OutOfTime late) { return; }
                finally { heights.deadline(Long.MAX_VALUE); }
                edgeProgress = 0.3 * coarse.progress();
                if (!fin) continue;
                totalExpansions += coarse.expansions();
                if (coarse.found()) {
                    coarsePath = coarse.path();
                    corridor = corridorOf(coarsePath, p.corridor);
                    wide = false;
                } else if (p.mut(RoadParams.MUT_FULL_GRID)) log.append("coarse miss ").append(a).append('-').append(b).append('\n');
                else if (!ferryMode && !detour && pairIndex < mstPairs && !p.mut(RoadParams.MUT_NO_SEA_BRIDGE)) {
                    // RD-3: before giving the pair up to the water, search once more with a larger budget: along the coast round a bay
                    log.append("coast detour ").append(a).append('-').append(b).append(" after ").append(coarse.expansions()).append('\n');
                    detour = true;
                    coarse = null;
                    continue;
                } else if (!ferryMode && !seaMode && pairIndex < mstPairs && p.builtSpan() > p.bridgeMaxSpan && !p.mut(RoadParams.MUT_NO_NARROWS)) {
                    log.append("no short crossing ").append(a).append('-').append(b).append(" after ").append(coarse.expansions()).append(", narrows search\n");
                    seaMode = true;
                    edgeProbes0 = heights.probes(); // its own budget, as the ferry search after it
                    coarse = null;
                    continue;
                } else if (!ferryMode) { // no way round with crossings ≤ bridgeMaxSpan (then ≤ builtSpan) within budget: route over the water, ferry gap
                    separated.add(new int[]{pr[0], pr[1]});
                    if (pairIndex >= mstPairs) { // a loop that needs a ferry adds no redundancy
                        log.append("no short crossing ").append(a).append('-').append(b).append(" after ").append(coarse.expansions()).append(", loop dropped\n");
                        coarse = null;
                        next();
                        return;
                    }
                    log.append(seaMode ? "no narrows " : "no short crossing ").append(a).append('-').append(b).append(" after ").append(coarse.expansions()).append(", ferry route\n");
                    ferryMode = true;
                    if (detour || seaMode) edgeProbes0 = heights.probes(); // RD-3: the ferry search gets its own budget after a failed coast detour / narrows search
                    seaMode = false;
                    coarse = null;
                    continue;
                } else { unroutable(a, b, "coarse miss after " + coarse.expansions()); coarse = null; return; }
                coarse = null;
            }
            if (router == null) {
                router = new RoadRouter(heights, p, reuse, forbidden, heights.cellOf(a.x), heights.cellOf(a.z), heights.cellOf(b.x), heights.cellOf(b.z)).avoid(avoid(a, b));
                // RD-1 searched the whole zone on the last re-route; RD-2 keeps every fine search inside a corridor
                if (corridor != null && !(p.mut(RoadParams.MUT_FULL_GRID) && tries >= p.rerouteTries)) router.corridor(corridor, COARSE);
                if (!p.mut(RoadParams.MUT_FULL_GRID)) {
                    router.weight(pairIndex >= mstPairs ? p.loopHeuristicWeight : p.fineHeuristicWeight).ferry(ferryMode);
                    if (!ferryMode && !p.mut(RoadParams.MUT_NO_BRIDGE_LIMIT)) router.spanLimit(seaMode ? p.builtSpan() : p.bridgeMaxSpan);
                } else router.weight(p.heuristicWeight);
                stage = (ferryMode ? "ferry-" : seaMode ? "narrows-" : "") + (wide ? "fine-wide" : tries > 0 ? "fine-reroute" + tries : "fine");
            }
            boolean fin;
            try { if (holdSlice) heights.deadline(until); fin = router.step(expansionBatch); }
            catch (RoadHeights.OutOfTime late) { return; }
            finally { heights.deadline(Long.MAX_VALUE); }
            edgeProgress = 0.3 + 0.7 * router.progress();
            if (!fin) continue;
            totalExpansions += router.expansions();
            if (!router.found() && corridor != null) { // the corridor was too tight (forbidden cells, cliffs the coarse grid missed)
                log.append("corridor miss ").append(a).append('-').append(b).append(wide ? " (wide)" : "").append('\n');
                if (p.mut(RoadParams.MUT_FULL_GRID)) { // old: search freely
                    corridor = null;
                    router = new RoadRouter(heights, p, reuse, forbidden, heights.cellOf(a.x), heights.cellOf(a.z), heights.cellOf(b.x), heights.cellOf(b.z)).avoid(avoid(a, b));
                    continue;
                }
                if (!wide && coarsePath != null) { corridor = corridorOf(coarsePath, p.corridorWide); wide = true; router = null; continue; }
                if (!ferryMode && pairIndex >= mstPairs) { log.append("fine miss ").append(a).append('-').append(b).append(", loop dropped\n"); next(); return; }
                if (!ferryMode) { log.append("fine miss ").append(a).append('-').append(b).append(", ferry route\n"); ferryMode = true; seaMode = false; router = null; corridor = null; coarsePath = null; wide = false; continue; }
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
            stage = "profile";
            densify(e, cells, a, b);
            // bridge spans over water: re-route round a crossing longer than the limit, else leave it unbuilt (ferry)
            int[] span = longestWaterSpan(e);
            if (span[0] > p.bridgeMaxSpan && !p.mut(RoadParams.MUT_NO_BRIDGE_LIMIT)) {
                if (tries < p.rerouteTries && !ferryMode && !seaMode) { // the narrows search went round to this crossing on purpose
                    // forbid the crossing on both grids and find a new corridor (cheap coarse search), never the whole zone
                    for (int i = span[1]; i <= span[2]; i++) {
                        forbidden.add(RoadHeights.key(heights.cellOf(e.px[i]), heights.cellOf(e.pz[i])));
                        coarseForbidden.add(RoadHeights.key(coarseHeights.cellOf(e.px[i]), coarseHeights.cellOf(e.pz[i])));
                    }
                    tries++;
                    result.nextEdge--;
                    router = null;
                    corridor = null;
                    coarsePath = null;
                    wide = false;
                    log.append("reroute ").append(a).append('-').append(b).append(" span ").append(span[0]).append('\n');
                    continue;
                }
                boolean overLimit = span[0] > p.trussMin && !p.mut(RoadParams.MUT_NO_TRUSS) && trussBridges >= (p.mut(RoadParams.MUT_SEA_LIMITS) ? Math.min(2, p.trussPerZone) : p.trussPerZone);
                if (span[0] <= p.builtSpan() && !overLimit) { // RD-3: no detour avoids it, but it is short enough for a sea bridge (piers to the floor)
                    if (span[0] > p.trussMin) trussBridges++;
                    e.state = RoadEdge.PLANNED;
                    log.append("sea bridge ").append(a).append('-').append(b).append(" span ").append(span[0]).append('\n');
                } else {
                    e.kind = new byte[e.px.length];
                    int limit = overLimit ? p.trussMin : p.builtSpan(); // over the zone's truss allowance: crossings past trussMin stay ferries
                    // every over-long crossing, not just the longest; RD-3: on a ferry edge no wide water is bridged either (a 60-high deck
                    // with 240-block ramps leading to a ferry gap is a 2 km viaduct to nowhere, full-size zone1-seed1)
                    // RD-12 (user 11-09 "少部分桥没能生成": a road ending at both shores of a narrow strait): only the crossing too
                    // long to build is the gap - with the wide water closer to it than two climbs of navClearance (the same crossing:
                    // a deck climbing toward the gap would be the viaduct to nowhere); wide water farther off is bridged as on any road
                    List<int[]> spans = waterSpans(e);
                    double reach = 2 * p.navClearance / p.maxGrade;
                    double[] at = new double[e.px.length];
                    for (int i = 1; i < e.px.length; i++) at[i] = at[i - 1] + Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]);
                    boolean[] gap = new boolean[spans.size()];
                    for (int k = 0; k < spans.size(); k++) gap[k] = spans.get(k)[0] > limit;
                    for (boolean grew = true; grew; ) {
                        grew = false;
                        for (int k = 0; k < spans.size(); k++) {
                            int[] w = spans.get(k);
                            if (gap[k] || w[0] < p.grandSpan || p.mut(RoadParams.MUT_LOW_DECK)) continue;
                            boolean near = p.mut(RoadParams.MUT_FERRY_GAPS_ALL);
                            for (int o = 0; o < spans.size() && !near; o++)
                                if (gap[o]) near = Math.max(at[spans.get(o)[1]] - at[w[2]], at[w[1]] - at[spans.get(o)[2]]) < reach;   // the land between them
                            if (near) { gap[k] = true; grew = true; }
                        }
                    }
                    for (int k = 0; k < spans.size(); k++) if (gap[k]) for (int i = spans.get(k)[1]; i <= spans.get(k)[2]; i++) e.kind[i] = RoadKind.GAP;
                    e.state = RoadEdge.FERRY;
                    log.append("ferry ").append(a).append('-').append(b).append(" span ").append(span[0]).append('\n');
                }
            } else e.state = RoadEdge.PLANNED;
            RoadProfile.design(e, heights, p, reuseY);
            // RD-13 (user 11-09 "跨海桥是直线和斜线 不要弯弯扭扭的"): its bridges over water in straight stretches, then the profile again
            if (e.state == RoadEdge.PLANNED && straighten(e, avoid(a, b))) { RoadProfile.design(e, heights, p, reuseY); cells = cellsOf(e); }
            result.edges.add(e);
            if (previewRequested && e.state == RoadEdge.PLANNED && e.a != e.b && e.length >= 256) {
                RoadGraph preview = result.copy();
                // A save mid-plan must resume missing pairs on reload, never look complete.
                preview.signature = 0L;
                preview.invalidate();
                previewRequested = false;
                firstRoad = preview;
            }
            noteHeights(e);
            if (e.state == RoadEdge.FERRY) { // the water gap is not road: a later route must not ride it as one
                for (int i = 0; i < e.px.length; i++) if (e.kind[i] != RoadKind.GAP) { int cx = heights.cellOf(e.px[i]), cz = heights.cellOf(e.pz[i]); reuse.set(cx, cz); reuseCoarse.set(Math.floorDiv(cx, COARSE), Math.floorDiv(cz, COARSE)); }
            } else for (int[] c : RoadRouter.touched(cells)) { reuse.set(c[0], c[1]); reuseCoarse.set(Math.floorDiv(c[0], COARSE), Math.floorDiv(c[1], COARSE)); }
            if (e.state == RoadEdge.PLANNED) RoadTopology.union(land, pr[0], pr[1]);
            next();
            return;
        }
    }

    /**
     * RD-3 (screenshot: a bridge above, a tunnel below on the same corridor): deck height of the roads already planned, per fine cell.
     * A new edge that rides an existing road takes that height there instead of designing its own profile under or over it.
     */
    private final java.util.HashMap<Long, Integer> reuseY = new java.util.HashMap<>();

    private void noteHeights(RoadEdge e) {
        if (e.py == null || e.kind == null || p.mut(RoadParams.MUT_NO_REUSE)) return;
        for (int i = 0; i < e.px.length && i < e.py.length; i++)
            if (i < e.kind.length && RoadKind.built(e.kind[i])) reuseY.putIfAbsent(RoadHeights.key(heights.cellOf(e.px[i]), heights.cellOf(e.pz[i])), e.py[i]);
    }

    private List<int[]> coarsePath;

    private static RoadMask corridorOf(List<int[]> path, int half) {
        RoadMask m = new RoadMask();
        for (int[] c : path) for (int dx = -half; dx <= half; dx++) for (int dz = -half; dz <= half; dz++) m.set(c[0] + dx, c[1] + dz);
        return m;
    }

    private boolean separated(int i, int j) {
        int ri = RoadTopology.find(land, i), rj = RoadTopology.find(land, j);
        for (int[] s : separated) {
            int sa = RoadTopology.find(land, s[0]), sb = RoadTopology.find(land, s[1]);
            if ((sa == ri && sb == rj) || (sa == rj && sb == ri)) return true;
        }
        return false;
    }

    private void unroutable(RoadVertex a, RoadVertex b, String why) {
        RoadEdge e = new RoadEdge();
        e.id = result.nextEdge++;
        e.a = a.id; e.b = b.id; e.straight = a.dist(b); e.state = RoadEdge.UNROUTABLE;
        log.append("unroutable ").append(a).append('-').append(b).append(' ').append(why).append('\n');
        result.edges.add(e);
        next();
    }

    /** Live progress line: stage of the current pair, its 0..1 progress, probes and A* expansions so far. */
    public String stage() {
        return stage;
    }

    /** Fraction of the job done (pairs done + the current pair's front progress), 0..1. */
    public double fraction() {
        int total = pairs.size();
        if (phase == DONE) return 1;
        if (total == 0) return 0;
        return Math.min(1, (pairIndex + edgeProgress) / total);
    }

    public int expansionsSoFar() {
        int live = 0;
        RoadRouter r = router, c = coarse;
        if (r != null) live += r.expansions();
        if (c != null) live += c.expansions();
        return totalExpansions + live + (nodeLinks == null ? 0 : nodeLinks.expansions());
    }

    /** Aprons of every vertex but the two ends, as (x, z, radius) discs the router keeps out of. */
    private double[][] avoid(RoadVertex a, RoadVertex b) {
        List<double[]> out = new ArrayList<>();
        for (RoadVertex v : vertices) if (v != a && v != b)
            out.add(new double[]{v.x, v.z, RoadNodeAccess.apron(heights.terrain(), p, v.x, v.z) + p.halfWidth + 3});
        // Endpoint components are inside the enlarged non-built apron; forbid every other fixed footprint as usual.
        for (double[] root : heights.terrain().nodeObstacles())
            if (Math.hypot(root[0] - a.x, root[1] - a.z) > 96 && Math.hypot(root[0] - b.x, root[1] - b.z) > 96)
                out.add(root);
        return out.toArray(new double[0][]);
    }

    /**
     * RD-13 (user 11-09 "跨海桥是直线和斜线 不要弯弯扭扭的"): a bridge over water - an elevated run with water under it, its ramps
     * included, and the waypoint of ground at each end - is laid in straight stretches instead of the route's cells: its two ends
     * joined along the compass or the diagonals ({@link #piece}) where that is clear, else split at the waypoint farthest from the
     * line and each half tried so, down to stretches of a few waypoints. Clear: nothing blocked across the road's width, no node's or town's disc, no other road's cell
     * (a bridge riding one keeps its course), no ground higher than the stretch's ends by more than 4 (a straight line over an island's
     * hill). Returns whether the waypoints changed. An edge with such a crossing has its centerline's profile taken by arc length
     * ({@link RoadEdge#arcProfile}).
     */
    private boolean straighten(RoadEdge e, double[][] discs) {
        if (p.mut(RoadParams.MUT_WINDING_BRIDGES) || e.kind == null || e.kind.length != e.px.length) return false;
        int n = e.px.length;
        List<int[]> pts = new ArrayList<>();
        boolean changed = false;
        int last = 0;
        for (int i = 0; i < n; ) {
            if (!RoadKind.elevated(e.kind[i])) { i++; continue; }
            int j = i;
            while (j + 1 < n && RoadKind.elevated(e.kind[j + 1])) j++;
            boolean wet = false;
            for (int k = i; k <= j && !wet; k++) { int[] h = heights.fine(e.px[k], e.pz[k]); wet = h[1] - h[0] > p.shallowFill; }
            int s0 = Math.max(0, i - 1), t0 = Math.min(n - 1, j + 1);
            if (wet && t0 - s0 >= 6 && s0 >= last) {
                for (int k = last; k < s0; k++) pts.add(new int[]{e.px[k], e.pz[k]});
                pts.add(new int[]{e.px[s0], e.pz[s0]});
                int before = pts.size();
                piece(e, s0, t0, discs, pts, 0);
                e.arcProfile = true;                         // its long straight stretches take their profile by arc length
                if (pts.size() - before != t0 - s0) changed = true;
                else for (int k = 0; k < t0 - s0 && !changed; k++) { int[] q = pts.get(before + k); if (q[0] != e.px[s0 + 1 + k] || q[1] != e.pz[s0 + 1 + k]) changed = true; }
                last = t0 + 1;
            }
            i = j + 1;
        }
        if (!changed) return false;
        for (int k = last; k < n; k++) pts.add(new int[]{e.px[k], e.pz[k]});
        e.px = new int[pts.size()]; e.pz = new int[pts.size()];
        for (int k = 0; k < pts.size(); k++) { e.px[k] = pts.get(k)[0]; e.pz[k] = pts.get(k)[1]; }
        e.kind = new byte[0];                                // designed again from the new waypoints
        return true;
    }

    /**
     * Waypoints s+1..t in straight stretches along the compass or the diagonals only (user 11-09 "直线和斜线": a line at any other angle
     * is a staircase of blocks): from s to t straight where that is one of the eight directions, else a straight stretch and a 45°
     * one - the 45° one at either end, else in the middle - the first that is clear; else the halves at the waypoint farthest from the
     * straight line, each so; the route's own waypoints where a short one is not clear.
     */
    private void piece(RoadEdge e, int s, int t, double[][] discs, List<int[]> out, int depth) {
        int sx = e.px[s], sz = e.pz[s], tx = e.px[t], tz = e.pz[t];
        int maxFloor = Math.max(heights.fine(sx, sz)[0], heights.fine(tx, tz)[0]) + 4;
        for (int[] corners : octilinear(sx, sz, tx, tz)) {
            boolean ok = true;
            for (int c = 0; c + 3 < corners.length && ok; c += 2) ok = clearLine(corners[c], corners[c + 1], corners[c + 2], corners[c + 3], discs, maxFloor);
            if (!ok) continue;
            for (int c = 0; c + 3 < corners.length; c += 2) {
                int ax = corners[c], az = corners[c + 1], bx = corners[c + 2], bz = corners[c + 3];
                int steps = Math.max(1, (int) Math.ceil(Math.hypot(bx - ax, bz - az) / FINE));
                for (int k = 1; k <= steps; k++) out.add(new int[]{(int) Math.round(ax + (bx - ax) * k / (double) steps), (int) Math.round(az + (bz - az) * k / (double) steps)});
            }
            return;
        }
        int m = -1;
        double far = 0, lx = tx - sx, lz = tz - sz, ll = Math.max(1e-9, Math.hypot(lx, lz));
        for (int k = s + 1; k < t; k++) {
            double d = Math.abs((e.px[k] - sx) * lz - (e.pz[k] - sz) * lx) / ll;
            if (d > far) { far = d; m = k; }
        }
        if (t - s < 4 || depth > 8 || m < 0 || far < 1) {               // short, or no bend to split at: the route's own waypoints
            for (int k = s + 1; k <= t; k++) out.add(new int[]{e.px[k], e.pz[k]});
            return;
        }
        piece(e, s, m, discs, out, depth + 1);
        piece(e, m, t, discs, out, depth + 1);
    }

    /**
     * RD-13: ways from (sx, sz) to (tx, tz) in the eight directions, as corner lists {x0, z0, x1, z1, ...}: straight when it already is
     * one of them, else straight then 45°, 45° then straight, straight - 45° - straight.
     */
    static List<int[]> octilinear(int sx, int sz, int tx, int tz) {
        int dx = tx - sx, dz = tz - sz, ax = Math.abs(dx), az = Math.abs(dz), d = Math.min(ax, az);
        List<int[]> out = new ArrayList<>();
        if (ax == 0 || az == 0 || ax == az) { out.add(new int[]{sx, sz, tx, tz}); return out; }
        int ddx = Integer.signum(dx) * d, ddz = Integer.signum(dz) * d, lx = dx - ddx, lz = dz - ddz;
        out.add(new int[]{sx, sz, sx + lx, sz + lz, tx, tz});                                   // straight, then 45° at the far end
        out.add(new int[]{sx, sz, sx + ddx, sz + ddz, tx, tz});                                 // 45° at the near end, then straight
        out.add(new int[]{sx, sz, sx + lx / 2, sz + lz / 2, sx + lx / 2 + ddx, sz + lz / 2 + ddz, tx, tz});   // the 45° jog in the middle
        return out;
    }

    /** A straight stretch from (x0, z0) to (x1, z1) is clear: see {@link #straighten}. */
    private boolean clearLine(int x0, int z0, int x1, int z1, double[][] discs, int maxFloor) {
        double len = Math.hypot(x1 - x0, z1 - z0);
        int steps = Math.max(1, (int) Math.ceil(len / 2));
        int r = p.halfWidth + 1;
        for (int k = 0; k <= steps; k++) {
            double x = x0 + (x1 - x0) * k / (double) steps, z = z0 + (z1 - z0) * k / (double) steps;
            int ix = (int) Math.round(x), iz = (int) Math.round(z);
            for (int dx = -r; dx <= r; dx += r) for (int dz = -r; dz <= r; dz += r) if (heights.terrain().blocked(ix + dx, iz + dz)) return false;
            for (double[] d : discs) if (Math.hypot(d[0] - x, d[1] - z) < d[2]) return false;
            if (heights.at(heights.cellOf(ix), heights.cellOf(iz))[0] > maxFloor) return false;   // the cell's centre: mostly read by the route already
            boolean end = Math.hypot(x - x0, z - z0) < 2 * FINE || Math.hypot(x - x1, z - z1) < 2 * FINE;
            if (!end && !p.mut(RoadParams.MUT_NO_REUSE) && reuse.test(heights.cellOf(ix), heights.cellOf(iz))) return false;
            if (forbidden.contains(RoadHeights.key(heights.cellOf(ix), heights.cellOf(iz)))) return false;
        }
        return true;
    }

    /** RD-13: the cells an edge's waypoints stand in, in order (for the reuse mask after its bridges were straightened). */
    private List<int[]> cellsOf(RoadEdge e) {
        List<int[]> out = new ArrayList<>();
        for (int k = 0; k < e.px.length; k++) {
            int cx = heights.cellOf(e.px[k]), cz = heights.cellOf(e.pz[k]);
            if (out.isEmpty() || out.get(out.size() - 1)[0] != cx || out.get(out.size() - 1)[1] != cz) out.add(new int[]{cx, cz});
        }
        return out;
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
        coarsePath = null;
        wide = false;
        ferryMode = false;
        seaMode = false;
        detour = false;
        forbidden = new HashSet<>();
        coarseForbidden = new HashSet<>();
        edgeProbes0 = -1;
        edgeProgress = 0;
        if (pairIndex >= pairs.size()) phase = LINKS;
    }

    /** {length in blocks, first index, last index} of the longest run of deep-water waypoints. */
    int[] longestWaterSpan(RoadEdge e) {
        int[] best = {0, -1, -1};
        for (int[] w : waterSpans(e)) if (w[0] > best[0]) best = w;
        return best;
    }

    /** Every run of deep-water waypoints as {length in blocks, first index, last index}. */
    List<int[]> waterSpans(RoadEdge e) {
        List<int[]> out = new ArrayList<>();
        int runStart = -1;
        double run = 0;
        for (int i = 0; i <= e.px.length; i++) {
            boolean deep = i < e.px.length && heights.fine(e.px[i], e.pz[i])[1] - heights.fine(e.px[i], e.pz[i])[0] > p.shallowFill;
            if (deep) { if (runStart < 0) { runStart = i; run = 0; } else run += Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]); }
            else if (runStart >= 0) { out.add(new int[]{(int) Math.round(run) + p.cell, runStart, i - 1}); runStart = -1; }
        }
        return out;
    }

    private void linkSlice(long until) {
        stage = "node branches";
        if (p.mut(RoadParams.MUT_REGULAR_LINKS)) { rings(); phase = DONE; finish(); return; }
        if (!p.mut(RoadParams.MUT_NO_RING)) {
            if (nodeLinks == null) nodeLinks = new RoadNodeLinks(result, heights, p, reuseY, log);
            if (!nodeLinks.step(until)) return;
        }
        phase = DONE;
        finish();
    }

    private void finish() {
        result.planNanos = System.nanoTime() - started;
        result.planExpansions = totalExpansions + (nodeLinks == null ? 0 : nodeLinks.expansions());
        result.planProbes = heights.probes();
        result.invalidate();
    }

    /**
     * Test-only regression mutation: the old constant-radius arcs. Production uses RoadNodeLinks.
     * RD-3 (user 10-30: roads stopped short of every node, two lines that never met): at each vertex the edges' first built samples
     * (just past the apron) are joined by arcs round the vertex, like a ring road round a town, leaving out the widest gap between
     * neighbouring ends (half a ring or more, never a full circle through the open side). A ring edge has both ends on the vertex
     * (a == b), no apron, and takes the heights of the roads it joins (shared cells); an arc over a blocked cell is left out.
     */
    private void rings() {
        result.edges.removeIf(x -> x.a == x.b && x.done.length == 0); // re-made every plan (a built one stays until rebuilt)
        for (RoadVertex v : vertices) {
            List<double[]> ends = new ArrayList<>(); // angle, x, z, radius
            for (RoadEdge e : result.edges) {
                if (!e.usable() || e.a == e.b || (e.a != v.id && e.b != v.id) || e.px.length < 2) continue;
                boolean fromA = e.a == v.id;
                for (int k = 0; k < e.px.length; k++) {
                    int i = fromA ? k : e.px.length - 1 - k;
                    double r = Math.hypot(e.px[i] - v.x, e.pz[i] - v.z);
                    if (r < p.apron + p.ringOffset) continue; // outside the node's pads, with room for the ring's own verge and batter
                    if (i < e.kind.length && !RoadKind.built(e.kind[i])) break; // the road leaves this node over a ferry gap
                    ends.add(new double[]{Math.atan2(e.pz[i] - v.z, e.px[i] - v.x), e.px[i], e.pz[i], r, i < e.py.length ? e.py[i] : 0});
                    break;
                }
            }
            if (ends.size() < 2) continue;
            ends.sort((u, w) -> Double.compare(u[0], w[0]));
            int m = ends.size(), skip = 0;
            double widest = -1;
            for (int j = 0; j < m; j++) {
                double gap = j + 1 < m ? ends.get(j + 1)[0] - ends.get(j)[0] : ends.get(0)[0] + 2 * Math.PI - ends.get(j)[0];
                if (gap > widest) { widest = gap; skip = j; }
            }
            for (int j = 0; j < m; j++) {
                if (j == skip) continue;
                double[] s0 = ends.get(j), s1 = ends.get((j + 1) % m);
                double a0 = s0[0], a1 = s1[0] < a0 ? s1[0] + 2 * Math.PI : s1[0];
                if (a1 - a0 < 1e-3 || a1 - a0 > 2 * Math.PI - 1e-3) continue; // two roads leave the node at the same spot: they meet already
                double r0 = s0[3], r1 = s1[3], arc = (a1 - a0) * (r0 + r1) / 2;
                if (arc < 6) continue; // the two roads already meet here
                if (Math.abs(s0[4] - s1[4]) > arc * p.maxGrade * 0.8) continue; // ends too far apart in height for the grade (a bridge ramp beside a ground road)
                int n = Math.max(2, (int) Math.ceil(arc / FINE)) + 1;
                int[] xs = new int[n], zs = new int[n];
                boolean ok = true;
                for (int k = 0; k < n && ok; k++) {
                    double t = k / (double) (n - 1), an = a0 + (a1 - a0) * t, r = r0 + (r1 - r0) * t;
                    xs[k] = k == 0 ? (int) s0[1] : k == n - 1 ? (int) s1[1] : (int) Math.round(v.x + Math.cos(an) * r);
                    zs[k] = k == 0 ? (int) s0[2] : k == n - 1 ? (int) s1[2] : (int) Math.round(v.z + Math.sin(an) * r);
                    if (heights.at(heights.cellOf(xs[k]), heights.cellOf(zs[k]))[2] != 0) ok = false;
                }
                if (!ok) continue;
                RoadEdge e = new RoadEdge();
                e.id = result.nextEdge++;
                e.a = e.b = v.id;
                e.px = xs;
                e.pz = zs;
                e.kind = new byte[n];
                e.state = RoadEdge.PLANNED;
                e.straight = Math.hypot(xs[n - 1] - xs[0], zs[n - 1] - zs[0]);
                RoadProfile.design(e, heights, p, reuseY);
                result.edges.add(e);
                log.append("ring ").append(v).append(' ').append(Math.round(arc)).append("b\n");
            }
        }
    }

    public RoadHeights heights() {
        return heights;
    }
}
