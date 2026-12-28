package com.yourname.radaraddon.campaign.road;

/**
 * Per-job terrain memo: one generator column per distinct (x, z), shared by the coarse grid, the fine grid and the profile
 * samples (cell centres reappear as densified waypoints). A probe costs a noise column (RD-2 measured ≈ 2.5 ms on vanilla
 * 1.20.1), so the planner asks {@link #blocked} — pure polygon / circle math — before it ever asks for heights.
 */
public final class RoadHeights {
    private final RoadTerrain terrain;
    private final int cell;
    private final Columns columns;
    private final RoadParams p;

    /** Column memo shared between the grids of one job. Counters are read by the server thread for /campaign roads status. */
    public static final class Columns {
        final RoadColumnMemo memo = new RoadColumnMemo();
        volatile int probes;
        volatile long probeNanos;
        /**
         * CAMP-PERF B: ns (System.nanoTime) after which no new column is fetched; Long.MAX_VALUE: none. Set by the planner only
         * around a router's step (which takes {@link OutOfTime} back); a fetch that would end past it, by this job's average, is
         * not begun, unless it is the first of the slice (so that a job always gets on).
         */
        long deadline = Long.MAX_VALUE;
        boolean fetchedThisSlice;
    }

    /** A column was needed after the slice's deadline: the router puts back what it was doing; the planner ends the slice. */
    public static final class OutOfTime extends RuntimeException {
        static final OutOfTime ONE = new OutOfTime();

        private OutOfTime() {
            super("road slice out of time", null, false, false);
        }
    }

    /** Planner: fetches after `deadline` are refused (see {@link Columns#deadline}); Long.MAX_VALUE lifts it. */
    public void deadline(long deadline) {
        columns.deadline = deadline;
        columns.fetchedThisSlice = false;
    }

    public RoadHeights(RoadTerrain terrain, int cell) {
        this(terrain, cell, new Columns(), null);
    }

    public RoadHeights(RoadTerrain terrain, int cell, Columns columns, RoadParams p) {
        this.terrain = terrain;
        this.cell = cell;
        this.columns = columns;
        this.p = p;
    }

    /** Same terrain and column memo, another cell size (the coarse corridor grid). */
    public RoadHeights withCell(int cell) {
        return new RoadHeights(terrain, cell, columns, p);
    }

    static long key(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xffffffffL);
    }

    public int cell() {
        return cell;
    }

    public int centre(int c) {
        return c * cell + cell / 2;
    }

    public int cellOf(int block) {
        return Math.floorDiv(block, cell);
    }

    /** No-go cell (outside the zone, exclusion circle, fallout): answered without a generator probe. */
    public boolean blocked(int cx, int cz) {
        return terrain.blocked(centre(cx), centre(cz));
    }

    /** [floor, surface, blocked(0/1)] of a cell centre. */
    public int[] at(int cx, int cz) {
        int x = centre(cx), z = centre(cz);
        int[] c = fine(x, z);
        return new int[]{c[0], c[1], terrain.blocked(x, z) ? 1 : 0};
    }

    /** [floor, surface] at an exact column. */
    public int[] fine(int x, int z) {
        return exact(x, z, cell);
    }

    private int[] exact(int x, int z, int spacing) {
        long k = key(x, z);
        int[] v = columns.memo.get(k);
        if (v == null) {
            long t0 = System.nanoTime();
            if (columns.deadline != Long.MAX_VALUE && columns.fetchedThisSlice) {
                long average = columns.probes == 0 ? 0 : columns.probeNanos / columns.probes;
                if (t0 + average > columns.deadline) throw OutOfTime.ONE;
            }
            columns.fetchedThisSlice = true;
            if (p != null && p.mut(RoadParams.MUT_SPLIT_COLUMN)) { columns.probes++; v = new int[]{terrain.floor(x, z), terrain.surface(x, z)}; }
            else v = terrain.column(x, z, spacing);
            columns.probeNanos += System.nanoTime() - t0;
            columns.probes++;
            columns.memo.put(k, v[0], v[1]);
        }
        return v;
    }

    /**
     * One fine A* search only. Keep the hot set bounded and separate from Columns: a profile,
     * water-span check or later job must never obtain an estimate from fine(), at() or a snapshot.
     * Every other 8-block cell centre is a 16-block lattice point, including at negative coordinates.
     */
    final class Routing {
        private static final int SLOTS = 2048;
        private static final int[] BLOCKED = {0, 0, 1};
        private long[] keys;
        private int[][] values;
        private final int relief, shallow, seaLevel;
        private boolean interpolated;

        Routing(RoadParams params) {
            if (cell != 8) throw new IllegalArgumentException("routing lattice requires 8-block cells");
            if (params == null) params = p != null ? p : new RoadParams();
            // Only an extra exact-sampling margin. Wet/dry tests apply at every surface level.
            seaLevel = params.routeSeaLevel;
            // At or above the design grade over one lattice interval, use exact fine columns.
            relief = Math.min((int) Math.ceil(16 * params.maxGrade) - 1, params.cutLimit);
            shallow = Math.max(2, params.shallowFill);
        }

        boolean interpolated() { return interpolated; }

        int[] at(int cx, int cz) {
            if (keys == null) { // local node approaches disable this cache before taking any steps
                keys = new long[SLOTS];
                values = new int[SLOTS][];
            }
            long key = key(cx, cz);
            int slot = (cx * 541 + cz * 73) & (SLOTS - 1);
            if (keys[slot] == key && values[slot] != null) return values[slot];
            int x = centre(cx), z = centre(cz);
            int[] result = BLOCKED;
            if (!terrain.blocked(x, z)) {
                int[] sample = columns.memo.get(key(x, z));
                if (sample == null) sample = estimate(cx, cz, x, z);
                result = new int[]{sample[0], sample[1], 0};
            }
            // Publish only after all probes succeed. An interrupted slice may retry the same move.
            keys[slot] = key;
            values[slot] = result;
            return result;
        }

        private int[] estimate(int cx, int cz, int x, int z) {
            if (((cx | cz) & 1) == 0) return exact(x, z, 16);
            int x0 = cx & ~1, z0 = cz & ~1;
            int x1 = (cx + 1) & ~1, z1 = (cz + 1) & ~1;
            // All four corners have even indices: at() will consult only the exact memo or the
            // 16-block probe path above. Never probe a corner inside an excluded area.
            int[] a = at(x0, z0), d = at(x1, z1);
            int[] b = x0 == x1 ? a : z0 == z1 ? d : at(x1, z0);
            int[] c = z0 == z1 ? a : x0 == x1 ? d : at(x0, z1);
            if (a == BLOCKED || b == BLOCKED || c == BLOCKED || d == BLOCKED) return fine(x, z);
            int low = Math.min(Math.min(a[0], b[0]), Math.min(c[0], d[0]));
            int high = Math.max(Math.max(a[0], b[0]), Math.max(c[0], d[0]));
            if (high - low > relief || low <= seaLevel + 2 && high >= seaLevel - 2) return fine(x, z);
            boolean dry = a[0] == a[1] && b[0] == b[1] && c[0] == c[1] && d[0] == d[1];
            // Interpolate over level deep water only. Wet/dry boundaries, shallows, different
            // surface levels and invalid columns must retain the generator's actual pair.
            if (!dry && (a[1] != b[1] || a[1] != c[1] || a[1] != d[1] || a[1] - high <= shallow))
                return fine(x, z);
            // Bilinear interpolation specialised to half steps (repeated corners on grid lines).
            int floor = (a[0] + b[0] + c[0] + d[0] + 2) >> 2;
            interpolated = true;
            return new int[]{floor, dry ? floor : a[1]};
        }
    }

    public RoadTerrain terrain() {
        return terrain;
    }

    /** Generator columns fetched so far by this job (all grids). */
    public int probes() {
        return columns.probes;
    }

    public long probeNanos() {
        return columns.probeNanos;
    }

    public int size() {
        return columns.memo.size();
    }
}
