package com.yourname.radaraddon.campaign.rail;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * RAIL-1 (user 11-03 "路你再补一个路 是铁路 差不多就在公路附近"): plans one railway line from a station's outer end (a straight
 * track block heading out of town) to a goal, beside the road it follows, and lays it out the way Create builds track.
 * <ol>
 *   <li>Route: A* over (end block, heading) with two kinds of move, {@link RailParams#seg} blocks straight on, or a 45 degree bend
 *   ({@link RailGeom#bend}); a bend only after a straight. Costs: length, the ground's climb beyond 1 in 8, water (a viaduct),
 *   roads crossed, and distance from the road's centreline outside [near, far]. Never into blocked ground.</li>
 *   <li>Levels: one per route node, by dynamic programming: a straight move climbs at most one block, a bend is level; the cost is
 *   the earthwork (cut, fill; a viaduct past fillMax, a tunnel past cutMax) and a level crossing must sit on the road.</li>
 *   <li>Track: flat straight runs one block each; a climbing run is a slope Bezier between its two end blocks (merged up to
 *   maxRamp blocks, maxRise high); each bend a 45 degree Bezier.</li>
 *   <li>Earthworks: each column near the line belongs to its nearest centre point (so neighbouring parts of the line never undo
 *   each other's work); the formation 5 wide of ballast, batters 1:1 to the ground, viaducts with parapets and piers, tunnels
 *   lined.</li>
 * </ol>
 */
public final class RailPlanner {
    /** On a slope the formation's top may stand this much over the track's lowest point in its column (the ties sink into the
     *  ballast; the rails ride 0.19 over the track block's floor), never the track over its ballast by more than a step's fraction. */
    public static final double SINK = 0.3;
    /** Viaduct arches: piers about this far apart along the line, each this thick. */
    static final double ARCH_PITCH = 12, PIER = 3;
    /** CITY-28: a bridge's deck over a road at least this much over its paving (5 clear for the street under it). */
    public static final int OVER = 6;
    /** CITY-28: a town's line looks this far to either side of its formation: the ground there within fillMax / cutMax and this
     *  much more of the formation (its batters reach it). */
    static final int SIDE = 4;

    /** {the most the formation stands over, the most the ground stands over it} SIDE across from (x, z) on the four sides. */
    private int[] side(int x, int z, int top) {
        int f = Integer.MIN_VALUE, c = Integer.MIN_VALUE;
        for (int[] d : new int[][]{{SIDE, 0}, {-SIDE, 0}, {0, SIDE}, {0, -SIDE}}) {
            int g = t.wet(x + d[0], z + d[1]) || t.road(x + d[0], z + d[1]) != Integer.MIN_VALUE ? Integer.MIN_VALUE : t.ground(x + d[0], z + d[1]);
            if (g == Integer.MIN_VALUE) continue;   // water and roads: the line's batters stop at them anyway
            f = Math.max(f, top - g);
            c = Math.max(c, g - top);
        }
        return new int[]{f, c};
    }
    private final RailTerrain t;
    private final RailParams p;
    /** The road's centreline every few blocks (the corridor the line keeps near), bucketed by 32-block cells. */
    private final Map<Long, List<int[]>> corridor = new HashMap<>();
    private final boolean hasCorridor;

    public RailPlanner(RailTerrain t, RailParams p, List<int[]> corridorPoints) {
        this.t = t;
        this.p = p;
        hasCorridor = corridorPoints != null && !corridorPoints.isEmpty() && !p.mut(RailParams.MUT_NO_ROAD);
        if (hasCorridor) for (int[] c : corridorPoints) corridor.computeIfAbsent(key(c[0] >> 5, c[1] >> 5), k -> new ArrayList<>()).add(c);
    }

    private static long key(int a, int b) {
        return ((long) a << 32) ^ (b & 0xffffffffL);
    }

    /** Distance to the road's centreline (searched within 3 buckets; far beyond that counts as 96). */
    double corridorDistance(int x, int z) {
        double best = 96;
        int bx = x >> 5, bz = z >> 5;
        for (int i = -3; i <= 3; i++)
            for (int j = -3; j <= 3; j++) {
                List<int[]> l = corridor.get(key(bx + i, bz + j));
                if (l != null) for (int[] c : l) best = Math.min(best, Math.hypot(c[0] - x, c[1] - z));
            }
        return best;
    }

    // ------------------------------------------------------------------ route

    private static long state(int x, int z, int h, int bent) {
        return ((long) (x + (1 << 21)) << 36) | ((long) (z + (1 << 21)) << 14) | ((long) h << 1) | bent;
    }

    private static int sx(long s) { return (int) (s >>> 36) - (1 << 21); }

    private static int sz(long s) { return (int) ((s >>> 14) & ((1L << 22) - 1)) - (1 << 21); }

    private static int sh(long s) { return (int) ((s >>> 1) & 7); }

    private double blockCost(int x, int z, double along) {
        if (t.blocked(x, z)) return Double.NaN;
        double c = along + t.cost(x, z) * along;
        if (t.wet(x, z)) c += 5 * along;
        if (t.road(x, z) != Integer.MIN_VALUE) c += 25;
        return c;
    }

    /** Cost of the blocks a move passes over, NaN when one of them is blocked. */
    private double moveCost(int x0, int z0, int h, int x1, int z1, RailGeom.Bend b) {
        double c = 0;
        int g0 = t.ground(x0, z0), lo = g0, hi = g0;
        if (b == null) {
            for (int i = 1; i <= p.seg; i++) {
                int x = x0 + RailGeom.DX[h] * i, z = z0 + RailGeom.DZ[h] * i;
                double bc = blockCost(x, z, RailGeom.stepLength(h));
                if (Double.isNaN(bc)) return Double.NaN;
                c += bc;
                int g = t.wet(x, z) ? t.water(x, z) + 2 : t.ground(x, z);
                lo = Math.min(lo, g); hi = Math.max(hi, g);
            }
        } else {
            double[][] pts = RailGeom.sample(b.s1x, 0, b.s1z, b.s2x, 0, b.s2z, b.a1x, b.a1z, b.a2x, b.a2z, 1.0);
            for (double[] q : pts) {
                int x = (int) Math.floor(q[0]), z = (int) Math.floor(q[2]);
                double bc = blockCost(x, z, 1);
                if (Double.isNaN(bc)) return Double.NaN;
                c += bc;
            }
            c += 4;   // a bend costs a little more than its length: fewer, longer straights
            int g1 = t.ground(x1, z1);
            lo = Math.min(lo, g1); hi = Math.max(hi, g1);
        }
        // climb the ground asks for beyond what the move can take (one block per straight move, none on a bend)
        int g1 = t.wet(x1, z1) ? t.water(x1, z1) + 2 : t.ground(x1, z1);
        int dg = Math.abs(g1 - g0), allowed = b == null ? 1 : 0;
        c += Math.max(0, dg - allowed) * 6 + Math.max(0, hi - lo - dg - 2) * 2;
        if (hasCorridor) {
            double d = corridorDistance(x1, z1);
            if (d < p.near) c += (p.near - d) * 6;
            if (d > p.far) c += (d - p.far) * 1.5;
        }
        return c;
    }

    /**
     * The route from the start block (heading h0; the line goes on from the next block) to within {@code goalR} of (gx, gz), or the
     * nearest the search got. Each node: x, z, heading, move that ended there (0 straight, 1 bend, -1 start).
     */
    List<int[]> route(int x0, int z0, int h0, int gx, int gz, int goalR, RailBuild out) {
        Map<Long, Double> g = new HashMap<>();
        Map<Long, Long> from = new HashMap<>();
        PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        long s0 = state(x0, z0, h0, 1);   // the first move leaves the station straight
        g.put(s0, 0.0);
        open.add(new double[]{p.trunkWeight * Math.hypot(gx - x0, gz - z0), Double.longBitsToDouble(s0)});
        long best = s0;
        double bestD = Math.hypot(gx - x0, gz - z0);
        int expanded = 0;
        long goal = Long.MIN_VALUE;
        while (!open.isEmpty() && expanded < p.maxExpand) {
            double[] top = open.poll();
            long s = Double.doubleToRawLongBits(top[1]);
            int x = sx(s), z = sz(s), h = sh(s);
            double gs = g.get(s);
            if (top[0] > gs + p.trunkWeight * Math.hypot(gx - x, gz - z) + 1e-6) continue;   // stale entry
            expanded++;
            double d = Math.hypot(gx - x, gz - z);
            if (d < bestD) { bestD = d; best = s; }
            if (d <= goalR) { goal = s; break; }
            boolean bent = (s & 1) == 1;
            // straight on
            {
                int nx = x + RailGeom.DX[h] * p.seg, nz = z + RailGeom.DZ[h] * p.seg;
                double c = moveCost(x, z, h, nx, nz, null);
                if (!Double.isNaN(c)) relax(s, state(nx, nz, h, 0), gs + c, gx, gz, g, from, open);
            }
            // a bend either way (not right after another)
            if (!bent && !p.mut(RailParams.MUT_SHARP))
                for (int turn = -1; turn <= 1; turn += 2) {
                    RailGeom.Bend b = RailGeom.bend(x, z, h, turn);
                    double c = moveCost(x, z, h, b.bx, b.bz, b);
                    if (!Double.isNaN(c)) relax(s, state(b.bx, b.bz, b.hOut, 1), gs + c, gx, gz, g, from, open);
                }
            if (p.mut(RailParams.MUT_SHARP))   // the mutation: a 90 degree corner on the spot (no curve), any time
                for (int turn = -2; turn <= 2; turn += 4) {
                    int hn = (h + turn) & 7;
                    int nx = x + RailGeom.DX[hn] * p.seg, nz = z + RailGeom.DZ[hn] * p.seg;
                    double c = moveCost(x, z, hn, nx, nz, null);
                    if (!Double.isNaN(c)) relax(s, state(nx, nz, hn, 0), gs + c, gx, gz, g, from, open);
                }
        }
        out.expanded = expanded;
        out.reached = goal != Long.MIN_VALUE;
        long end = out.reached ? goal : best;
        List<int[]> nodes = new ArrayList<>();
        for (long s = end; ; s = from.get(s)) {
            Long f = from.get(s);
            nodes.add(0, new int[]{sx(s), sz(s), sh(s), f == null ? -1 : (s & 1) == 1 ? 1 : 0});
            if (f == null) break;
        }
        return nodes;
    }

    private void relax(long s, long n, double gn, int gx, int gz, Map<Long, Double> g, Map<Long, Long> from, PriorityQueue<double[]> open) {
        Double old = g.get(n);
        if (old != null && old <= gn) return;
        g.put(n, gn);
        from.put(n, s);
        open.add(new double[]{gn + p.trunkWeight * Math.hypot(gx - sx(n), gz - sz(n)), Double.longBitsToDouble(n)});
    }

    // ------------------------------------------------------------------ route with its levels (CITY-28)

    /** CITY-28: where a levelled route may end: the state (x, z, heading) with its track at level y. */
    public interface LevelGoal {
        boolean at(int x, int z, int h, int y);
    }

    private static long lstate(int x, int z, int h, int bent, int yo) {
        return ((long) (x + (1 << 21)) << 42) | ((long) (z + (1 << 21)) << 20) | ((long) h << 17) | ((long) bent << 16) | (yo & 0xffff);
    }

    private static int lx(long s) { return (int) (s >>> 42) - (1 << 21); }

    private static int lz(long s) { return (int) ((s >>> 20) & ((1L << 22) - 1)) - (1 << 21); }

    private static int lh(long s) { return (int) ((s >>> 17) & 7); }

    private static int lyo(long s) { return (int) (s & 0xffff); }

    /**
     * CITY-28 (a town's port spur, among its streets): the route found with its levels, so every level crossing it makes is one
     * the line can keep. A* over (end block, heading, track level), the distance estimate weighted by {@link RailParams#greed}: a
     * straight move of {@link RailParams#seg} blocks climbs at most {@link RailParams#climb} levels (the first leaves the start
     * level), a 45 degree bend is level and never over a road; each block costs its length (more over water, a road, the terrain's
     * {@link RailTerrain#cost}) and its earthwork as {@link #levels} counts it (a crossing: the track on the road, level over it
     * with {@link RailParams#flatCrossings}, or a bridge {@link #OVER} over it with {@link RailParams#overbridge}). The route's
     * nodes: x, z, heading, move (0 straight, 1 bend, -1 start), track level; {@code out.reached} false when the search gave up.
     */
    public List<int[]> routeLevelled(int x0, int z0, int h0, int y0, int gx, int gz, LevelGoal goal, RailBuild out) {
        Map<Long, Double> g = new HashMap<>();
        Map<Long, Long> from = new HashMap<>();
        PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        int base = y0 - 0x7fff;
        long s0 = lstate(x0, z0, h0, 1, y0 - base);
        g.put(s0, 0.0);
        open.add(new double[]{p.greed * Math.hypot(gx - x0, gz - z0), Double.longBitsToDouble(s0)});
        int expanded = 0;
        long goalS = Long.MIN_VALUE;
        while (!open.isEmpty() && expanded < p.maxExpand) {
            double[] top = open.poll();
            long s = Double.doubleToRawLongBits(top[1]);
            int x = lx(s), z = lz(s), h = lh(s), y = lyo(s) + base;
            double gs = g.get(s);
            if (top[0] > gs + p.greed * Math.hypot(gx - x, gz - z) + 1e-6) continue;
            expanded++;
            if (goal.at(x, z, h, y)) { goalS = s; break; }
            boolean bent = (s & (1L << 16)) != 0, first = s == s0;
            int nx = x + RailGeom.DX[h] * p.seg, nz = z + RailGeom.DZ[h] * p.seg;
            double flat = straightCost(x, z, h);
            if (!Double.isNaN(flat))
                for (int dy = first ? 0 : -p.climb; dy <= (first ? 0 : p.climb); dy++) {
                    double w = 0;
                    for (int i = 1; i <= p.seg && w < 1e6; i++) w += work(x + RailGeom.DX[h] * i, z + RailGeom.DZ[h] * i, y + dy * (double) i / p.seg);
                    if (w >= 1e6) continue;
                    lrelax(s, lstate(nx, nz, h, 0, y + dy - base), gs + flat + w + Math.abs(dy) * Math.abs(dy), nx, nz, gx, gz, g, from, open);
                }
            if (!bent)
                for (int turn = -1; turn <= 1; turn += 2) {
                    RailGeom.Bend b = RailGeom.bend(x, z, h, turn);
                    double c = 4, w = 0;
                    for (double[] q : RailGeom.sample(b.s1x, 0, b.s1z, b.s2x, 0, b.s2z, b.a1x, b.a1z, b.a2x, b.a2z, 1.0)) {
                        int bx = (int) Math.floor(q[0]), bz = (int) Math.floor(q[2]);
                        double bc = blockCost(bx, bz, 1);
                        if (Double.isNaN(bc) || t.road(bx, bz) != Integer.MIN_VALUE) { c = Double.NaN; break; }
                        c += bc;
                        w += work(bx, bz, y);
                    }
                    if (Double.isNaN(c) || w >= 1e6) continue;
                    lrelax(s, lstate(b.bx, b.bz, b.hOut, 1, y - base), gs + c + w, b.bx, b.bz, gx, gz, g, from, open);
                }
        }
        out.expanded = expanded;
        out.reached = goalS != Long.MIN_VALUE;
        List<int[]> nodes = new ArrayList<>();
        if (!out.reached) return nodes;
        for (long s = goalS; ; s = from.get(s)) {
            Long f = from.get(s);
            nodes.add(0, new int[]{lx(s), lz(s), lh(s), f == null ? -1 : (s & (1L << 16)) != 0 ? 1 : 0, lyo(s) + base});
            if (f == null) break;
        }
        return nodes;
    }

    /** The blocks of a straight move's cost (length, water, roads, the terrain's own), NaN when one is blocked. */
    private double straightCost(int x, int z, int h) {
        double c = 0;
        for (int i = 1; i <= p.seg; i++) {
            double bc = blockCost(x + RailGeom.DX[h] * i, z + RailGeom.DZ[h] * i, RailGeom.stepLength(h));
            if (Double.isNaN(bc)) return Double.NaN;
            c += bc;
        }
        return c;
    }

    private void lrelax(long s, long n, double gn, int nx, int nz, int gx, int gz, Map<Long, Double> g, Map<Long, Long> from, PriorityQueue<double[]> open) {
        Double old = g.get(n);
        if (old != null && old <= gn) return;
        g.put(n, gn);
        from.put(n, s);
        open.add(new double[]{gn + p.greed * Math.hypot(gx - nx, gz - nz), Double.longBitsToDouble(n)});
    }

    /** CITY-28: track and earthworks along levelled nodes (x, z, heading, move, track level; moves 0-3) as they stand. */
    public RailBuild buildLevelled(List<int[]> nodes) {
        RailBuild out = trackOnly(nodes);
        works(out);
        return out;
    }

    /** Replay only the frozen geometry. No terrain access or earthwork generation. */
    public RailBuild trackOnly(List<int[]> nodes) {
        RailBuild out = new RailBuild();
        out.reached = true;
        for (int[] nd : nodes) out.nodes.add(new int[]{nd[0], nd[1], nd[2], nd[4], nd[3]});
        track(out);
        return out;
    }

    // ------------------------------------------------------------------ levels

    /** Earthwork cost of the track standing at level y (track block y) over column (x, z). */
    private double work(int x, int z, double y) {
        int top = (int) Math.floor(y) - 1, gr = t.ground(x, z);
        int road = t.road(x, z);
        if (road != Integer.MIN_VALUE) {
            if (Math.floor(y) == road + 1 && (!p.flatCrossings || y == Math.floor(y))) return 0;   // a level crossing: the track on the road (CITY-28: level over it)
            return p.overbridge && top - road >= OVER ? 8 : 1e6;   // CITY-28: a bridge over the road
        }
        if (t.wet(x, z)) {
            int w = t.water(x, z);
            return top <= w ? 1e6 : 8;   // over water: a viaduct, its deck above the water
        }
        if (p.townWorks) {   // CITY-28: in a town no tunnel and no cut too deep at the side; a viaduct where a batter would not reach the ground
            int[] side = side(x, z, top);
            if (gr - top > p.cutMax || side[1] > p.cutMax + SIDE) return 1e6;
            if (top - gr > p.fillMax || side[0] > p.fillMax + SIDE) return 8 + Math.max(top - gr, side[0]) * 0.2;
        }
        if (top > gr) { int f = top - gr; return f > p.fillMax && !p.mut(RailParams.MUT_NO_BRIDGE) ? 8 + f * 0.2 : f * 1.0; }
        int c = gr - top;
        return c > p.cutMax ? 14 + c * 0.2 : c * 1.2;
    }

    /** The blocks a route move passes over (centres), for the level costs: x, z per block. */
    private List<int[]> blocksOf(int[] a, int[] b) {
        List<int[]> out = new ArrayList<>();
        if (b[3] == 1 || b[3] == 2) {
            RailGeom.Bend bend = b[3] == 2 ? shiftOf(a, b) : RailGeom.bend(a[0], a[1], a[2], ((b[2] - a[2]) & 7) == 1 ? 1 : -1);
            double[][] pts = RailGeom.sample(bend.s1x, 0, bend.s1z, bend.s2x, 0, bend.s2z, bend.a1x, bend.a1z, bend.a2x, bend.a2z, 1.0);
            for (double[] q : pts) out.add(new int[]{(int) Math.floor(q[0]), (int) Math.floor(q[2])});
        } else {
            int h = b[2], n = Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1]));
            int dx = Integer.signum(b[0] - a[0]), dz = Integer.signum(b[1] - a[1]);
            for (int i = 1; i <= n; i++) out.add(new int[]{a[0] + dx * i, a[1] + dz * i});
        }
        return out;
    }

    /** CITY-28: the S-curve from node a to node b (b's move 2): along a's heading, across by what lies between them. */
    private static RailGeom.Bend shiftOf(int[] a, int[] b) {
        int h = a[2], dx = RailGeom.DX[h], dz = RailGeom.DZ[h];
        int len = (b[0] - a[0]) * dx + (b[1] - a[1]) * dz, off = (b[1] - a[1]) * dx - (b[0] - a[0]) * dz;
        return RailGeom.shift(a[0], a[1], h, len, off);
    }

    /** Levels of the nodes (track block y), the first fixed at y0. */
    int[] levels(List<int[]> nodes, int y0) {
        int n = nodes.size();
        int lo = y0, hi = y0;
        for (int[] nd : nodes) { int gr = t.wet(nd[0], nd[1]) ? t.water(nd[0], nd[1]) + 2 : t.ground(nd[0], nd[1]); lo = Math.min(lo, gr - 14); hi = Math.max(hi, gr + 10); }
        int span = hi - lo + 1;
        double[][] cost = new double[n][span];
        int[][] prev = new int[n][span];
        for (double[] row : cost) java.util.Arrays.fill(row, Double.MAX_VALUE);
        cost[0][y0 - lo] = 0;
        int climb = p.mut(RailParams.MUT_STEEP) ? 4 : 1;
        for (int k = 1; k < n; k++) {
            List<int[]> blocks = blocksOf(nodes.get(k - 1), nodes.get(k));
            boolean bend = nodes.get(k)[3] >= 1 || k == 1;   // the first move leaves the station level (its last block stays as laid); a curve is level, a siding's straight (3) too
            for (int yi = 0; yi < span; yi++) {
                if (cost[k - 1][yi] == Double.MAX_VALUE) continue;
                for (int dy = bend ? 0 : -climb; dy <= (bend ? 0 : climb); dy++) {
                    int yj = yi + dy;
                    if (yj < 0 || yj >= span) continue;
                    double c = 0;
                    for (int i = 0; i < blocks.size(); i++) {
                        int[] q = blocks.get(i);
                        double y = lo + yi + dy * (i + 1.0) / blocks.size();
                        c += work(q[0], q[1], y);
                    }
                    if (dy != 0) c += 1;   // a level line where it can be
                    double total = cost[k - 1][yi] + c;
                    if (total < cost[k][yj]) { cost[k][yj] = total; prev[k][yj] = yi; }
                }
            }
        }
        int bi = 0;
        for (int yi = 1; yi < span; yi++) if (cost[n - 1][yi] < cost[n - 1][bi]) bi = yi;
        int[] y = new int[n];
        for (int k = n - 1; k >= 0; k--) { y[k] = lo + bi; if (k > 0) bi = prev[k][bi]; }
        return y;
    }

    // ------------------------------------------------------------------ plan

    /**
     * Plans the line from start block (x0, y0, z0) heading h0 (the station's last track block; the line goes on from the next one)
     * toward (gx, gz).
     */
    public RailBuild plan(int x0, int y0, int z0, int h0, int gx, int gz, int goalR) {
        RailBuild out = new RailBuild();
        long t0 = System.nanoTime();
        List<int[]> nodes = route(x0, z0, h0, gx, gz, goalR, out);
        int[] lv = levels(nodes, y0);
        for (int k = 0; k < nodes.size(); k++) { int[] nd = nodes.get(k); out.nodes.add(new int[]{nd[0], nd[1], nd[2], lv[k], nd[3]}); }
        track(out);
        works(out);
        out.log.add(String.format("route %s, %d nodes, %d expanded, %.0f blocks, bends %d, slopes %d, viaduct %d, tunnel %d, crossings %d, worst grade %.3f, %d ms",
                out.reached ? "reached" : "short", nodes.size(), out.expanded, out.length, out.bends, out.ramps, out.viaduct, out.tunnel, out.crossings, out.worstGrade, (System.nanoTime() - t0) / 1_000_000));
        return out;
    }

    // ------------------------------------------------------------------ RAIL-2: station to station

    /** RAIL-2: the trunk aims at B's approach point this far out along B's heading; the join starts about this far before its end. */
    public static final int LINK_TAIL = 160, LINK_JOIN = 240, LINK_TRIES = 4, LINK_BACK = 80;

    /**
     * RAIL-2 (user 11-05 "还要包括对路和铁路的升级 ... 主动修改地形"): the line from station A's outer end (ax, az: its last track block,
     * track level ay, outward heading ah) into station B's outer end (bx, bz, by, B's outward heading bh: the line comes in along the
     * reverse). The trunk is RAIL-1's route to B's approach point (LINK_TAIL out from B along bh) with its levels from A; then from a
     * trunk node about LINK_JOIN before its end a levelled route (CITY-28) to B's approach line - on it, heading into B, at B's track
     * level - reached by a bend to the compass when diagonal, an S-curve across (up to 6) or none, and the straight in to B's end; tried
     * again LINK_BACK earlier up to LINK_TRIES times. Earthworks as RAIL-1's (with RD-10's banks where its batters reach). null with the
     * reason in {@code why} when there is no such line.
     */
    public RailBuild link(int ax, int ay, int az, int ah, int bx, int by, int bz, int bh, StringBuilder why) {
        long t0 = System.nanoTime();
        int in = (bh + 4) & 7, px = bx + RailGeom.DX[bh] * LINK_TAIL, pz = bz + RailGeom.DZ[bh] * LINK_TAIL;
        RailBuild probe = new RailBuild();
        List<int[]> trunk = route(ax, az, ah, px, pz, 24, probe);
        if (!probe.reached) { why.append("trunk: no way to B's approach (").append(probe.expanded).append(" expanded)"); return null; }
        int[] lv = levels(trunk, ay);
        double[] left = new double[trunk.size()];                 // the trunk's length from each node on to its end
        for (int k = trunk.size() - 2; k >= 0; k--) left[k] = left[k + 1] + Math.hypot(trunk.get(k + 1)[0] - trunk.get(k)[0], trunk.get(k + 1)[1] - trunk.get(k)[1]);
        int expanded = probe.expanded;
        for (int attempt = 0; attempt < LINK_TRIES; attempt++) {
            double want = LINK_JOIN + LINK_BACK * attempt;
            int k = 0;
            while (k + 1 < trunk.size() && left[k + 1] >= want) k++;
            int[] st = trunk.get(k);
            List<List<int[]>> tail = new ArrayList<>();
            RailBuild jp = new RailBuild();
            List<int[]> join = routeLevelled(st[0], st[1], st[2], lv[k], bx, bz, (x, z, h, y) -> {
                List<int[]> got = approach(x, z, h, y, bx, bz, by, in);
                if (got == null) return false;
                tail.add(got);
                return true;
            }, jp);
            expanded += jp.expanded;
            if (!jp.reached) { why.append(" join from ").append((int) left[k]).append(" out: ").append(jp.expanded).append(" expanded;"); continue; }
            List<int[]> nodes = new ArrayList<>();
            for (int i = 0; i <= k; i++) { int[] nd = trunk.get(i); nodes.add(new int[]{nd[0], nd[1], nd[2], nd[3], lv[i]}); }
            for (int i = 1; i < join.size(); i++) nodes.add(join.get(i));
            nodes.addAll(tail.get(tail.size() - 1));
            RailBuild out = buildLevelled(nodes);
            out.expanded = expanded;
            out.log.add(String.format(java.util.Locale.ROOT, "link: %.0f blocks, trunk %d nodes, joined %.0f before its end (try %d), bends %d, S-curves %d, slopes %d, viaduct %d, tunnel %d, crossings %d, worst grade %.3f, %d expanded, %d ms",
                    out.length, k + 1, left[k], attempt + 1, out.bends, out.shifts, out.ramps, out.viaduct, out.tunnel, out.crossings, out.worstGrade, expanded, (System.nanoTime() - t0) / 1_000_000));
            return out;
        }
        why.append(" no join after ").append(LINK_TRIES).append(" tries");
        return null;
    }

    /**
     * RAIL-2: the nodes from route state (x, z, h) at track level y into B's outer end (bx, bz) at its level by, coming in along compass
     * heading in: a bend to it first when h is diagonal, an S-curve across onto B's axis (up to 6, 12 to 23 along, Create's rule) or
     * none, then the straight in; all level and over columns the line may use. null when that does not fit from here.
     */
    private List<int[]> approach(int x, int z, int h, int y, int bx, int bz, int by, int in) {
        if (y != by) return null;
        if (p.mut(RailParams.MUT_LOOSE_END)) {                    // the mutation: anywhere near B, as it lies
            if (Math.hypot(bx - x, bz - z) > 40) return null;
            List<int[]> out = new ArrayList<>();
            out.add(new int[]{bx, bz, h, 3, y});
            return out;
        }
        if (RailGeom.diagonal(h)) {
            for (int turn = -1; turn <= 1; turn += 2) {
                if (((h + turn) & 7) != in) continue;
                RailGeom.Bend b = RailGeom.bend(x, z, h, turn);
                if (!levelOk(b, y)) continue;
                List<int[]> rest = approach(b.bx, b.bz, in, y, bx, bz, by, in);
                if (rest != null) { rest.add(0, new int[]{b.bx, b.bz, in, 1, y}); return rest; }
            }
            return null;
        }
        if (h != in) return null;
        int dx = RailGeom.DX[in], dz = RailGeom.DZ[in];
        int along = (bx - x) * dx + (bz - z) * dz, off = (bz - z) * dx - (bx - x) * dz;
        if (along < 1) return null;
        List<int[]> out = new ArrayList<>();
        int ex = x, ez = z;
        if (off != 0) {
            if (Math.abs(off) > 6) return null;
            int len = -1;
            for (int l = Math.max(12, 2 * Math.abs(off) + 1); l <= Math.min(23, along); l++) { len = l; break; }
            if (len < 0) return null;
            RailGeom.Bend sh = RailGeom.shift(x, z, in, len, off);
            if (!levelOk(sh, y)) return null;
            ex = sh.bx; ez = sh.bz;
            out.add(new int[]{ex, ez, in, 2, y});
        }
        for (int i = 1; i <= (bx - ex) * dx + (bz - ez) * dz; i++)
            if (Double.isNaN(blockCost(ex + dx * i, ez + dz * i, 1)) || work(ex + dx * i, ez + dz * i, y) >= 1e6) return null;
        if (ex != bx || ez != bz) out.add(new int[]{bx, bz, in, 3, y});
        return out;
    }

    /** RAIL-2: a level curve's blocks all usable for the line at track level y. */
    private boolean levelOk(RailGeom.Bend c, int y) {
        for (double[] q : RailGeom.sample(c.s1x, 0, c.s1z, c.s2x, 0, c.s2z, c.a1x, c.a1z, c.a2x, c.a2z, 0.5)) {
            int qx = (int) Math.floor(q[0]), qz = (int) Math.floor(q[2]);
            if (Double.isNaN(blockCost(qx, qz, 1)) || t.road(qx, qz) != Integer.MIN_VALUE || work(qx, qz, y) >= 1e6) return false;
        }
        return true;
    }

    /** Curve start of a straight end block (x, z) toward heading h: the middle of its face (cardinal) or its corner (diagonal). */
    private static double[] startOf(int x, int z, int h) {
        return new double[]{x + 0.5 + RailGeom.DX[h] * 0.5, z + 0.5 + RailGeom.DZ[h] * 0.5};
    }

    private void track(RailBuild out) {
        List<int[]> nd = out.nodes;
        Map<Long, int[]> blocks = new java.util.LinkedHashMap<>();
        java.util.function.Consumer<int[]> put = b -> {
            long k = key(b[0], b[2]) * 31 + b[1];
            int[] o = blocks.get(k);
            if (o == null || b[4] == 1) blocks.put(k, b);
        };
        // the start block is the station's own (already laid): it becomes a curve end only if the line ramps or bends right away
        int k = 1;
        while (k < nd.size()) {
            int[] a = nd.get(k - 1), b = nd.get(k);
            if (b[4] == 1 || b[4] == 2) {   // a bend (CITY-28: or an S-curve across)
                int turn = ((b[2] - a[2]) & 7) == 1 ? 1 : -1;
                RailGeom.Bend bend = b[4] == 2 ? shiftOf(new int[]{a[0], a[1], a[2]}, new int[]{b[0], b[1], b[2], 2}) : RailGeom.bend(a[0], a[1], a[2], turn);
                put.accept(new int[]{a[0], a[3], a[1], a[2], 1});
                put.accept(new int[]{b[0], b[3], b[1], b[2], 1});
                out.curves.add(new double[]{a[0], a[3], a[1], b[0], b[3], b[1], bend.s1x, a[3], bend.s1z, bend.s2x, b[3], bend.s2z, bend.a1x, bend.a1z, bend.a2x, bend.a2z, b[4] == 2 ? 2 : 0});
                for (double[] q : RailGeom.sample(bend.s1x, a[3], bend.s1z, bend.s2x, b[3], bend.s2z, bend.a1x, bend.a1z, bend.a2x, bend.a2z, 0.5))
                    out.line.add(new double[]{q[0], q[1], q[2], 0});
                if (b[4] == 2) out.shifts++; else out.bends++;
                k++;
                continue;
            }
            if (b[3] == a[3] || p.mut(RailParams.MUT_GAP) && k % 9 == 4) {   // flat straight: every block (the mutation: a gap)
                int h = b[2], len = Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1]));   // RAIL-2: a straight into a station's end, any length
                for (int i = 1; i <= len; i++) {
                    int x = a[0] + RailGeom.DX[h] * i, z = a[1] + RailGeom.DZ[h] * i;
                    if (p.mut(RailParams.MUT_GAP) && k % 9 == 4 && i == 4) continue;
                    put.accept(new int[]{x, a[3], z, h, 0});
                    out.line.add(new double[]{x + 0.5, a[3], z + 0.5, 0});
                }
                k++;
                continue;
            }
            // a slope: merge the following straight moves that climb the same way, up to maxRamp blocks and maxRise
            int sign = Integer.signum(b[3] - a[3]), j = k, rise = 0;
            while (j < nd.size() && nd.get(j)[4] == 0 && Integer.signum(nd.get(j)[3] - nd.get(j - 1)[3]) == sign && (j - k + 1) * p.seg * RailGeom.stepLength(a[2]) <= p.maxRamp + 1e-9
                    && Math.abs(nd.get(j)[3] - a[3]) <= p.maxRise) { rise = nd.get(j)[3] - a[3]; j++; }
            int[] e = nd.get(j - 1);
            int h = a[2];
            double[] s1 = startOf(a[0], a[1], h), s2 = startOf(e[0], e[1], (h + 4) & 7);
            double al = Math.sqrt(0.5), ax = RailGeom.diagonal(h) ? RailGeom.DX[h] * al : RailGeom.DX[h], az = RailGeom.diagonal(h) ? RailGeom.DZ[h] * al : RailGeom.DZ[h];
            put.accept(new int[]{a[0], a[3], a[1], h, 1});
            put.accept(new int[]{e[0], e[3], e[1], h, 1});
            out.curves.add(new double[]{a[0], a[3], a[1], e[0], e[3], e[1], s1[0], a[3], s1[1], s2[0], e[3], s2[1], ax, az, -ax, -az, 1});
            for (double[] q : RailGeom.sample(s1[0], a[3], s1[1], s2[0], e[3], s2[1], ax, az, -ax, -az, 0.5)) out.line.add(new double[]{q[0], q[1], q[2], 0});
            out.ramps++;
            double run = Math.hypot(e[0] - a[0], e[1] - a[1]);
            out.worstGrade = Math.max(out.worstGrade, Math.abs(rise) / run);
            k = j;
        }
        out.track.addAll(blocks.values());
        // drop the station's own last block from the list unless it carries a curve (the station laid it)
        if (!out.track.isEmpty()) {
            int[] s = nd.get(0);
            out.track.removeIf(b -> b[0] == s[0] && b[2] == s[1] && b[1] == s[3] && b[4] == 0);
        }
        for (int i = 1; i < out.line.size(); i++) {
            double[] a = out.line.get(i - 1), b = out.line.get(i);
            out.length += Math.hypot(b[0] - a[0], b[2] - a[2]);
        }
    }

    // ------------------------------------------------------------------ earthworks

    private void works(RailBuild out) {
        // each column within reach belongs to its nearest centre point
        int reach = p.halfWidth + 1 + p.batter;
        Map<Long, double[]> own = new HashMap<>();   // column -> {distance, line index, lowest track level within a block}
        List<double[]> line = out.line;
        for (int i = 0; i < line.size(); i++) {
            double[] c = line.get(i);
            int cx = (int) Math.floor(c[0]), cz = (int) Math.floor(c[2]);
            for (int x = cx - reach; x <= cx + reach; x++)
                for (int z = cz - reach; z <= cz + reach; z++) {
                    double d = Math.hypot(x + 0.5 - c[0], z + 0.5 - c[2]);
                    if (d > reach + 0.5) continue;
                    long k = key(x, z);
                    double[] o = own.get(k);
                    if (o == null) own.put(k, o = new double[]{d, i, Double.MAX_VALUE, -Double.MAX_VALUE});
                    else if (d < o[0]) { o[0] = d; o[1] = i; }
                    // on a slope the line crosses a whole level inside one column: its formation follows the lowest point over it, so the
                    // track never rides a block above its ballast nor sinks into it
                    if (x == cx && z == cz) { o[2] = Math.min(o[2], c[1]); o[3] = Math.max(o[3], c[1]); }
                }
        }
        // the line's flags: viaduct where the formation stands more than fillMax over the ground or over water; tunnel where the ground
        // stands more than cutMax over it; a level crossing on a road
        for (double[] c : line) {
            int x = (int) Math.floor(c[0]), z = (int) Math.floor(c[2]), top = (int) Math.floor(c[1]) - 1, gr = t.ground(x, z);
            if (t.road(x, z) != Integer.MIN_VALUE) c[3] = p.overbridge && top - t.road(x, z) >= OVER ? 5 : 4;
            else if (t.wet(x, z) || (top - gr > p.fillMax && !p.mut(RailParams.MUT_NO_BRIDGE)) || (p.townWorks && side(x, z, top)[0] > p.fillMax + SIDE)) c[3] = 1;
            else if (gr - top > p.cutMax) c[3] = 2;
        }
        // arc length along the line; piers spaced evenly along each viaduct (pierEvery apart at most); portals where a tunnel begins or ends
        int n = line.size();
        double[] arc = new double[n];
        for (int i = 1; i < n; i++) arc[i] = arc[i - 1] + Math.hypot(line.get(i)[0] - line.get(i - 1)[0], line.get(i)[2] - line.get(i - 1)[2]);
        // each viaduct run: its ends (abutments) and the pitch of its arches (about ARCH_PITCH, the same all along the run)
        List<Double> portals = new ArrayList<>();
        double[] runA = new double[n], runPitch = new double[n];
        for (int i = 0; i < n; ) {
            if (line.get(i)[3] != 1) { i++; continue; }
            int j = i;
            while (j + 1 < n && line.get(j + 1)[3] == 1) j++;
            int k = Math.max(1, (int) Math.round((arc[j] - arc[i]) / ARCH_PITCH));
            for (int q = i; q <= j; q++) { runA[q] = arc[i]; runPitch[q] = (arc[j] - arc[i]) / k; }
            i = j + 1;
        }
        for (int i = 1; i < n; i++) if ((line.get(i)[3] == 2) != (line.get(i - 1)[3] == 2)) portals.add((arc[i] + arc[i - 1]) / 2);
        int hw = p.halfWidth, clear = p.mut(RailParams.MUT_LOW_CLEARANCE) ? 2 : p.clearance;
        for (Map.Entry<Long, double[]> e : own.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey().intValue();
            double d = e.getValue()[0];
            int i = (int) e.getValue()[1];
            double[] c = line.get(i);
            // the formation's surface to the half block nearest the track's lowest point over the column (a bottom slab on the
            // half): on a slope the track rides at most a quarter block over or into it
            double[] ov = e.getValue();
            double surf = Math.round((ov[2] != Double.MAX_VALUE ? (ov[2] + ov[3]) / 2 : c[1]) * 2) / 2.0;
            boolean half = surf != Math.floor(surf);
            int y = (int) Math.floor(surf) + (half ? 1 : 0), top = (int) Math.floor(surf) - 1, gr = t.ground(x, z), flags = (int) c[3];
            boolean wet = t.wet(x, z);
            int lat = (int) Math.round(d);
            if (flags == 4) {   // a level crossing: the road stays; clear over it
                if (lat <= hw) for (int yy = y; yy <= y + clear; yy++) out.ops.add(new int[]{x, yy, z, RailBuild.CLEAR});
                continue;
            }
            if (flags == 5) {   // CITY-28: a bridge over the road: a stone deck, a brick parapet under a coping, the road kept under it
                if (lat > hw + 1) continue;
                out.ops.add(new int[]{x, top, z, lat <= hw ? RailBuild.DECK : RailBuild.BAND});
                if (half && lat <= hw) out.ops.add(new int[]{x, top + 1, z, RailBuild.BALLAST_SLAB});
                if (lat == hw + 1) { out.ops.add(new int[]{x, y, z, RailBuild.BRICK}); out.ops.add(new int[]{x, y + 1, z, RailBuild.CORNICE}); }
                for (int yy = y + (lat == hw + 1 ? 2 : 0); yy <= y + clear; yy++) out.ops.add(new int[]{x, yy, z, RailBuild.CLEAR});
                continue;
            }
            if (flags == 1) {
                // viaduct (user 11-03 "还是很丑啊 主要是桥墩 和桥"): a Dutch brick arch viaduct. Its deck 7 wide, ballasted, a stone string
                // course along its edges under a brick parapet; piers as wide as the deck and 3 thick on a stone plinth, a stone cap
                // where the arches spring; between them semicircular brick arches, their soffit rounded by upside-down stairs, solid
                // brickwork above to the deck; an abutment at each end.
                if (lat > hw + 1) continue;
                out.ops.add(new int[]{x, top, z, lat <= hw ? (lat <= 1 ? RailBuild.BALLAST : RailBuild.SHOULDER) : RailBuild.BAND});
                if (half && lat <= hw) out.ops.add(new int[]{x, top + 1, z, RailBuild.BALLAST_SLAB});
                // the parapet: a course of brick under a stone coping (solid: it stays one line where a slope steps the deck)
                if (lat == hw + 1) { out.ops.add(new int[]{x, y, z, RailBuild.BRICK}); out.ops.add(new int[]{x, y + 1, z, RailBuild.CORNICE}); }
                for (int yy = y + (lat == hw + 1 ? 2 : 0); yy <= y + clear; yy++) out.ops.add(new int[]{x, yy, z, RailBuild.CLEAR});
                double pitch = runPitch[i], u = arc[i] - runA[i], m = pitch <= 0 ? 0 : u - Math.round(u / pitch) * pitch;   // from the nearest pier
                double r = Math.max(1.5, (pitch - PIER) / 2), fromPier = Math.abs(m);
                int bed = gr;
                if (fromPier <= PIER / 2.0 || pitch < PIER + 3) {   // a pier (or an abutment): down to the ground, plinth and cap
                    int spring = top - 1 - (int) Math.round(r);
                    for (int yy = top - 1; yy > bed; yy--) out.ops.add(new int[]{x, yy, z, yy == spring && fromPier <= PIER / 2.0 - 0.5 ? RailBuild.BAND : RailBuild.BRICK});
                    continue;
                }
                // in an arch: the soffit at distance d from the crown is r - sqrt(r^2 - d^2) under the crown (top - 2)
                double dc = pitch / 2 - fromPier;   // from the arch's crown
                double h = dc >= r ? r : r - Math.sqrt(r * r - dc * dc);
                double soffit = top - 1 - h;
                int low = (int) Math.round(soffit);
                if (low <= bed) { for (int yy = top - 1; yy > bed; yy--) out.ops.add(new int[]{x, yy, z, RailBuild.BRICK}); continue; }
                for (int yy = top - 1; yy > low; yy--) out.ops.add(new int[]{x, yy, z, RailBuild.BRICK});
                // the lowest course: a stair whose low half faces the pier where the soffit steps down, else a full brick
                double dx = (i + 1 < n ? line.get(i + 1)[0] : c[0]) - (i > 0 ? line.get(i - 1)[0] : c[0]), dz = (i + 1 < n ? line.get(i + 1)[2] : c[2]) - (i > 0 ? line.get(i - 1)[2] : c[2]);
                double sg = Math.signum(m == 0 ? 1 : m);   // toward the pier this column is nearer to: back along the line when m > 0
                double fx = -dx * sg, fz = -dz * sg;
                int facing = Math.abs(fx) >= Math.abs(fz) ? (fx > 0 ? 1 : 3) : (fz > 0 ? 2 : 0);
                boolean step = dc > 1.2;   // off the crown the soffit climbs: the stair's low half on the pier's side
                out.ops.add(new int[]{x, low, z, step ? RailBuild.STAIR + facing : RailBuild.BRICK});
                continue;
            }
            double dpo = Double.MAX_VALUE;
            for (double q : portals) dpo = Math.min(dpo, Math.abs(arc[i] - q));
            if (dpo <= 0.8 && lat <= hw + 4) {   // a portal: a headwall across the line, the opening framed, a keystone, a coping
                int head = y + clear + 3;
                for (int yy = top; yy <= head; yy++) {
                    boolean opening = lat <= hw && yy > top && yy <= y + clear && !(lat == hw && yy == y + clear);
                    if (lat <= hw && yy == top) out.ops.add(new int[]{x, yy, z, lat <= 1 ? RailBuild.BALLAST : RailBuild.SHOULDER});   // the formation through it
                    else if (opening) out.ops.add(new int[]{x, yy, z, half && yy == top + 1 ? RailBuild.BALLAST_SLAB : RailBuild.CLEAR});
                    else out.ops.add(new int[]{x, yy, z, lat == 0 && yy == y + clear + 1 ? RailBuild.KEYSTONE : RailBuild.LINING});
                }
                out.ops.add(new int[]{x, head + 1, z, RailBuild.CORNICE});
                continue;
            }
            if (flags == 2) {   // tunnel: lining one out from the formation, a roof at clearance + 1
                if (lat > hw + 1) continue;
                out.ops.add(new int[]{x, top, z, lat <= 1 ? RailBuild.BALLAST : RailBuild.SHOULDER});
                if (half && lat <= hw) out.ops.add(new int[]{x, top + 1, z, RailBuild.BALLAST_SLAB});
                // the way kept clear: clearance blocks over the track block, the roof above them
                if (lat == hw + 1) for (int yy = top; yy <= y + clear + 1; yy++) out.ops.add(new int[]{x, yy, z, RailBuild.LINING});
                else for (int yy = y; yy <= y + clear; yy++) out.ops.add(new int[]{x, yy, z, RailBuild.CLEAR});
                out.ops.add(new int[]{x, y + clear + 1, z, RailBuild.LINING});
                continue;
            }
            if (lat <= hw) {   // the formation
                if (wet) continue;
                for (int yy = gr + 1; yy < top; yy++) out.ops.add(new int[]{x, yy, z, top - yy > 3 ? RailBuild.FILL_DEEP : RailBuild.FILL});
                out.ops.add(new int[]{x, top, z, lat <= 1 ? RailBuild.BALLAST : RailBuild.SHOULDER});
                if (half) out.ops.add(new int[]{x, top + 1, z, RailBuild.BALLAST_SLAB});
                for (int yy = y; yy <= Math.max(gr, y + clear); yy++) out.ops.add(new int[]{x, yy, z, RailBuild.CLEAR});
                continue;
            }
            if (wet) continue;
            // the line's boundary fence where the ground lies level with the formation (no batter there)
            if (lat == hw + 3 && Math.abs(gr - top) <= 1 && flags == 0) { out.ops.add(new int[]{x, gr + 1, z, RailBuild.FENCE}); continue; }
            // batters, 1:1 from the formation's edge down to (or up to) the ground
            int off = lat - hw;
            if (gr < top) {           // embankment
                int bt = top - off;
                if (bt <= gr) continue;
                for (int yy = gr + 1; yy < bt; yy++) out.ops.add(new int[]{x, yy, z, RailBuild.FILL});
                out.ops.add(new int[]{x, bt, z, RailBuild.TOPSOIL});
            } else if (gr > top) {    // cutting
                int bt = top + off;
                if (bt >= gr) continue;
                for (int yy = gr; yy > bt; yy--) out.ops.add(new int[]{x, yy, z, RailBuild.CLEAR});
                out.ops.add(new int[]{x, bt, z, RailBuild.TOPSOIL});
            }
        }
        // overhead line masts (the Dutch lines are electrified): every 30 blocks on the left, a steel post from a footing beside the
        // formation (on a viaduct its deck edge) up to clearance + 1, its arm reaching over the track above the way kept clear
        double nextMast = 30;
        for (int i = 1; i + 1 < n; i++) {
            double[] c = line.get(i);
            if (arc[i] < nextMast) continue;
            nextMast = arc[i] + 30;
            boolean nearPortal = false;
            for (double q : portals) if (Math.abs(arc[i] - q) < 8) nearPortal = true;
            if (c[3] == 2 || c[3] >= 4 || nearPortal) continue;
            double dx = line.get(i + 1)[0] - line.get(i - 1)[0], dz = line.get(i + 1)[2] - line.get(i - 1)[2], l = Math.hypot(dx, dz);
            if (l < 1e-9) continue;
            double nx = -dz / l, nz = dx / l;
            int y = (int) Math.floor(c[1] + SINK);
            int mx = (int) Math.floor(c[0] + nx * (hw + 1.5)), mz = (int) Math.floor(c[2] + nz * (hw + 1.5));
            if (t.wet(mx, mz) && c[3] != 1) continue;
            if (c[3] != 1) out.ops.add(new int[]{mx, y - 1, mz, RailBuild.FILL_DEEP});
            for (int yy = y; yy <= y + clear + 1; yy++) out.ops.add(new int[]{mx, yy, mz, RailBuild.MAST});
            for (double k = 0.5; k <= hw + 1.5; k += 0.5) {
                int ax = (int) Math.floor(c[0] + nx * k), az = (int) Math.floor(c[2] + nz * k);
                if (ax != mx || az != mz) out.ops.add(new int[]{ax, y + clear + 1, az, RailBuild.MAST});
            }
        }
        for (double[] c : line) {
            if (c[3] == 1) out.viaduct++;
            else if (c[3] == 2) out.tunnel++;
            else if (c[3] == 4) out.crossings++;
            else if (c[3] == 5) out.overbridges++;
        }
        out.viaduct /= 2; out.tunnel /= 2; out.crossings /= 2; out.overbridges /= 2;   // the line is sampled every half block
        // ops sorted by column, lowest first (placement order)
        out.ops.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : a[2] != b[2] ? Integer.compare(a[2], b[2]) : Integer.compare(a[1], b[1]));
    }
}
