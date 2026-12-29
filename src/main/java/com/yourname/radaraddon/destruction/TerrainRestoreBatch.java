package com.yourname.radaraddon.destruction;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

final class TerrainRestoreBatch {
    final long chunk;
    final Long2ObjectOpenHashMap<TerrainRestoreCell> rows = new Long2ObjectOpenHashMap<>();
    long checkAt = Long.MAX_VALUE;

    TerrainRestoreBatch(long chunk) { this.chunk = chunk; }
}
