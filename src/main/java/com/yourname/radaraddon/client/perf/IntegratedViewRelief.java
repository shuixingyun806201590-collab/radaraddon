package com.yourname.radaraddon.client.perf;

/**
 * Trim the actual view tickets of a private integrated server, not just its
 * outgoing packets. One controller per server. No queued work or GC requests.
 */
public final class IntegratedViewRelief {
    private static final long SAMPLE = 500_000_000L;
    private int ceiling = Integer.MAX_VALUE;
    private int tight, acute, critical, healthy;
    private long lastSample, lastChange;
    private boolean started;

    public int step(int requested, int simulation, boolean local, long now, long used, long max,
                    boolean emergency) {
        if (!local || max <= 0 || used < 0) {
            ceiling = Integer.MAX_VALUE;
            started = false;
            tight = acute = critical = healthy = 0;
            return requested;
        }
        // A transient high point before a collection is common. Count actual
        // samples and never give recovery credit for a pause or a long tick.
        int floor = Math.min(requested, Math.max(8, simulation + 2));
        if (started && now - lastSample >= 0 && now - lastSample < SAMPLE)
            return Math.min(requested, Math.max(ceiling, floor));
        if (!started || now - lastSample > 3 * SAMPLE || now - lastSample < 0) {
            tight = acute = critical = healthy = 0;
            lastChange = now;
        }
        started = true;
        lastSample = now;
        double ratio = (double) used / max;
        tight = ratio >= .88 ? Math.min(tight + 1, 9) : 0;
        // Native allocations also failed with a heap at just 84%. The
        // published emergency signal covers Windows commit and physical RAM.
        acute = ratio >= .93 || emergency ? Math.min(acute + 1, 5) : 0;
        critical = ratio >= .97 ? Math.min(critical + 1, 3) : 0;
        // Restore intermediate rings after a severe episode, even on a
        // large modpack whose idle heap rarely falls all the way below 85%.
        double release = ceiling < 12 ? .91 : ceiling < 16 ? .89 : .85;
        healthy = !emergency && ratio < release ? Math.min(healthy + 1, 17) : 0;
        int target = critical >= 3 ? 8 : acute >= 5 ? 12 : tight >= 9 ? 16 : Integer.MAX_VALUE;
        int current = Math.max(floor, Math.min(requested, ceiling));
        target = Math.max(floor, target);
        if (target < current && now - lastChange >= (critical >= 3 ? 2 : 4) * SAMPLE) {
            // One change at most per interval. A sudden drop and re-expansion
            // of the entire outer ring can otherwise stall the game itself.
            ceiling = Math.max(target, current - (critical >= 3 ? 4 : 2));
            lastChange = now;
        } else if (healthy >= 17 && now - lastChange >= 16 * SAMPLE) {
            ceiling = current >= requested - 1 ? Integer.MAX_VALUE : current + 1;
            lastChange = now;
        }
        return Math.min(requested, Math.max(floor, ceiling));
    }
}
