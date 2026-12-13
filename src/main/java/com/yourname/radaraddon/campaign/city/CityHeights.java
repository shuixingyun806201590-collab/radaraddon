package com.yourname.radaraddon.campaign.city;

import java.util.Set;

/**
 * CITY-3: the real ground of a city's square read once (ground and water per column) plus the columns the virtual run found
 * blocked. The city is planned on this snapshot, and the snapshot is saved with the city, so the same plan comes back after a
 * restart however much has been built since (RD-4: once begun, the plan does not change).
 */
public final class CityHeights implements CityTerrain {
    public final int x0, z0, size, sea;
    public final int[] ground, water;
    private final CityCellSet blockedCells = new CityCellSet();
    public final Set<Long> blocked = blockedCells;

    public CityHeights(int x0, int z0, int size, int sea) {
        this.x0 = x0;
        this.z0 = z0;
        this.size = size;
        this.sea = sea;
        this.ground = new int[size * size];
        this.water = new int[size * size];
        java.util.Arrays.fill(water, Integer.MIN_VALUE);
    }

    public CityHeights(int x0, int z0, int size, int sea, int[] ground, int[] water) {
        this.x0 = x0;
        this.z0 = z0;
        this.size = size;
        this.sea = sea;
        this.ground = ground;
        this.water = water;
    }

    /** Square round a city of {@code radius} with room for the entry slack and the blending round it. */
    public static int span(int radius) {
        return 2 * (radius + CityPlanner.ENTRY_SLACK + 16) + 1;
    }

    public void set(int x, int z, int g, int w) {
        int i = index(x, z);
        if (i < 0) return;
        ground[i] = g;
        water[i] = w;
    }

    private int index(int x, int z) {
        int i = x - x0, j = z - z0;
        return i < 0 || j < 0 || i >= size || j >= size ? -1 : i * size + j;
    }

    private int clampIndex(int x, int z) {
        int i = Math.max(0, Math.min(size - 1, x - x0)), j = Math.max(0, Math.min(size - 1, z - z0));
        return i * size + j;
    }

    @Override public int ground(int x, int z) { return ground[clampIndex(x, z)]; }

    @Override public int water(int x, int z) { return water[clampIndex(x, z)]; }

    @Override public int seaLevel() { return sea; }

    @Override public boolean blocked(int x, int z) { return blockedCells.contains(CityPlan.cell(x, z)); }

    public void reserveRoad(int x, int z, int pad, int ex, int ez) {
        for (int a=Math.max(x0,x-pad); a<=Math.min(x0+size-1,x+pad); a++)
            for (int b=Math.max(z0,z-pad); b<=Math.min(z0+size-1,z+pad); b++) {
                if (Math.abs(a-ex)<=12 && Math.abs(b-ez)<=12) continue;
                blocked.add(CityPlan.cell(a,b));
            }
    }

    public long[] blockedArray() {
        long[] out = new long[blocked.size()];
        int k = 0;
        for (long c : blocked) out[k++] = c;
        java.util.Arrays.sort(out);
        return out;
    }
}
