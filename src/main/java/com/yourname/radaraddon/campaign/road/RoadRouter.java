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
    private final RoadParams p;
    private final RoadMask reuse;
    private final Set<Long> forbidden;
    private RoadMask corridor;
    private int corridorScale = 1;
    /** Discs (block x, block z, radius) the route must not enter: the aprons of vertices that are not this edge's ends. */
    private double[][] avoid = new double[0][];
    private final int sx, sz, gx, gz;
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
        RoadNode s = node(sx, sz);
        s.g = 0;
        s.f = h(sx, sz);
        open.add(s);
    }

    public RoadRouter avoid(double[][] discs) {
        this.avoid = discs == null ? new double[0][] : discs;
        return this;
    }

    private boolean avoided(int cx, int cz) {
        if (avoid.length == 0) return false;
        double x = cx * (double) p.cell + p.cell / 2.0, z = cz * (double) p.cell + p.cell / 2.0;
        for (double[] a : avoid) if (Math.hypot(x - a[0], z - a[1]) < a[2]) return true;
        return false;
    }

    /** Restricts the search to fine cells whose coarse cell (÷scale) is in the mask (hierarchical routing). */
    public RoadRouter corridor(RoadMask mask, int scale) {
        this.corridor = mask;
        this.corridorScale = scale;
        return this;
    }

    private RoadNode node(int cx, int cz) {
        return nodes.computeIfAbsent(RoadHeights.key(cx, cz), k -> new RoadNode(cx, cz));
    }

    private double h(int cx, int cz) {
        return Math.hypot(cx - gx, cz - gz) * p.cell;
    }

    /** Runs up to {@code n} expansions; true when finished (found or failed). */
    public boolean step(int n) {
        if (done) return true;
        while (n-- > 0) {
            RoadNode cur = open.poll();
            if (cur == null) { done = true; return true; }
            if (cur.closed) continue;
            cur.closed = true;
            if (cur.cx == gx && cur.cz == gz) { goal = cur; done = found = true; return true; }
            if (++expansions > p.maxExpansions) { done = true; return true; }
            for (int d = 0; d < 16; d++) {
                int nx = cur.cx + DX[d], nz = cur.cz + DZ[d];
                RoadNode nb = nodes.get(RoadHeights.key(nx, nz));
                if (nb != null && nb.closed) continue;
                double c = moveCost(cur.cx, cur.cz, d);
                if (c == Double.POSITIVE_INFINITY) continue;
                double g = cur.g + c;
                if (nb == null) nb = node(nx, nz);
                if (g < nb.g) {
                    nb.g = g;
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
        return depth > p.shallowFill ? h[1] + 2 : h[0];
    }

    double moveCost(int cx, int cz, int d) {
        int nx = cx + DX[d], nz = cz + DZ[d];
        if (corridor != null && !corridor.test(Math.floorDiv(nx, corridorScale), Math.floorDiv(nz, corridorScale))) return Double.POSITIVE_INFINITY;
        int[] h1 = heights.at(nx, nz);
        if (h1[2] != 0 && !p.mut(RoadParams.MUT_NO_BLOCKED)) return Double.POSITIVE_INFINITY;
        if (forbidden.contains(RoadHeights.key(nx, nz)) || avoided(nx, nz)) return Double.POSITIVE_INFINITY;
        double len = LEN[d] * p.cell;
        // cells the segment crosses, in order: a knight move passes two intermediate cells, a diagonal none (corner)
        int steps = LEN[d] > 1.5 ? 3 : 1;
        int[] prev = heights.at(cx, cz);
        // an existing road cell is driven on as it is: no new bridge, cut or fill to price (its own grade was checked when it was planned)
        if (!p.mut(RoadParams.MUT_NO_REUSE) && reuse != null && reuse.test(nx, nz) && reuse.test(cx, cz)) return len;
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
                cur = heights.at(ix, iz);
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
        if (worstDepth > p.shallowFill) cost += p.bridgeWeight * len;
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
