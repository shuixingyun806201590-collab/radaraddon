package com.yourname.radaraddon.munition.terrain;

/** Worker input. There is no world reference. */
public record AmmoHeightJob(int dimensionId, long chunkKey, int chunkX, int chunkZ,
                            long generation, int configVersion, AmmoHeightColumn column, boolean speculative) {
    public AmmoHeightJob(int dimensionId, long chunkKey, int chunkX, int chunkZ,
                         long generation, int configVersion, AmmoHeightColumn column) {
        this(dimensionId, chunkKey, chunkX, chunkZ, generation, configVersion, column, false);
    }

    AmmoHeightJob promoted() {
        return speculative ? new AmmoHeightJob(dimensionId, chunkKey, chunkX, chunkZ, generation, configVersion, column) : this;
    }
}
