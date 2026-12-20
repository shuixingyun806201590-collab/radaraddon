package com.yourname.radaraddon.campaign.siege;

/** One shared gun/AA slot per town. The timer begins when the last aircraft leaves the roster. */
public final class SiegeHeliClock {
    public static final long REST=5*60*20;
    private SiegeHeliClock() {}
    public static long observe(long previous, boolean live, long now) {
        if (live) return -1;
        if (previous == -1) return now + REST;
        return previous > now ? previous : 0;
    }
}
