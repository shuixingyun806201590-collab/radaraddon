package com.yourname.radaraddon.campaign.road;

import java.util.HashMap;

/**
 * Per-cell terrain memo for one planning job: floor, surface and blocked flag at the cell centre, looked up once per cell
 * (a generator probe costs a noise column; the router asks for the same cells for every edge of the zone).
 */
public final class RoadHeights {
    private final RoadTerrain terrain;
    private final int cell;
    private final HashMap<Long, int[]> memo = new HashMap<>();
    private int probes;

    public RoadHeights(RoadTerrain terrain, int cell) {
        this.terrain = terrain;
        this.cell = cell;
    }

    static long key(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xffffffffL);
    }

    public int centre(int c) {
        return c * cell + cell / 2;
    }

    public int cellOf(int block) {
        return Math.floorDiv(block, cell);
    }

    /** [floor, surface, blocked(0/1)] of a cell. */
    public int[] at(int cx, int cz) {
        long k = key(cx, cz);
        int[] v = memo.get(k);
        if (v == null) {
            int x = centre(cx), z = centre(cz);
            probes++;
            v = new int[]{terrain.floor(x, z), terrain.surface(x, z), terrain.blocked(x, z) ? 1 : 0};
            memo.put(k, v);
        }
        return v;
    }

    private final HashMap<Long, int[]> fine = new HashMap<>();

    /** [floor, surface] at an exact column (profile sampling between cell centres). */
    public int[] fine(int x, int z) {
        long k = key(x, z);
        int[] v = fine.get(k);
        if (v == null) {
            probes++;
            v = new int[]{terrain.floor(x, z), terrain.surface(x, z)};
            fine.put(k, v);
        }
        return v;
    }

    public RoadTerrain terrain() {
        return terrain;
    }

    public int probes() {
        return probes;
    }

    public int size() {
        return memo.size();
    }
}
