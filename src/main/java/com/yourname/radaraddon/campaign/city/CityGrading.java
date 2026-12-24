package com.yourname.radaraddon.campaign.city;

/**
 * CITY-26 (user 11-05, the real-terrain capitals: streets and lots cut into a hill as level shelves, its face left standing 20 and
 * more high: "你可以把山填平了其实 但是我更希望你是把山平缓一点 然后在上面盖有坡度的街道"): the town's ground graded before anything is
 * planned on it - a hill kept as a hill, its slopes eased to at most {@code k} blocks up per block across, so streets climb it and
 * houses stand on it instead of cutting shelves into it.
 * <p>
 * The graded surface is the average of the two envelopes of TK-012: the cut-only one (the highest surface under the ground whose
 * slope is at most k) and the fill-only one (the lowest over it), each a k-Lipschitz function in the 4-neighbour metric, so their
 * average is too; with k at most 1/2 its rounding steps one block at most between neighbours. The ring outside the town's radius
 * stays as it lies and bounds the grade (the slope runs out to it); water is neither graded nor graded across, and the land beside
 * it is kept at the water's surface or above (never dug below it to flood).
 */
public final class CityGrading {
    private static final int[][] FOUR = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private CityGrading() {
    }

    /** The graded ground over the square of half side {@code r + rim} round (cx, cz): a lookup that is the ground as it lies outside it. */
    public static final class Surface {
        public final int x0, z0, n;
        final int[] level;
        /** Columns cut and filled, blocks cut and filled, the deepest cut and highest fill. */
        public long cutCols, fillCols, cut, fill;
        public int maxCut, maxFill;
        /** The puddles and small ponds graded as land (filled to the grade): the planner builds over them as it always has. */
        public final java.util.Set<Long> ponds = new java.util.HashSet<>();

        Surface(int x0, int z0, int n, int[] level) {
            this.x0 = x0; this.z0 = z0; this.n = n; this.level = level;
        }

        /** The graded level at (x, z), or {@code Integer.MIN_VALUE} outside the graded square (the ground as it lies). */
        public int at(int x, int z) {
            int i = x - x0, j = z - z0;
            if (i < 0 || j < 0 || i >= n || j >= n) return Integer.MIN_VALUE;
            return level[i * n + j];
        }
    }

    static final double FAR = 1e9;
    /** The half width of the narrowest feature graded as ground, not as an outlier (pits and spikes narrower are levelled first). */
    static final int OUTLIER = 3;

    /**
     * Grey-scale opening (spikes cut: {@code spikes}, min then max) or closing (pits filled: max then min) over a square of half
     * side r, dry columns only.
     */
    static double[] open(double[] v, boolean[] wet, int n, int r, boolean spikes) {
        double[] a = filter(v, wet, n, r, !spikes);
        return filter(a, wet, n, r, spikes);
    }

    /** The max (or min) over a square of half side r, dry columns only (separable: rows, then columns); wet columns kept as they are. */
    static double[] filter(double[] v, boolean[] wet, int n, int r, boolean max) {
        return filter(v, wet, n, r, max, new double[n * n], new double[n * n]);
    }

    // The horizontal pass completes before any vertical write. Output
    // may alias input, never the row buffer. Buffers belong to one grade.
    private static double[] filter(double[] v, boolean[] wet, int n, int r, boolean max,
                                   double[] row, double[] out) {
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                int c = i * n + j;
                if (wet[c]) { row[c] = v[c]; continue; }
                double b = v[c];
                for (int k = Math.max(0, j - r); k <= Math.min(n - 1, j + r); k++) { int m = i * n + k; if (!wet[m]) b = max ? Math.max(b, v[m]) : Math.min(b, v[m]); }
                row[c] = b;
            }
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                int c = i * n + j;
                if (wet[c]) { out[c] = v[c]; continue; }
                double b = row[c];
                for (int k = Math.max(0, i - r); k <= Math.min(n - 1, i + r); k++) { int m = k * n + j; if (!wet[m]) b = max ? Math.max(b, row[m]) : Math.min(b, row[m]); }
                out[c] = b;
            }
        return out;
    }

    /**
     * Grades the ground within radius r of (cx, cz) to slope k (blocks per block, 4-neighbour), the ring from r to r + rim held as
     * it lies.
     */
    public static Surface grade(CityTerrain t, int cx, int cz, int r, int rim, double k) {
        return grade(t, cx, cz, r, rim, k, 0);
    }

    /**
     * CITY-39 (v45): the depth from which a dry pit narrower than {@code 2 * pits + 1} is filled to its rim before the grade
     * ({@link #grade}'s step 0c); a shallower one is ground as it lies.
     */
    public static final int PIT_DEPTH = 5;

    /** As {@link #grade}, with dry pits and trenches narrower than {@code 2 * pits + 1} and PIT_DEPTH deep filled first (0: none). */
    public static Surface grade(CityTerrain t, int cx, int cz, int r, int rim, double k, int pits) {
        int R = r + rim, n = 2 * R + 1, x0 = cx - R, z0 = cz - R;
        double[] g = new double[n * n];
        boolean[] wet = new boolean[n * n], fixed = new boolean[n * n];
        int[] ground = new int[n * n], water = new int[n * n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                int x = x0 + i, z = z0 + j, c = i * n + j;
                ground[c] = t.ground(x, z);
                water[c] = t.water(x, z);
                wet[c] = water[c] > ground[c];
                fixed[c] = Math.hypot(x - cx, z - cz) > r;
                g[c] = ground[c];
            }
        // 0: a puddle or small pond (CityPlanner.PONDS columns at most, not reaching the edge) is land at its surface - the planner
        // builds over it as land; left out of the grade it stood as a pit in it (a capital's swamp hollows: a street across one on
        // an embankment 20 high)
        Surface s = new Surface(x0, z0, n, new int[n * n]);
        // Every cell enters a given traversal at most once. Keep the visited
        // prefix as the component in BFS order. Reuse for the dry pit pass.
        int[] queue = new int[n * n];
        boolean[] seen = new boolean[n * n];
        for (int c0 = 0; c0 < n * n; c0++) {
            if (!wet[c0] || seen[c0] || t.channel(x0 + c0 / n, z0 + c0 % n)) continue;
            int tail = 0;
            queue[tail++] = c0; seen[c0] = true;
            boolean edge = false;
            for (int head = 0; head < tail; head++) {
                int c = queue[head];
                int i = c / n, j = c % n;
                if (i == 0 || j == 0 || i == n - 1 || j == n - 1) edge = true;
                for (int[] d : FOUR) {
                    int a = i + d[0], b = j + d[1];
                    if (a < 0 || b < 0 || a >= n || b >= n) continue;
                    int m = a * n + b;
                    if (wet[m] && !seen[m]) { seen[m] = true; queue[tail++] = m; }
                }
            }
            if (edge || tail > CityPlanner.PONDS) continue;
            for (int pos = 0; pos < tail; pos++) {
                int c = queue[pos];
                wet[c] = false;
                g[c] = water[c];
                if (!fixed[c]) s.ponds.add(CityPlan.cell(x0 + c / n, z0 + c % n));
            }
        }
        // 0b: narrow pits and spikes (a ravine, a cave's mouth, a column read as a hole) taken out before the envelopes - one deep
        // column drew a cone of cut k per block round it (the checks' river town: a hole at -8 at its rim and a ravine at 41 graded
        // its middle 13 under the river); a pit or spike narrower than 2 * OUTLIER + 1 is filled or cut to its surroundings
        double[] row = new double[n * n], temp = new double[n * n];
        filter(g, wet, n, OUTLIER, false, row, temp);
        filter(temp, wet, n, OUTLIER, true, row, g);
        filter(g, wet, n, OUTLIER, true, row, temp);
        filter(temp, wet, n, OUTLIER, false, row, g);
        // 0c (CITY-39, v45; user 11-14 "这个效果不太行", an island capital half empty): a deep dry pit or trench wider than an outlier
        // and narrower than 2 * pits + 1 - a ravine across the town, a cave's open mouth - filled to its rim (a closing over that
        // square), where it lies PIT_DEPTH and more below it; a shallower hollow stays ground as it lies. Graded as ground, a ravine
        // drew a cone of cut round it: the checks' bay capital, a dry ravine 10 wide and 46 deep, its ground cut 10-17 for a hundred
        // blocks round, the main street left on a bank 6-14 over it, no lot along it
        // - a hollow beside the water is the land going down to it (a shore, a river's bank, a valley's mouth), not a pit: the closing
        // (water not in it) read the strip between a bay and the hill behind as one and raised the shore to the hill (the checks'
        // mc-hills: its great port's shore left high, no quay, no pier). Only what of it lies under the water's surface beside it is
        // filled, up to that surface (the bay capital's dry ravine runs into the bay, its floor 45 under the sea); a hollow with dry
        // land all round is filled to its rim
        if (pits > 0) {
            filter(g, wet, n, pits, true, row, temp);
            double[] closed = filter(temp, wet, n, pits, false, row, temp);
            boolean[] pit = seen;
            for (int c = 0; c < n * n; c++) pit[c] = !wet[c] && closed[c] - g[c] >= PIT_DEPTH;
            for (int c0 = 0; c0 < n * n; c0++) {
                if (!pit[c0]) continue;
                int tail = 0;
                boolean shore = false;
                double low = Double.MAX_VALUE;                  // the lowest water surface beside it
                queue[tail++] = c0; pit[c0] = false;
                for (int head = 0; head < tail; head++) {
                    int c = queue[head];
                    int i = c / n, j = c % n;
                    for (int[] d : FOUR) {
                        int a = i + d[0], b = j + d[1];
                        if (a < 0 || b < 0 || a >= n || b >= n) continue;
                        int m = a * n + b;
                        if (wet[m]) { shore = true; low = Math.min(low, water[m]); }
                        else if (pit[m]) { pit[m] = false; queue[tail++] = m; }
                    }
                }
                for (int pos = 0; pos < tail; pos++) {
                    int c = queue[pos];
                    if (!shore) g[c] = closed[c];
                    else if (g[c] < low) g[c] = Math.min(closed[c], low);
                }
            }
        }
        // 1: the ring held as it lies bounds the town's ground: within k per block of every rim column (a cone from each)
        double[] hi = row, lo = temp;
        for (int c = 0; c < n * n; c++) { hi[c] = fixed[c] && !wet[c] ? g[c] : FAR; lo[c] = fixed[c] && !wet[c] ? g[c] : -FAR; }
        sweep(hi, wet, n, k, true);
        sweep(lo, wet, n, k, false);
        double[] up = hi, dn = lo; // last read of each hi/lo precedes its overwrite
        for (int c = 0; c < n * n; c++) {
            double v = g[c];
            if (!fixed[c] && !wet[c]) {
                if (lo[c] > hi[c]) v = (lo[c] + hi[c]) / 2;
                else v = Math.min(Math.max(v, lo[c]), hi[c]);
            }
            up[c] = wet[c] ? FAR : v;
            dn[c] = wet[c] ? -FAR : v;
        }
        // 2: the cut-only and fill-only envelopes, averaged
        sweep(up, wet, n, k, true);
        sweep(dn, wet, n, k, false);
        int[] level = s.level;
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                int c = i * n + j;
                if (wet[c] || fixed[c]) { level[c] = ground[c]; continue; }
                int v = (int) Math.floor((up[c] + dn[c]) / 2 + 0.5);
                // 3: never below the water beside it (a bank dug under the water's surface floods)
                for (int di = -1; di <= 1; di++)
                    for (int dj = -1; dj <= 1; dj++) {
                        int a = i + di, b = j + dj;
                        if (a < 0 || b < 0 || a >= n || b >= n) continue;
                        int m = a * n + b;
                        if (wet[m]) v = Math.max(v, water[m]);
                    }
                level[c] = v;
                int d = v - ground[c];
                if (d > 0) { s.fillCols++; s.fill += d; s.maxFill = Math.max(s.maxFill, d); }
                else if (d < 0) { s.cutCols++; s.cut -= d; s.maxCut = Math.max(s.maxCut, -d); }
            }
        return s;
    }

    /**
     * CITY-34 (user 11-12 "城市边缘的过渡问题 现在看地图城市是很明显的规整圆形 ... 首都最明显"): once the town is planned on the graded
     * ground, the ground nothing was built on goes back as it lay wherever it can - the grade kept only where the town needs it. The
     * whole disc graded to the radius read on the map as a circle (its slopes eased, its turf, its trees felled) however the town
     * itself lay in it; now the ground the town changes follows what it built.
     * <ul>
     * <li>{@code foot} (the columns the plan writes: streets, lots, gardens, works, the slopes round them) and the ground within
     * {@code near} of them (8-neighbour steps) keep the grade they were planned on - the faces, walls and slopes round what is built
     * were made against it; a pond the grade filled stays land (the planner counted on it);</li>
     * <li>from there the grade is kept on, column by column, as long as it lies {@link #KEEP} blocks or more off the ground as it lay
     * (the cut or fill the town needs runs on until it meets the land);</li>
     * <li>every other dry column inside the radius - where the grade meets the land within a block - keeps its ground as it lay: a hill
     * or a mesa away from the town stays as steep as it is.</li>
     * </ul>
     * Where the two meet the grade (at most a block between neighbours, k at most 1/2) is within a block of the land beside it: a step
     * of 2 at most, never a face. Changes {@code s} in place (its levels and counts); returns the columns given back as they lay.
     */
    public static int release(Surface s, CityTerrain t, java.util.function.LongPredicate foot, int cx, int cz, int r, int near) {
        int n = s.n, x0 = s.x0, z0 = s.z0;
        boolean[] wet = new boolean[n * n], kept = new boolean[n * n], inside = new boolean[n * n];
        int[] ground = new int[n * n];
        int[] dist = new int[n * n];
        java.util.Arrays.fill(dist, Integer.MAX_VALUE);
        int[] q = new int[n * n];
        int tail = 0;
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                int x = x0 + i, z = z0 + j, c = i * n + j;
                long cell = CityPlan.cell(x, z);
                ground[c] = t.ground(x, z);
                boolean pond = !s.ponds.isEmpty() && s.ponds.contains(cell);
                wet[c] = t.water(x, z) > ground[c] && !pond;
                inside[c] = Math.hypot(x - cx, z - cz) <= r;
                if (!wet[c] && (foot.test(cell) || pond)) { kept[c] = true; dist[c] = 0; q[tail++] = c; }
            }
        if (tail == 0) return 0;
        int[][] eight = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        for (int head = 0; head < tail; head++) {                                   // the ground near what is built: as graded
            int c = q[head], i = c / n, j = c % n;
            if (dist[c] >= near) continue;
            for (int[] d : eight) {
                int a = i + d[0], b = j + d[1];
                if (a < 0 || b < 0 || a >= n || b >= n) continue;
                int m = a * n + b;
                if (wet[m] || dist[m] != Integer.MAX_VALUE) continue;
                dist[m] = dist[c] + 1;
                kept[m] = true;
                q[tail++] = m;
            }
        }
        tail = 0;
        for (int c = 0; c < n * n; c++) if (kept[c]) q[tail++] = c;
        for (int head = 0; head < tail; head++) {                                   // and on while the grade is KEEP or more off the land
            int c = q[head], i = c / n, j = c % n;
            for (int[] d : FOUR) {
                int a = i + d[0], b = j + d[1];
                if (a < 0 || b < 0 || a >= n || b >= n) continue;
                int m = a * n + b;
                if (wet[m] || kept[m] || !inside[m] || Math.abs(s.level[m] - ground[m]) < KEEP) continue;
                kept[m] = true;
                q[tail++] = m;
            }
        }
        int given = 0;
        s.cutCols = s.fillCols = s.cut = s.fill = 0;
        s.maxCut = s.maxFill = 0;
        for (int c = 0; c < n * n; c++) {
            if (!wet[c] && !kept[c] && s.level[c] != ground[c]) { s.level[c] = ground[c]; given++; }
            int d = s.level[c] - ground[c];
            if (d > 0) { s.fillCols++; s.fill += d; s.maxFill = Math.max(s.maxFill, d); }
            else if (d < 0) { s.cutCols++; s.cut -= d; s.maxCut = Math.max(s.maxCut, -d); }
        }
        return given;
    }

    /** CITY-34: the grade is kept on from the town while it lies this far or more off the ground as it lay. */
    public static final int KEEP = 2;

    /**
     * The k-Lipschitz envelope (4-neighbour, over dry columns only): {@code min} with {@code +k} per block when {@code down} (the
     * highest surface at or under the values), else {@code max} with {@code -k}. Raster passes both ways until nothing changes
     * (water between makes one pair of passes inexact).
     */
    static void sweep(double[] v, boolean[] wet, int n, double k, boolean down) {
        for (int pass = 0; pass < 64; pass++) {
            boolean changed = false;
            for (int i = 0; i < n; i++)
                for (int j = 0; j < n; j++) {
                    int c = i * n + j;
                    if (wet[c]) continue;
                    double b = v[c];
                    if (i > 0 && !wet[c - n]) b = down ? Math.min(b, v[c - n] + k) : Math.max(b, v[c - n] - k);
                    if (j > 0 && !wet[c - 1]) b = down ? Math.min(b, v[c - 1] + k) : Math.max(b, v[c - 1] - k);
                    if (b != v[c]) { v[c] = b; changed = true; }
                }
            for (int i = n - 1; i >= 0; i--)
                for (int j = n - 1; j >= 0; j--) {
                    int c = i * n + j;
                    if (wet[c]) continue;
                    double b = v[c];
                    if (i < n - 1 && !wet[c + n]) b = down ? Math.min(b, v[c + n] + k) : Math.max(b, v[c + n] - k);
                    if (j < n - 1 && !wet[c + 1]) b = down ? Math.min(b, v[c + 1] + k) : Math.max(b, v[c + 1] - k);
                    if (b != v[c]) { v[c] = b; changed = true; }
                }
            if (!changed) return;
        }
    }
}
