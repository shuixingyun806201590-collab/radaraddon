package com.yourname.radaraddon.mixin;

import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.Map;

/** Read-only access to the existing per-noise-chunk wrapper cache. */
public interface NoiseChunkWrappedAccess {
    Map<DensityFunction, DensityFunction> radaraddon$wrapped();
}
