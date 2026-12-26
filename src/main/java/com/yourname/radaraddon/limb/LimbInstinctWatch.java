package com.yourname.radaraddon.limb;

/** Server-thread leases for the two idle arms that may notice a nearby target. */
final class LimbInstinctWatch {
    static final int SCAN_EVERY = 5;
    private final long[] owner = new long[2], seen = {Long.MIN_VALUE, Long.MIN_VALUE};
    private long scanned = Long.MIN_VALUE;
    private int arrivals, scanner, next;
    long touched;
    int target = -1;

    boolean sample(long now) {
        if (touched != now) {
            // Rotate the origin after misses so far-away arms on the same hull
            // are eventually heard. Keep the winning side while it has a target.
            next = (scanner + (target == -1 ? 1 : 0)) % Math.max(1, arrivals);
            arrivals = 0;
            touched = now;
        }
        int index = arrivals++;
        if (scanned <= now && now < scanned + SCAN_EVERY) return false;
        if (index < next && now == scanned + SCAN_EVERY) return false;
        scanned = now;
        scanner = index;
        return true;
    }

    int claim(long arm, long now) {
        for (int i = 0; i < seen.length; i++) {
            if (owner[i] == arm && seen[i] >= now - 1 && seen[i] <= now) {
                seen[i] = now;
                return i;
            }
        }
        for (int i = 0; i < seen.length; i++) {
            if (seen[i] < now - 1 || seen[i] > now) {
                seen[i] = now;
                owner[i] = arm;
                return i;
            }
        }
        return -1;
    }
}
