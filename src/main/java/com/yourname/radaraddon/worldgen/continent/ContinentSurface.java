package com.yourname.radaraddon.worldgen.continent;

/**
 * Predicted surface after continent water placement. Noise heightmaps contain the carved bed but not high-level water,
 * so dry-site and road probes add the same planned river/lake water separately. The guide must belong to the captured overworld;
 * loaded chunk heightmaps always take priority. No world/chunk access and no change to the guide or terrain algorithm.
 */
public final class ContinentSurface {
    public static final int NO_WATER = Integer.MIN_VALUE;
    private static final ThreadLocal<double[]> RIVER = ThreadLocal.withInitial(() -> new double[6]);

    private ContinentSurface() {}

    /** Highest water block (legacy name also covers v3 lakes); the bank and channel boundary are dry. */
    public static int riverWater(ContinentGuide guide, int x, int z) {
        if (guide == null || !guide.nearWater(x, z)) return NO_WATER;
        double[] r = RIVER.get();
        if (guide.version >= 3) {
            if (!guide.water(x, z, r) || r[0] >= 0) return NO_WATER;
            return (int) Math.floor(r[2]);
        }
        if (!guide.river(x, z, r) || r[0] >= r[1] / 2) return NO_WATER;
        return (int) Math.floor(Math.max(63, r[2]));
    }

    /** Highest solid bed in a planned river/lake; no access to decorated heightmaps or live chunks. */
    public static int waterBed(ContinentGuide guide, int x, int z) {
        if (guide == null || !guide.nearWater(x, z)) return NO_WATER;
        double[] r = RIVER.get();
        if (guide.version >= 3) {
            return guide.water(x, z, r) && r[0] < 0 ? (int) Math.floor(r[1]) : NO_WATER;
        }
        return guide.river(x, z, r) && r[0] < r[1] / 2
                ? (int) Math.floor(ContinentShaping.bedY(Math.max(63, r[2]), r[1])) : NO_WATER;
    }

    /** First free y above the predicted surface, preserving the generator's taller blocks and its +1 height convention. */
    public static int height(ContinentGuide guide, int x, int z, int generatorSurface) {
        int water = riverWater(guide, x, z);
        return water == NO_WATER ? generatorSurface : Math.max(generatorSurface, water + 1);
    }
}
