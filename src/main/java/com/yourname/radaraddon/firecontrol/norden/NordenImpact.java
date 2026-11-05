package com.yourname.radaraddon.firecontrol.norden;

/**
 * Where and when a bomb lands (NB-1): world point on the target plane, time of fall from the release tick (ticks, fractional),
 * velocity at impact (blocks/tick). Immutable; top-level type.
 */
public final class NordenImpact {
    public final double x, y, z, ticks, vx, vy, vz;
    /** A cluster canister that opened in the air here (CCIP-1 / CLU-1), not a ground impact. */
    public final boolean burst;

    public NordenImpact(double x, double y, double z, double ticks, double vx, double vy, double vz) {
        this(x, y, z, ticks, vx, vy, vz, false);
    }

    public NordenImpact(double x, double y, double z, double ticks, double vx, double vy, double vz, boolean burst) {
        this.x = x; this.y = y; this.z = z; this.ticks = ticks; this.vx = vx; this.vy = vy; this.vz = vz; this.burst = burst;
    }

    /** Fall time in seconds. */
    public double seconds() { return ticks / 20.0; }

    /** Impact angle below the horizon, degrees. */
    public double fallAngleDeg() { return Math.toDegrees(Math.atan2(-vy, Math.hypot(vx, vz))); }
}
