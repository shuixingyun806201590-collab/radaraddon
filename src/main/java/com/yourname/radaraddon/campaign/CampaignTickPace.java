package com.yourname.radaraddon.campaign;

/** Observe wall time only. Never change the simulation clock, ticks or physics. */
final class CampaignTickPace {
    private static final long TICK = 50_000_000L;
    private long previous, debt;
    private int skips;

    boolean begin(long now) {
        long elapsed = now - previous;
        boolean reset = previous == 0 || elapsed <= 0 || elapsed > 3_000_000_000L;
        previous = now;
        if (reset) {
            debt = 0;
            skips = 0;
            return false;
        }
        debt = Math.max(0, Math.min(20 * TICK, debt + elapsed - TICK));
        // Do not turn sustained low TPS into a permanent freeze of background work.
        if (debt < TICK || (elapsed >= 35_000_000L && elapsed < 100_000_000L) || skips >= 4) {
            skips = 0;
            return false;
        }
        skips++;
        return true;
    }
}
