package com.yourname.radaraddon.world;

/** CHUNK-R1 policy, independent of Minecraft and wall-clock time. */
public final class FlightRadiusState {
    public int effective, target;
    public boolean flying, high;
    private boolean mountedBefore, dismounted;
    private long slowSince = Long.MIN_VALUE, expandedAt;

    public FlightRadiusState(int original, long tick) {
        effective = target = original;
        expandedAt = tick;
    }

    public void step(long tick, boolean enabled, boolean mounted, double speed, double agl,
                     int original, int highRadius, int lowRadius, double highAt, double heightBand,
                     double slowAt, double speedBand, int slowTicks, int expandTicks) {
        boolean wasFlying = flying;
        if (mountedBefore && !mounted) dismounted = true;
        if (mounted || speed < slowAt) dismounted = false;
        mountedBefore = mounted;
        if (!enabled || dismounted) {
            flying = high = false;
            slowSince = Long.MIN_VALUE;
        } else {
            if (!flying && speed >= slowAt + speedBand) {
                flying = true;
                slowSince = Long.MIN_VALUE;
            }
            if (flying) {
                if (speed < slowAt) {
                    if (slowSince == Long.MIN_VALUE) slowSince = tick;
                    if (tick - slowSince >= slowTicks) flying = false;
                } else slowSince = Long.MIN_VALUE;
                // No loaded/cached ground: conservatively retain the larger low-flight radius.
                if (!Double.isFinite(agl)) high = false;
                else if (high ? agl < highAt - heightBand : agl > highAt + heightBand) high = !high;
            }
        }
        target = flying ? Math.min(original, Math.max(2, high ? highRadius : lowRadius)) : original;
        if (target < effective) { effective = target; expandedAt = tick; }
        else if (target > effective) {
            if (wasFlying && !flying) expandedAt = tick;
            if (tick - expandedAt >= Math.max(1, expandTicks)) { effective++; expandedAt = tick; }
        } else expandedAt = tick;
    }

    public boolean active(int original) { return flying || effective < original; }
}
