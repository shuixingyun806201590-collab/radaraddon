package com.yourname.radaraddon.campaign.road;

import java.util.HashMap;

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
        final HashMap<Long, int[]> memo = new HashMap<>();
        volatile int probes;
        volatile long probeNanos;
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
        long k = key(x, z);
        int[] v = columns.memo.get(k);
        if (v == null) {
            long t0 = System.nanoTime();
            if (p != null && p.mut(RoadParams.MUT_SPLIT_COLUMN)) { columns.probes++; v = new int[]{terrain.floor(x, z), terrain.surface(x, z)}; }
            else v = terrain.column(x, z);
            columns.probeNanos += System.nanoTime() - t0;
            columns.probes++;
            columns.memo.put(k, v);
        }
        return v;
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
