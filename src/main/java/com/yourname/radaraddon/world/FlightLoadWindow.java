package com.yourname.radaraddon.world;

/** One server writer. Detect stalls even when neither the render loop nor the
 * tick callback can refresh a lease. Only optional producers read this hint. */
final class FlightLoadWindow {
    private volatile long completed;
    private volatile int tier;
    private int slow, hot, good;
    private long nextHeap, tierSince;

    // Only speculative sampling uses this fraction. Keep a minimum of five simulation
    // ticks at 20 TPS. Urgent samples and the actual swept path are separate callers.
    static double predictionFraction(int tier) {
        return tier >= 2 ? 0.125 : tier == 1 ? 0.5 : 1.0;
    }

    int read(long now) {
        long last = completed;
        if (last == 0) return 0;
        long gap = now - last;
        return gap >= 175_000_000L ? 2 : Math.max(tier, gap >= 95_000_000L ? 1 : 0);
    }

    void finish(long now, long elapsed, int frames, long used, long max) {
        long gap = completed == 0 ? 0 : now - completed;
        if (nextHeap == 0 || now >= nextHeap) {
            nextHeap = now + 250_000_000L;
            // A single peak is common before a young collection.
            boolean tight = max > 0 && used >= max - max / 10;
            hot = tight ? Math.min(5, hot + 1) : Math.max(0, hot - 2);
        }
        boolean late = elapsed >= 42_000_000L || gap >= 65_000_000L;
        slow = Math.max(0, Math.min(8, slow + (late ? 2 : -1)));
        int demand = gap >= 150_000_000L || elapsed >= 85_000_000L || slow >= 6 || hot >= 3
                ? 2 : (slow >= 2 || hot >= 2 ? 1 : 0);
        demand = Math.max(frames, demand);
        if (demand >= tier) {
            tier = demand;
            good = 0;
            tierSince = now;
        } else if (++good >= 20 && now - tierSince >= 1_000_000_000L) {
            // Catch-up ticks may be compressed into a fraction of a second.
            // Require real breathing room before authorizing another burst.
            tier--;
            good = 0;
            tierSince = now;
        }
        completed = now;
    }

    void reset() {
        completed = nextHeap = tierSince = 0;
        tier = slow = hot = good = 0;
    }
}
