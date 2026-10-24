package com.yourname.radaraddon.campaign.client;

/**
 * One incoming group shown at the screen edge (top-level: render-path data). Position is in the world, moving at a
 * constant ground velocity until the next update; times in seconds of Util.getMillis().
 */
final class ContestIncoming {
    static final int FIGHTER = 0, HELI = 1, BOMBER = 2, TRANSPORT = 3;
    final int kind;
    int count;
    double x, z, vx, vz, at, until;
    final double start;

    ContestIncoming(int kind, int count, double x, double z, double vx, double vz, double now, double lifeS) {
        this.kind = kind;
        this.count = count;
        this.start = now;
        set(x, z, vx, vz, now, lifeS);
    }

    void set(double x, double z, double vx, double vz, double now, double lifeS) {
        this.x = x; this.z = z; this.vx = vx; this.vz = vz; this.at = now; this.until = now + lifeS;
    }

    double xAt(double now) { return x + vx * (now - at); }
    double zAt(double now) { return z + vz * (now - at); }
}
