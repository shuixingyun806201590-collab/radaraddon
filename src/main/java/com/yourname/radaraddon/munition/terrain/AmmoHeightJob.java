package com.yourname.radaraddon.munition.terrain;

/** Worker input. There is no world reference. */
public record AmmoHeightJob(int dimensionId, long chunkKey, int chunkX, int chunkZ,
                            long generation, int configVersion, AmmoHeightColumn column) {
}
