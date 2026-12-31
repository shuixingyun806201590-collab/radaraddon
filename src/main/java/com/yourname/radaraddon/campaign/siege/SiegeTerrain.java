package com.yourname.radaraddon.campaign.siege;

/** Surface block height in world coordinates. Unknown or wet cells are never candidates. */
@FunctionalInterface
public interface SiegeTerrain {
    int height(int x, int z);

    /** A negative rank keeps a dry cell in the terrain mask but forbids placing a centre on it. */
    default int priority(int x, int z) { return 0; }
}
