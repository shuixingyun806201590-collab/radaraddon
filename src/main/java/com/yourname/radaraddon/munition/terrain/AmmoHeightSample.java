package com.yourname.radaraddon.munition.terrain;

/** Maximum of a finished 9×9 sample. Approximate base-noise ceiling only. */
public record AmmoHeightSample(int dimensionId, long chunkKey, long generation,
                               int configVersion, int maxHeight) {
}
