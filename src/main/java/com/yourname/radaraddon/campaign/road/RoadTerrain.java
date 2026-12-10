package com.yourname.radaraddon.campaign.road;

/**
 * Terrain seen by the road planner (RD-1). Heights follow the heightmap convention: the y of the first free block above the
 * column ({@code floor} ignores water, {@code surface} counts it). Pure interface: the game implements it on generator noise
 * (worker thread) or loaded chunks; the offline checks implement it on synthetic height fields. Never loads a chunk.
 */
public interface RoadTerrain {
    /** Captured fixed component clearances for approach aprons and local branches; never block the saved target itself. */
    default double[][] nodeObstacles() { return new double[0][]; }
    int floor(int x, int z);

    int surface(int x, int z);

    /** Player ground, campaign exclusions, deny zones, fallout: the road never enters. */
    boolean blocked(int x, int z);

    /**
     * {floor, surface} of one column. A generator probe is one noise column for both (RD-2: getBaseColumn ≈ 2.5 ms on vanilla
     * 1.20.1 vs 2 × getBaseHeight ≈ 4.5 ms); the default asks the two heights separately (cheap terrains, loaded chunks).
     */
    default int[] column(int x, int z) {
        return new int[]{floor(x, z), surface(x, z)};
    }

    /** Grid spacing is a sampling-cost hint only; implementations must return the same exact column. */
    default int[] column(int x, int z, int spacing) { return column(x, z); }

    default int waterDepth(int x, int z) {
        return Math.max(0, surface(x, z) - floor(x, z));
    }
}
