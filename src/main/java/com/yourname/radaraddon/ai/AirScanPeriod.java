package com.yourname.radaraddon.ai;

/** Service work only. The first request is synchronous, subsequent ones use a phase per hull. */
public final class AirScanPeriod {
    private AirScanPeriod() {}

    public static boolean due(long now, long previous, long id, int interval) {
        if (now < previous || now - previous >= interval) return true;
        if (now == previous) return false;
        int slot = Math.floorMod(id ^ (id >>> 32), interval);
        // Preserve the interval even when skipped ticks straddle the scheduled slot.
        return Math.floorMod(now - slot, interval) < now - previous;
    }
}
