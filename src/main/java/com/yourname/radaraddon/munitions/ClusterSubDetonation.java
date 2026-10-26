package com.yourname.radaraddon.munitions;

/** Short-lived world-space child burst; the owning queue is tied to one ServerLevel. */
public final class ClusterSubDetonation implements Comparable<ClusterSubDetonation> {
    final long tick;
    final double x, y, z;
    final boolean blocksAllowed;

    ClusterSubDetonation(long tick, double x, double y, double z, boolean blocksAllowed) {
        this.tick = tick;
        this.x = x;
        this.y = y;
        this.z = z;
        this.blocksAllowed = blocksAllowed;
    }

    @Override public int compareTo(ClusterSubDetonation other) { return Long.compare(tick, other.tick); }
}
