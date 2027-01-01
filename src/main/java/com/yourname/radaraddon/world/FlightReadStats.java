package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;

/** Main server thread only. Totals include successful reads. No retained player references. */
public final class FlightReadStats {
    private static int ready, fallback, deferred, grace, slow, scoped, floorGrace;
    private static long reportAt, worst;
    private FlightReadStats() {}

    public static void biome(boolean available) {
        if (available) ready++; else fallback++;
    }
    public static void fluid(boolean linger) {
        deferred++;
        if (linger) grace++;
    }
    static void floorGrace() {
        floorGrace++;
    }
    public static void finish(long start, boolean passenger) {
        long now = System.nanoTime();
        long elapsed = now - start;
        worst = Math.max(worst, elapsed);
        if (elapsed >= 20_000_000L) {
            slow++;
            if (passenger) scoped++;
        }
        if (now - reportAt < 0) return;
        reportAt = now + 10_000_000_000L;
        if ((ready | fallback | deferred | floorGrace | slow) != 0)
            RadarAddonMod.LOGGER.debug("[FlightReads] biomeReady={} generator={} deferredFluid={} grace={} bodyMaxUs={} bodyOver20={} scopedOver20={} floorGrace={}",
                    ready, fallback, deferred, grace, worst / 1000, slow, scoped, floorGrace);
        worst = ready = fallback = deferred = grace = slow = scoped = floorGrace = 0;
    }
}
