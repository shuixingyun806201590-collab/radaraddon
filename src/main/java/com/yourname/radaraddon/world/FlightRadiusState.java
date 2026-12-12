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
        step(tick, enabled, mounted, speed, agl, original, highRadius, lowRadius, highAt, heightBand, slowAt, speedBand, slowTicks, expandTicks, false);
    }

    /**
     * {@code holdExpand}: the last ring is not all delivered yet. Growing then piles the next
     * ring's generation, packets, light and meshing on top of the last (user 12-02 trace: 20 s at 21 fps after a stop,
     * 84 % of slow frames inside a GC). Contraction is never held; the ring interval restarts once the hold ends.
     */
    public void step(long tick, boolean enabled, boolean mounted, double speed, double agl,
                     int original, int highRadius, int lowRadius, double highAt, double heightBand,
                     double slowAt, double speedBand, int slowTicks, int expandTicks, boolean holdExpand) {
        step(tick, enabled, mounted, speed, agl, original, highRadius, lowRadius, highAt, heightBand,
                slowAt, speedBand, slowTicks, expandTicks, holdExpand, false);
    }

    /** Server load slows expansion to one ring per 100 ticks; it cannot veto recovery forever.
     * Undelivered debt inside the current ring still blocks expansion, preserving the send budget. */
    public void step(long tick, boolean enabled, boolean mounted, double speed, double agl,
                     int original, int highRadius, int lowRadius, double highAt, double heightBand,
                     double slowAt, double speedBand, int slowTicks, int expandTicks, boolean holdExpand, boolean busy) {
        if (effective == 0) {
            effective = 2;
            expandedAt = tick;
            flying = false;
        }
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
            if (holdExpand) expandedAt = tick;
            else if (tick - expandedAt >= Math.max(busy ? 100 : 1, expandTicks)) { effective++; expandedAt = tick; }
        } else expandedAt = tick;
    }

    /** Zero means no terrain, including the centre. Reopen the near ring immediately on exit. */
    public void gearUp(long tick) {
        mountedBefore = flying = true;
        dismounted = high = false;
        slowSince = Long.MIN_VALUE;
        expandedAt = tick;
        effective = target = 0;
    }

    public boolean active(int original) { return flying || effective < original; }
}
