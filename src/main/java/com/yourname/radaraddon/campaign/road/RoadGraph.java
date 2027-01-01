package com.yourname.radaraddon.campaign.road;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A zone's road network: vertices, edges, and the vertex-set signature the plan was made for. Pure data. */
public final class RoadGraph {
    public final List<RoadVertex> vertices = new ArrayList<>();
    public final List<RoadEdge> edges = new ArrayList<>();
    // Native pavement is immutable. Only junctions between the unfinished local spurs need rasterising.
    RoadGraph construction;
    public int nextEdge = 1;
    /** Signature of the vertex set this graph was planned for (RoadPlanner.signature); the game re-plans when it changes. */
    public long signature;
    /** Planner statistics of the last run. */
    public long planNanos;
    public int planExpansions, planProbes;
    private RoadMask blockMask;
    private int blockMaskHalf = -1;
    private RoadMask hardMask;
    private int hardMaskHalf = -1;

    public RoadVertex vertex(int id) {
        for (RoadVertex v : vertices) if (v.id == id) return v;
        return null;
    }

    public RoadEdge edge(int id) {
        for (RoadEdge e : edges) if (e.id == id) return e;
        return null;
    }

    public List<RoadEdge> edgesOf(int v) {
        List<RoadEdge> out = new ArrayList<>();
        for (RoadEdge e : edges) if (e.usable() && (e.a == v || e.b == v)) out.add(e);
        return out;
    }

    /**
     * Planner generation folded into the signature (RD-3: sea / tall arch bridges, tunnels, wider verge): a plan saved by an older
     * planner no longer matches, and the game re-plans and rebuilds that zone once ({@link #legacySignature} recognises it).
     */
    public static final long PLAN_VERSION = 12; // 12: RD-13 (user 11-09) sea bridges in straight stretches, no limit on their length or number (no sea ferry); 11: RD-12 (user 11-09) roads end at a town gate at its street level, a ferry edge bridges water away from its crossing, a channel as high as its ramps allow (at least navMin); a planner upgrade re-plans only edges not begun (RD-4); 4: RD-3 round 2 (water plants, deck gaps, abutments, wider cuts, sand, branches); 5: truss, 60-block clearance, flat decks; 6: rings, coast detours, shared heights, strict tunnels; 7: shoulders opened to the sky, 16-column batter, missed-column fill, leaves woken beside each section, roadside dressing / terrain-routed open node branches; 8: both 7s together (RD-3 + campaign node buildings); 9: no tunnels read from unloaded chunks (false portals in flat ground rebuilt), bee nests felled with their tree; 10: tall decks over any channel that fits ramps counted in whole-block steps, tunnels bridge short gaps in the cover and are 9 wide, a narrows a sea bridge spans is searched before a ferry

    public static long signature(List<RoadVertex> vs) {
        return signatureAt(vs, PLAN_VERSION);
    }

    static long signatureAt(List<RoadVertex> vs, long version) {
        return mix(legacySignature(vs) ^ (version * 0xD1B54A32D192ED03L));
    }

    /** The saved plan of this vertex set was made by an older planner/builder generation (RD-1/2 or an earlier RD-3). */
    public static boolean older(long saved, List<RoadVertex> vs) {
        if (saved == legacySignature(vs)) return true;
        for (long v = 3; v < PLAN_VERSION; v++) if (saved == signatureAt(vs, v)) return true;
        return false;
    }

    private static long mix(long h) {
        h ^= h >>> 31; h *= 0x7FB5D329728EA185L; h ^= h >>> 27;
        return h;
    }

    /** The RD-1/RD-2 signature (no planner generation): a saved plan with it predates RD-3. */
    public static long legacySignature(List<RoadVertex> vs) {
        long h = 0x9E3779B97F4A7C15L;
        List<Long> keys = new ArrayList<>();
        for (RoadVertex v : vs) keys.add(v.key());
        keys.sort(null);
        for (long k : keys) { h ^= k; h *= 0xC2B2AE3D27D4EB4FL; h ^= h >>> 29; }
        return h;
    }

    /** Coarse road cells of the usable edges (router reuse memo); ferry gaps excluded, or a later route would ride them as road. */
    public RoadMask cellMask(int cell) {
        RoadMask m = new RoadMask();
        for (RoadEdge e : edges) {
            if (!e.usable()) continue;
            for (int i = 0; i < e.px.length; i++)
                if (i >= e.kind.length || e.kind[i] != RoadKind.GAP) m.set(Math.floorDiv(e.px[i], cell), Math.floorDiv(e.pz[i], cell)); // a ferry gap is not road
        }
        return m;
    }

    /** Per-block mask of the built-or-planned pavement (GV terrain queries). Cached until invalidate(). */
    /** Read-only readiness check for optional bounded far preparation; never builds the graph mask. */
    public boolean blockMaskReady(RoadParams p) { return blockMask != null && blockMaskHalf == p.halfWidth; }

    private RoadMask warming;
    private int warmEdge, warmSample, warmHalf;

    /** Supply the optional scenery pass from cached lines without requesting a full raster in one tick.
     * Publish only a complete mask. Normal queries retain the original synchronous fallback. */
    public boolean warmBlockMask(RoadParams p, java.util.function.Function<RoadEdge,RoadLine> cached, int steps) {
        if (blockMaskReady(p)) return true;
        if (warming == null || warmHalf != p.halfWidth) {
            warming = new RoadMask();
            warmSample = warmEdge = 0;
            warmHalf = p.halfWidth;
        }
        while (warmEdge < edges.size() && steps > 0) {
            RoadEdge e = edges.get(warmEdge);
            if (e.usable()) {
                RoadLine line = cached.apply(e);
                if (line == null) return false;
                while (warmSample < line.n && steps > 0) {
                    int i = warmSample++;
                    if (RoadKind.built(line.kind[i])) warming.disc(line.x[i], line.z[i], p.halfWidth + 0.5);
                    steps--;
                }
                if (warmSample < line.n) return false;
            }
            warmEdge++;
            warmSample = 0;
            steps--;
        }
        if (warmEdge < edges.size()) return false;
        blockMask = warming;
        blockMaskHalf = warmHalf;
        warming = null;
        return true;
    }

    public RoadMask blockMask(RoadParams p) {
        if (blockMask != null && blockMaskHalf == p.halfWidth) return blockMask;
        RoadMask m = new RoadMask();
        for (RoadEdge e : edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int i = 0; i < line.n; i++) if (RoadKind.built(line.kind[i])) m.disc(line.x[i], line.z[i], p.halfWidth + 0.5);
        }
        warming = null;
        blockMask = m;
        blockMaskHalf = p.halfWidth;
        return m;
    }

    /** Per-block mask of the hard width (pavement and shoulders; deck and rails on a bridge) of every usable edge: where roadside
     *  dressing must not stand (RD-3 round 10: a lamp of one road on the lane of a branch joining it, or on its own shoulder where
     *  a bend's cross-sections round onto the lamp's column). Rasterised the way RoadSection lays the body: rounded cross-sections,
     *  then every column at most its 4-neighbour's lateral + 1 (RoadSection's curve gap closing and missed-column passes; taken to
     *  the fixpoint over the whole edge, so a superset of what the sections build). Cached until invalidate(). */
    public RoadMask hardMask(RoadParams p) {
        int key = p.halfWidth * 64 + p.shoulders() + (p.v9Bridges ? 4096 : 0);
        if (hardMask != null && hardMaskHalf == key) return hardMask;
        RoadMask m = new RoadMask();
        for (RoadEdge e : edges) if (e.usable()) m.addAll(hardOf(e, p));   // RD-7: the union of the per-edge masks, each rasterised once
        hardMask = m;
        hardMaskHalf = key;
        return m;
    }

    RoadMask hardOf(RoadEdge e, RoadParams p) {
        int key = p.halfWidth * 64 + p.shoulders() + (p.v9Bridges ? 4096 : 0);
        if (hardOfKey != key) { hardOf.clear(); hardOfKey = key; }
        return hardOf.computeIfAbsent(e.id, k -> { RoadMask m = new RoadMask(); hard(e, p, m); return m; });
    }

    private static void hard(RoadEdge e, RoadParams p, RoadMask m) {
        RoadLine line = RoadCenterline.build(e, p);
        Map<Long, int[]> cols = new HashMap<>();   // column -> {lateral, hard, x, z}
        ArrayDeque<int[]> work = new ArrayDeque<>();
        for (int i = 0; i < line.n; i++) {
            if (!RoadKind.built(line.kind[i])) continue;
            int hard = RoadKind.elevated(line.kind[i]) ? (p.v9Bridges ? line.bridgeHalfWidth(i) : p.halfWidth + 3) : p.halfWidth + p.shoulders();
            double nx = -line.dz[i], nz = line.dx[i];
            for (int l = -hard; l <= hard; l++)
                lower(cols, work, (int) Math.round(line.x[i] + nx * l), (int) Math.round(line.z[i] + nz * l), Math.abs(l), hard);
        }
        while (!work.isEmpty()) {
            int[] c = work.poll();
            if (c[0] >= c[1]) continue;
            lower(cols, work, c[2] + 1, c[3], c[0] + 1, c[1]);
            lower(cols, work, c[2] - 1, c[3], c[0] + 1, c[1]);
            lower(cols, work, c[2], c[3] + 1, c[0] + 1, c[1]);
            lower(cols, work, c[2], c[3] - 1, c[0] + 1, c[1]);
        }
        for (int[] c : cols.values()) if (c[0] <= c[1]) m.set(c[2], c[3]);
    }

    private final Map<Integer, RoadMask> hardOf = new HashMap<>();
    private int hardOfKey = -1;

    /**
     * RD-7: the hard width ({@link #hardMask}) of every usable edge but {@code edgeId}, one mask per edge. At a junction one road's
     * batter, topsoil and verge plants landed on the other's pavement and shoulders (in game: a flower where a step slab was). Its
     * own hard width is no use here: {@link #hardMask} runs its gap closing to the fixpoint, a few columns wider than the sections
     * lay, and those columns still need their batter. Cached per edge until invalidate() ({@link #hardMask} is their union).
     */
    public List<RoadMask> hardOfOthers(int edgeId, RoadParams p) {
        List<RoadMask> out = new ArrayList<>();
        for (RoadEdge e : edges) if (e.usable() && e.id != edgeId) out.add(hardOf(e, p));
        return out;
    }

    private static void lower(Map<Long, int[]> cols, ArrayDeque<int[]> work, int x, int z, int lateral, int hard) {
        if (lateral > hard) return;
        long k = ((long) x << 32) ^ (z & 0xffffffffL);
        int[] c = cols.get(k);
        if (c == null) { c = new int[]{lateral, hard, x, z}; cols.put(k, c); work.add(c); }
        else if (lateral < c[0]) { c[0] = lateral; c[1] = Math.max(c[1], hard); work.add(c); }
    }

    private final Map<Integer, RoadMask> paveOf = new HashMap<>();
    private int paveHalf = -1;

    /**
     * RD-5: the drivable surface of every usable edge but {@code edgeId} (pavement; on a bridge the whole deck between the rails).
     * Where two roads share a stretch (a branch riding a bridge already built), the second road's rails, posts and truss panels
     * fell on the first one's deck (in game: posts and lanterns across a bridge). Cached per edge until invalidate().
     */
    public List<RoadMask> pavementOfOthers(int edgeId, RoadParams p) {
        int key = p.halfWidth + (p.v9Bridges ? 4096 : 0);
        if (paveHalf != key) { paveOf.clear(); paveHalf = key; }
        List<RoadMask> out = new ArrayList<>();
        for (RoadEdge e : edges) {
            if (!e.usable() || e.id == edgeId) continue;
            out.add(paveOf.computeIfAbsent(e.id, k -> {
                RoadMask m = new RoadMask();
                RoadLine line = RoadCenterline.build(e, p);
                for (int i = 0; i < line.n; i++)
                    if (RoadKind.built(line.kind[i])) m.disc(line.x[i], line.z[i], (RoadKind.elevated(line.kind[i]) ? (p.v9Bridges ? line.bridgeHalfWidth(i) - 1 : p.halfWidth + 2) : p.halfWidth) + 0.5);
                return m;
            }));
        }
        return out;
    }

    private final Map<Integer, RoadLevels> levelsOf = new HashMap<>();
    private long levelsKey = Long.MIN_VALUE;

    /** RD-8: the edge's columns as its sections lay them ({@link RoadLevels}, filled lazily round junctions). Cached per edge until
     *  invalidate(), like {@link #hardOfOthers}. */
    RoadLevels levels(RoadEdge e, RoadParams p) {
        long key = RoadSection.columnSig(p) ^ ((long) p.mutation << 56);
        if (key != levelsKey) { levelsOf.clear(); levelsKey = key; }
        return levelsOf.computeIfAbsent(e.id, k -> new RoadLevels(e, p));
    }

    private Map<Long, RoadEdge[]> hardChunks;
    private int hardChunksKey = -1;

    /** RD-8: per 16x16 chunk ({@link RoadMask#chunkKey}), the usable edges whose hard mask has a column in it: a junction query
     *  away from junctions is one lookup instead of one per edge. Cached until invalidate(). */
    Map<Long, RoadEdge[]> hardChunks(RoadParams p) {
        int key = p.halfWidth * 64 + p.shoulders() + (p.v9Bridges ? 4096 : 0);
        if (hardChunks != null && hardChunksKey == key) return hardChunks;
        Map<Long, List<RoadEdge>> m = new HashMap<>();
        for (RoadEdge e : edges) if (e.usable()) for (long k : hardOf(e, p).raw().keySet()) m.computeIfAbsent(k, q -> new ArrayList<>(2)).add(e);
        Map<Long, RoadEdge[]> out = new HashMap<>(m.size() * 2);
        for (Map.Entry<Long, List<RoadEdge>> en : m.entrySet()) out.put(en.getKey(), en.getValue().toArray(new RoadEdge[0]));
        hardChunks = out;
        hardChunksKey = key;
        return out;
    }

    /**
     * RD-8: the road that lays column (x, z) once every road is built (junction ownership, {@link RoadLevels#rank}), among the usable
     * edges whose hard width covers it within clearance of {@code y}: edge id << 32 | its section laying the column; -1 when none.
     * Offline audits.
     */
    public long laidBy(int x, int z, int y, RoadParams p) {
        long best = Long.MAX_VALUE, out = -1;
        for (RoadEdge e : edges) {
            if (!e.usable() || !hardOf(e, p).test(x, z)) continue;
            long c = levels(e, p).get(x, z);
            if (c == 0 || !RoadLevels.hard(c, p) || Math.abs(RoadLevels.y(c) - y) > p.clearance) continue;
            long r = RoadLevels.rank(RoadLevels.drivable(c, p), RoadLevels.lateral(c), e.id);
            if (r < best) { best = r; out = ((long) e.id << 32) | RoadLevels.section(c); }
        }
        return out;
    }

    public void invalidate() {
        warming = null;
        blockMask = null;
        hardMask = null;
        paveOf.clear();
        hardOf.clear();
        levelsOf.clear();
        hardChunks = null;
    }

    public RoadGraph copy() {
        RoadGraph g = new RoadGraph();
        g.vertices.addAll(vertices);
        for (RoadEdge e : edges) g.edges.add(e.copyMeta());
        g.nextEdge = nextEdge; g.signature = signature; g.planNanos = planNanos; g.planExpansions = planExpansions; g.planProbes = planProbes;
        return g;
    }

    public int usableEdges() {
        int n = 0;
        for (RoadEdge e : edges) if (e.usable()) n++;
        return n;
    }
}
