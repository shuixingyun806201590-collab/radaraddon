package com.yourname.radaraddon.worldgen.continent;

/**
 * Predicted surface after TERR-2's river-water feature. Noise heightmaps contain the carved bed but not the feature's
 * water, so dry-site and road probes must add that water separately. The guide must belong to the captured overworld;
 * loaded chunk heightmaps always take priority. No world/chunk access and no change to the guide or terrain algorithm.
 */
public final class ContinentSurface {
    public static final int NO_WATER = Integer.MIN_VALUE;
    private static final ThreadLocal<double[]> RIVER = ThreadLocal.withInitial(() -> new double[3]);

    private ContinentSurface() {}

    /** Highest water block, exactly as ContinentRiverWaterFeature; the bank and channel boundary are dry. */
    public static int riverWater(ContinentGuide guide, int x, int z) {
        if (guide == null || !guide.nearRiver(x, z)) return NO_WATER;
        double[] r = RIVER.get();
        if (!guide.river(x, z, r) || r[0] >= r[1] / 2) return NO_WATER;
        return (int) Math.floor(Math.max(63, r[2]));
    }

    /** First free y above the predicted surface, preserving the generator's taller blocks and its +1 height convention. */
    public static int height(ContinentGuide guide, int x, int z, int generatorSurface) {
        int water = riverWater(guide, x, z);
        return water == NO_WATER ? generatorSurface : Math.max(generatorSurface, water + 1);
    }
}
