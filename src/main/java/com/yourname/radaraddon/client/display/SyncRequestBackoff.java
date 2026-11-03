package com.yourname.radaraddon.client.display;

import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * Client sync requests per sensor position (RS-1, 11-03). Both renderers kept ONE "last position" slot, so two or three
 * stale sources drawn in the same frame (three radars on one airframe) alternated and each frame re-sent for all of them;
 * the server answered "[AirborneRadar] sync found no block" for each. Now each position has its own interval: 1.5 s while
 * feeds arrive, doubling up to 60 s while a source never answers, back to 1.5 s the moment a feed comes in.
 * Render thread only; values are {lastRequestMs, intervalMs} (no nested data class, project rule).
 */
public final class SyncRequestBackoff {
    public static final long MIN_MS = 1500L, MAX_MS = 60_000L;
    static final int MAX_ENTRIES = 128;
    private static final Map<BlockPos, long[]> SLOTS = new HashMap<>();

    private SyncRequestBackoff() {}

    /** feedAtMs = when this source's feed last arrived (0 = never). True = send a request now. */
    public static synchronized boolean allow(BlockPos source, long feedAtMs, long now) {
        if (source == null) return false;
        long[] s = SLOTS.get(source);
        if (s == null) {
            if (SLOTS.size() >= MAX_ENTRIES) SLOTS.clear();
            SLOTS.put(source.immutable(), new long[]{now, MIN_MS});
            return true;
        }
        boolean answered = feedAtMs > s[0];      // a feed came in after the last request: the source is alive
        long interval = answered ? MIN_MS : s[1];
        if (now - s[0] < interval) return false;
        s[1] = answered ? MIN_MS : Math.min(MAX_MS, s[1] * 2L);
        s[0] = now;
        return true;
    }
}
