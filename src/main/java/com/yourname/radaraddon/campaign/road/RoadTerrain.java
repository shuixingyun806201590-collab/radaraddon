package com.yourname.radaraddon.campaign.road;

/**
 * Terrain seen by the road planner (RD-1). Heights follow the heightmap convention: the y of the first free block above the
 * column ({@code floor} ignores water, {@code surface} counts it). Pure interface: the game implements it on generator noise
 * (worker thread) or loaded chunks; the offline checks implement it on synthetic height fields. Never loads a chunk.
 */
public interface RoadTerrain {
    int floor(int x, int z);

    int surface(int x, int z);

    /** Player ground, campaign exclusions, deny zones, fallout: the road never enters. */
    boolean blocked(int x, int z);

    default int waterDepth(int x, int z) {
        return Math.max(0, surface(x, z) - floor(x, z));
    }
}
