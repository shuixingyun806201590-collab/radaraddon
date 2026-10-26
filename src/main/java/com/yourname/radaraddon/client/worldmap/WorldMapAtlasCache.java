package com.yourname.radaraddon.client.worldmap;

/** Full patch retained so a resident-tile eviction can be repaired without a new server payload. */
final class WorldMapAtlasCache {
    final long revision;
    long checkedAt, queuedAt;
    final int[] colors;
    final short[] heights;
    final byte[] quality;
    WorldMapAtlasCache(long revision, long checkedAt, int[] colors, short[] heights, byte[] quality) {
        this.revision = revision;
        this.checkedAt = checkedAt;
        this.colors = colors.clone();
        this.heights = heights.clone();
        this.quality = quality.clone();
    }
}
