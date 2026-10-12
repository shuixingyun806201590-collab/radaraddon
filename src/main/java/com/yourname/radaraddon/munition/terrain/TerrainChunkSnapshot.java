package com.yourname.radaraddon.munition.terrain;

/** Conservative occupied-section ceiling observed in a loaded chunk, not generated terrain truth. */
record TerrainChunkSnapshot(long tick, int occupiedCeiling) {}
