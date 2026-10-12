package com.yourname.radaraddon.munition.terrain;

/** Pending identity. Chunk keys repeat across dimensions. */
record AmmoHeightKey(int dimensionId, long chunkKey, long generation) {
}
