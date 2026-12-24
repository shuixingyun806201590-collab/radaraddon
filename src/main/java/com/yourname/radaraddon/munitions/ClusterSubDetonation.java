package com.yourname.radaraddon.munitions;

/** Server-owned falling bomblet; tick is the next simulation step, never a detonation deadline. */
public final class ClusterSubDetonation implements Comparable<ClusterSubDetonation> {
    long tick;
    double x, y, z, vx, vy, vz;
    int age;
    // Only a child that meets missing terrain owns a ticket. Never reuse the parent's identity.
    java.util.UUID lease;
    long nextLease;
    int waiting;
    net.minecraft.world.phys.Vec3 contact;
    final boolean blocksAllowed;
    final long launchShip;

    ClusterSubDetonation(long tick, double x, double y, double z, boolean blocksAllowed) {
        this(tick, x, y, z, blocksAllowed, 0, -.1, 0, -1);
    }

    ClusterSubDetonation(long tick, double x, double y, double z, boolean blocksAllowed,
                         double vx, double vy, double vz, long launchShip) {
        this.tick = tick; this.x = x; this.y = y; this.z = z;
        this.blocksAllowed = blocksAllowed;
        this.vx = vx; this.vy = vy; this.vz = vz; this.launchShip = launchShip;
    }

    @Override public int compareTo(ClusterSubDetonation other) { return Long.compare(tick, other.tick); }
}
