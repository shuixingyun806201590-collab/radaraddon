package com.yourname.radaraddon.munition.terrain;

import java.util.LinkedHashMap;

/** Owned by the server thread. No live chunks or block entities are retained. */
final class TerrainCache {
    final LinkedHashMap<Long, TerrainChunkSnapshot> chunks = new LinkedHashMap<>(32, 0.75f, true);
    long tick = Long.MIN_VALUE;
    int samples;
}
