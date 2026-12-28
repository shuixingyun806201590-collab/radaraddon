package com.yourname.radaraddon.campaign.road;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Time-sliced A* over the cell grid between two vertices with a cost per block of segment (Galin et al. 2010: terrain slope
 * and water as transfer functions, bridges priced by length; the k=2 connectivity mask — the 16 directions (i,j) in [-2,2]²
 * with gcd(i,j)=1 — gives smoother headings than 8-connectivity). Reusing an existing road costs 1.0 per block, new road
 * {@link RoadParams#newRoadCost}; the straight-line heuristic (×1.0) therefore stays admissible. A move whose grade needs
 * more than {@link RoadParams#cutLimit} of earthwork at an end is a cliff and is not allowed. Call {@link #step(int)} until it
 * returns true; {@link #found()} then says whether {@link #path()} is valid.
 */
public final class RoadRouter {
    static final int[] DX = {1, 0, -1, 0, 1, 1, -1, -1, 1, 1, -1, -1, 2, 2, -2, -2};
    static final int[] DZ = {0, 1, 0, -1, 1, -1, 1, -1, 2, -2, 2, -2, 1, -1, 1, -1};
    static final double[] LEN = new double[16];

    static {
        for (int i = 0; i < 16; i++) LEN[i] = Math.hypot(DX[i], DZ[i]);
    }

    private final RoadHeights heights;
    private RoadHeights.Routing routing;
    private RoadNode verify;
    private final RoadParams p;
    private final RoadMask reuse;
    private final Set<Long> forbidden;
    private RoadMask corridor;
    private int corridorScale = 1;
    /** Discs (block x, block z, radius) the route must not enter: the aprons of vertices that are not this edge's ends. */
    private double[][] avoid = new double[0][];
    private final int sx, sz, gx, gz;
    /** Block size of this router's cells (8 fine, 32 coarse); every length, grade and heuristic is in blocks. */
    private final int cellSize;
    private final int apronCells;
    private double hWeight;
    private int limit;
    private double startH, bestH;
    /** Longest run of deep water a path may cross (blocks), 0 = no limit; set by {@link #spanLimit}. */
    private int spanLimit;
    /** Set by moveCost: the move ends over (or crosses) water deeper than shallowFill. */
    private boolean lastDeep;
    /** Generator columns this search may fetch (0 = no limit); expansions over memoised cells are cheap, probes are not. */
    private int probeLimit, probes0 = -1;
    /** Ferry route: the crossing will not be built, so water is priced like rough ground and the search goes nearly straight. */
    private boolean ferry;
    private final HashMap<Long, RoadNode> nodes = new HashMap<>();
    private final PriorityQueue<RoadNode> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
    private RoadNode goal;
    private int expansions;
    private boolean done, found;

    public RoadRouter(RoadHeights heights, RoadParams p, RoadMask reuse, Set<Long> forbidden, int sx, int sz, int gx, int gz) {
        this.heights = heights;
        this.p = p;
        this.reuse = reuse;
        this.forbidden = forbidden == null ? new HashSet<>() : forbidden;
        this.sx = sx; this.sz = sz; this.gx = gx; this.gz = gz;
        this.cellSize = p.mut(RoadParams.MUT_COARSE_AS_FINE) ? p.cell : heights.cell();
        this.apronCells = Math.max(0, (int) Math.ceil(p.apron / (double) cellSize));
        this.hWeight = p.mut(RoadParams.MUT_ADMISSIBLE_H) ? 1.0 : Math.max(1.0, p.heuristicWeight);
        this.limit = p.maxExpansions;
        startH = bestH = Math.hypot(sx - gx, sz - gz) * cellSize;
        if (p.cachedRouting && heights.cell() == 8 && p.cell == 8 && !p.mut(RoadParams.MUT_NO_BLOCKED))
            routing = heights.new Routing(p);
        start();
    }

    private void start() {
        RoadNode s = node(sx, sz);
        s.g = 0;
        s.f = h(sx, sz);
        open.add(s);
    }

    private void retryExact() {
        routing = null;
        verify = null;
        nodes.clear();
        open.clear();
        start();
    }

    /** Heuristic weight of this search (≥ 1; the admissible-heuristic mutation keeps 1.0). Call before the first step. */
    public RoadRouter weight(double w) {
        if (!p.mut(RoadParams.MUT_ADMISSIBLE_H)) {
            hWeight = Math.max(1.0, w);
            for (RoadNode n : open) n.f = n.g + h(n.cx, n.cz);
        }
        return this;
    }

    public RoadRouter probeLimit(int columns) {
        this.probeLimit = columns;
        return this;
    }

    public RoadRouter ferry(boolean on) {
        this.ferry = on;
        return this;
    }

    /** Expansion cap of this search (default {@link RoadParams#maxExpansions}). */
    public RoadRouter limit(int expansions) {
        this.limit = expansions;
        return this;
    }

    /**
     * Prunes paths whose continuous deep-water run would exceed {@code blocks} (RD-2): the coarse corridor search then never picks a
     * crossing longer than the bridge limit, instead of finding one, forbidding it and searching again until the whole land
     * component is flooded. Per-cell labels, so it is a heuristic prune, not an exact constrained shortest path.
     */
    public RoadRouter spanLimit(int blocks) {
        this.spanLimit = blocks;
        return this;
    }

    /** 0..1: how far toward the goal the search front has got (straight-line, for progress / ETA only). */
    public double progress() {
        return found ? 1 : startH <= 0 ? 1 : Math.max(0, Math.min(1, 1 - bestH / startH));
    }

    public RoadRouter avoid(double[][] discs) {
        this.avoid = discs == null ? new double[0][] : discs;
        return this;
    }

    private boolean avoided(int cx, int cz) {
        if (avoid.length == 0) return false;
        // CITY-31: the edge's own end cells are never avoided (an end is never forbidden, RoadNodeAccess): a town's own way in lies 12
        // past its rim, and the 32-block coarse cell holding it has its centre inside the town's disc
        if (cx == gx && cz == gz || cx == sx && cz == sz) return false;
        double x = cx * (double) cellSize + cellSize / 2.0, z = cz * (double) cellSize + cellSize / 2.0;
        for (double[] a : avoid) if (Math.hypot(x - a[0], z - a[1]) < a[2]) return true;
        return false;
    }

    /** Restricts the search to fine cells whose coarse cell (÷scale) is in the mask (hierarchical routing). */
    public RoadRouter corridor(RoadMask mask, int scale) {
        this.corridor = mask;
        this.corridorScale = scale;
        if (scale == 1) routing = null; // small node approaches, no coarse corridor
        return this;
    }

    private RoadNode node(int cx, int cz) {
        return nodes.computeIfAbsent(RoadHeights.key(cx, cz), k -> new RoadNode(cx, cz));
    }

    private double h(int cx, int cz) {
        return Math.hypot(cx - gx, cz - gz) * cellSize * hWeight;
    }

    /** The grid cells touching each endpoint apron are level-sensitive road connections. */
    private boolean exactCell(int cx, int cz) {
        return routing == null || Math.max(Math.abs(cx - sx), Math.abs(cz - sz)) <= apronCells
                || Math.max(Math.abs(cx - gx), Math.abs(cz - gz)) <= apronCells;
    }

    private int[] priceHeight(int cx, int cz) {
        if (exactCell(cx, cz)) return heights.at(cx, cz);
        return routing.at(cx, cz);
    }

    /** Check every chosen move exactly, including the two inner cells of a knight move.
     * A narrow stream or cliff can fit between lattice samples. Repeat the search once with
     * exact costs if that changed water classification or passability, keeping both budgets.
     * The caller advances verify only after a complete move, so deadline retries are safe. */
    private boolean validMove(RoadNode n) {
        int dx = n.cx - n.parent.cx, dz = n.cz - n.parent.cz;
        for (int d = 0; d < DX.length; d++) if (DX[d] == dx && DZ[d] == dz)
            return Double.isFinite(moveCost(n.parent.cx, n.parent.cz, d)) && lastDeep == (n.wet > 0);
        return false;
    }

    /** Runs up to {@code n} expansions; true when finished (found or failed). */
    public boolean step(int n) {
        if (done) return true;
        double[] cost = new double[16];
        boolean[] deep = new boolean[16];
        while (n-- > 0) {
            // CAMP-PERF B: the node is only looked at until the costs of all its moves are had; a column needed past the slice's
            // deadline (RoadHeights.OutOfTime) leaves the search exactly as it was, and the same node comes first next slice
            RoadNode cur = open.peek();
            if (cur == null && routing != null && routing.interpolated()) {
                retryExact(); // retry a dead end once before the planner widens or drops the corridor
                continue;
            }
            if (cur == null) { done = true; return true; }
            if (cur.closed) { open.poll(); continue; }
            if (cur.cx == gx && cur.cz == gz && routing != null) {
                if (routing.interpolated()) verify = cur;
                routing = null;
            }
            if (verify != null && verify.parent != null) {
                if (probeLimit > 0 && heights.probes() - probes0 > probeLimit) { done = true; return true; }
                if (validMove(verify)) verify = verify.parent;
                else retryExact();
                continue;
            }
            if (cur.cx == gx && cur.cz == gz) { open.poll(); cur.closed = true; goal = cur; done = found = true; return true; }
            if (expansions + 1 > limit) { open.poll(); cur.closed = true; expansions++; done = true; return true; }
            if (probes0 < 0) probes0 = heights.probes();
            if (probeLimit > 0 && heights.probes() - probes0 > probeLimit) { open.poll(); cur.closed = true; expansions++; done = true; return true; }
            for (int d = 0; d < 16; d++) {
                RoadNode nb = nodes.get(RoadHeights.key(cur.cx + DX[d], cur.cz + DZ[d]));
                if (nb != null && nb.closed) { cost[d] = Double.NaN; continue; }
                cost[d] = moveCost(cur.cx, cur.cz, d);
                deep[d] = lastDeep;
            }
            open.poll();
            cur.closed = true;
            expansions++;
            double rest = Math.hypot(cur.cx - gx, cur.cz - gz) * cellSize;
            if (rest < bestH) bestH = rest;
            for (int d = 0; d < 16; d++) {
                double c = cost[d];
                if (Double.isNaN(c) || c == Double.POSITIVE_INFINITY) continue;
                int nx = cur.cx + DX[d], nz = cur.cz + DZ[d];
                RoadNode nb = nodes.get(RoadHeights.key(nx, nz));
                double wet = deep[d] ? cur.wet + LEN[d] * cellSize : 0;
                if (spanLimit > 0 && deep[d] && wet + cellSize > spanLimit) continue;
                double g = cur.g + c;
                if (nb == null) nb = node(nx, nz);
                if (g < nb.g) {
                    nb.g = g;
                    nb.wet = wet;
                    nb.f = g + h(nx, nz);
                    nb.parent = cur;
                    open.add(nb);
                }
            }
        }
        return false;
    }

    /** Designed ground level a road would sit on in a cell: floor on land, deck level over deep water. */
    int base(int[] h) {
        int depth = h[1] - h[0];
        return depth > p.shallowFill ? h[1] + RoadParams.LOW_DECK : h[0];
    }

    double moveCost(int cx, int cz, int d) {
        lastDeep = false;
        int nx = cx + DX[d], nz = cz + DZ[d];
        if (corridor != null && !corridor.test(Math.floorDiv(nx, corridorScale), Math.floorDiv(nz, corridorScale))) return Double.POSITIVE_INFINITY;
        // no-go tests are pure math: they come before the generator probe (a noise column per new cell)
        if (exactCell(nx, nz) && !p.mut(RoadParams.MUT_NO_BLOCKED) && heights.blocked(nx, nz)) return Double.POSITIVE_INFINITY;
        if (forbidden.contains(RoadHeights.key(nx, nz)) || avoided(nx, nz)) return Double.POSITIVE_INFINITY;
        int[] h1 = priceHeight(nx, nz);
        if (h1[2] != 0 && !p.mut(RoadParams.MUT_NO_BLOCKED)) return Double.POSITIVE_INFINITY;
        if (forbidden.contains(RoadHeights.key(nx, nz)) || avoided(nx, nz)) return Double.POSITIVE_INFINITY;
        double len = LEN[d] * cellSize;
        // cells the segment crosses, in order: a knight move passes two intermediate cells, a diagonal none (corner)
        int steps = LEN[d] > 1.5 ? 3 : 1;
        int[] prev = priceHeight(cx, cz);
        // an existing road cell is driven on as it is: no new bridge, cut or fill to price (its own grade was checked when it was planned)
        if (!p.mut(RoadParams.MUT_NO_REUSE) && reuse != null && reuse.test(nx, nz) && reuse.test(cx, cz)) return len; // an existing bridge is not a new crossing
        double cost = p.newRoadCost * len + p.wobble * len * wobble(nx, nz);
        int worstDepth = 0;
        double ground = 0;          // follow the terrain cell by cell (cut/fill at each step)
        boolean groundOk = true;
        int b0 = base(prev), b1 = base(h1), lowest = 0, highest = 0;
        for (int s = 1; s <= steps; s++) {
            int[] cur;
            if (s == steps) cur = h1;
            else {
                int ax = DX[d], az = DZ[d], sx = Integer.signum(ax), sz = Integer.signum(az);
                int ix = s == 1 ? (Math.abs(ax) == 2 ? cx + sx : cx) : cx + sx, iz = s == 1 ? (Math.abs(az) == 2 ? cz + sz : cz) : cz + sz;
                if (exactCell(ix, iz) && !p.mut(RoadParams.MUT_NO_BLOCKED) && heights.blocked(ix, iz)) return Double.POSITIVE_INFINITY;
                if (forbidden.contains(RoadHeights.key(ix, iz))) return Double.POSITIVE_INFINITY;
                cur = priceHeight(ix, iz);
                if (cur[2] != 0 && !p.mut(RoadParams.MUT_NO_BLOCKED)) return Double.POSITIVE_INFINITY;
                if (forbidden.contains(RoadHeights.key(ix, iz))) return Double.POSITIVE_INFINITY;
                // height of the straight line between the end cells at this intermediate, versus the ground there
                double lineY = b0 + (b1 - b0) * s / (double) steps;
                lowest = Math.min(lowest, (int) Math.floor(base(cur) - lineY));
                highest = Math.max(highest, (int) Math.ceil(base(cur) - lineY));
            }
            double sub = len / steps;
            int dh = Math.abs(base(cur) - base(prev));
            double grade = dh / sub;
            if (grade <= p.maxGrade) ground += p.slopeWeight * (grade / p.maxGrade) * (grade / p.maxGrade) * sub;
            else {
                double excess = dh - p.maxGrade * sub;
                if (excess / 2 > p.cutLimit && !p.mut(RoadParams.MUT_NO_GRADE)) groundOk = false;
                ground += p.slopeWeight * sub + p.earthworkWeight * excess;
            }
            worstDepth = Math.max(worstDepth, cur[1] - cur[0]);
            prev = cur;
        }
        // span straight from end to end: a viaduct over a dip, never through a rise taller than a cut (no tunnels)
        double span = Double.POSITIVE_INFINITY;
        if (steps > 1 || !groundOk) {
            int dh = Math.abs(b1 - b0);
            double grade = dh / len;
            boolean ok = highest <= p.cutLimit;
            double c = grade <= p.maxGrade ? p.slopeWeight * (grade / p.maxGrade) * (grade / p.maxGrade) * len : Double.POSITIVE_INFINITY;
            if (grade > p.maxGrade) { double excess = dh - p.maxGrade * len; if (excess / 2 <= p.cutLimit || p.mut(RoadParams.MUT_NO_GRADE)) c = p.slopeWeight * len + p.earthworkWeight * excess; }
            if (ok && c < Double.POSITIVE_INFINITY) span = c + (lowest < -p.fillLimit ? p.viaductWeight * len + p.earthworkWeight * Math.min(-lowest, 40) * 0.25 : p.earthworkWeight * Math.abs(lowest) + p.earthworkWeight * highest);
        }
        if (!groundOk && span == Double.POSITIVE_INFINITY && !p.mut(RoadParams.MUT_NO_GRADE)) return Double.POSITIVE_INFINITY;
        cost += groundOk ? Math.min(ground, span) : span;
        lastDeep = worstDepth > p.shallowFill;
        if (worstDepth > p.shallowFill) cost += (ferry ? 1.0 : p.bridgeWeight) * len;
        else if (worstDepth > 0) cost += p.causewayWeight * worstDepth * len;
        return cost;
    }

    /** Smooth-ish 0..1 noise per cell (value noise on a 6-cell lattice): gentle meanders, same every run. */
    static double wobble(int cx, int cz) {
        double x = cx / 6.0, z = cz / 6.0;
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = x - x0, fz = z - z0;
        fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        double a = lattice(x0, z0), b = lattice(x0 + 1, z0), c = lattice(x0, z0 + 1), d = lattice(x0 + 1, z0 + 1);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }

    static double lattice(int x, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ 0x52445231L;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h & 0xffff) / 65535.0;
    }

    /** Cells the move from (cx,cz) in direction d crosses, excluding the start: intermediates then the target. */
    static int[][] crossed(int cx, int cz, int d) {
        int ax = DX[d], az = DZ[d], sx = Integer.signum(ax), sz = Integer.signum(az);
        if (LEN[d] > 1.5) return new int[][]{{Math.abs(ax) == 2 ? cx + sx : cx, Math.abs(az) == 2 ? cz + sz : cz}, {cx + sx, cz + sz}, {cx + ax, cz + az}};
        return new int[][]{{cx + ax, cz + az}};
    }

    public boolean found() {
        return found;
    }

    public int expansions() {
        return expansions;
    }

    /** Cells from start to goal as {cx, cz} pairs (A* nodes; knight moves are direct segments). */
    public List<int[]> path() {
        List<int[]> nodes = new ArrayList<>();
        for (RoadNode n = goal; n != null; n = n.parent) nodes.add(new int[]{n.cx, n.cz});
        java.util.Collections.reverse(nodes);
        return nodes;
    }

    /** Every cell the path touches, intermediate cells of knight moves included (reuse memo). */
    public static List<int[]> touched(List<int[]> nodes) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            if (i == 0) { out.add(nodes.get(0)); continue; }
            int[] a = nodes.get(i - 1), b = nodes.get(i);
            int dx = b[0] - a[0], dz = b[1] - a[1], d = -1;
            for (int k = 0; k < 16; k++) if (DX[k] == dx && DZ[k] == dz) d = k;
            if (d < 0) { out.add(b); continue; }
            for (int[] c : crossed(a[0], a[1], d)) out.add(c);
        }
        return out;
    }
}
