package com.yourname.radaraddon.client;

/** Timestamped server positions of a single native projectile. Positions are in blocks; velocities in blocks/tick. */
final class NativeFlightSamples {
    private static final int CAPACITY = 8;
    private final FlightPlayout playout = new FlightPlayout(2, 6);
    private final long[] ticks = new long[CAPACITY];
    private final double[] positions = new double[3 * CAPACITY];
    private final double[] scratch = new double[3];
    private int last = -1, count;
    private double latestVx, latestVy, latestVz;
    private double previousTime, rawX, rawY, rawZ, offsetX, offsetY, offsetZ;
    private boolean teleport;
    boolean active;
    double vx, vy, vz;

    long latestTick() { return ticks[last]; }

    void add(long tick, long receiptNanos, double serverRate, double x, double y, double z, double dx, double dy, double dz) {
        if (count > 0 && tick <= ticks[last]) return;
        if (count > 0) {
            long span = tick - ticks[last];
            int i = 3 * last;
            double ex = x - positions[i] - latestVx * span;
            double ey = y - positions[i+1] - latestVy * span;
            double ez = z - positions[i+2] - latestVz * span;
            double limit = Math.max(24, 2 * span * Math.max(length(dx,dy,dz),length(latestVx,latestVy,latestVz)));
            if (span > 40 || length(ex,ey,ez) > limit) {
                // No flight path exists between either side of a server teleport/terrain correction.
                count = 0;
                active = false;
                teleport = true;
                playout.reset();
            }
        }
        playout.observe(tick, receiptNanos, serverRate);
        last = (last + 1) % CAPACITY;
        ticks[last] = tick;
        int i = 3 * last;
        positions[i] = x; positions[i+1] = y; positions[i+2] = z;
        latestVx = dx; latestVy = dy; latestVz = dz;
        count = Math.min(count + 1, CAPACITY);
        if (active && previousTime > ticks[(last + CAPACITY - 1) % CAPACITY]) {
            // Replace an extrapolated interval with evidence without moving its last rendered point.
            evaluate(previousTime, scratch);
            offsetX += rawX - scratch[0]; offsetY += rawY - scratch[1]; offsetZ += rawZ - scratch[2];
            rawX = scratch[0]; rawY = scratch[1]; rawZ = scratch[2];
        }
    }

    /** On takeover, out contains this frame's existing release/vanilla pose. */
    boolean sample(double clock, double[] out, boolean hasPriorPose) {
        double at = playout.sample(clock);
        int oldest = (last + CAPACITY + 1 - count) % CAPACITY;
        if (count == 0 || (!teleport && (count < 2 || at < ticks[oldest]))) return false;
        if (active) at = Math.max(at, previousTime);
        evaluate(at, scratch);
        if (!active) {
            boolean align = hasPriorPose && !teleport;
            offsetX = align ? out[0] - scratch[0] : 0;
            offsetY = align ? out[1] - scratch[1] : 0;
            offsetZ = align ? out[2] - scratch[2] : 0;
            active = true;
        } else {
            // Pay off a spatial handoff with distance, so even an ahead-of-track rail never makes the model reverse.
            double offset = length(offsetX,offsetY,offsetZ);
            if (offset > 0) {
                double moved = length(scratch[0]-rawX,scratch[1]-rawY,scratch[2]-rawZ);
                double keep = Math.max(0, 1 - .35 * moved / offset);
                if (at >= ticks[last] && vx == 0 && vy == 0 && vz == 0) keep = 0;
                offsetX *= keep; offsetY *= keep; offsetZ *= keep;
            }
        }
        if (count >= 2) teleport = false;
        previousTime = at;
        rawX = scratch[0]; rawY = scratch[1]; rawZ = scratch[2];
        out[0] = rawX + offsetX; out[1] = rawY + offsetY; out[2] = rawZ + offsetZ;
        return true;
    }

    private void evaluate(double at, double[] out) {
        int right = last;
        for (int n = 1; n < count; n++) {
            int left = (right + CAPACITY - 1) % CAPACITY;
            if (at >= ticks[left] || n == count - 1) {
                int a = 3 * left, b = 3 * right;
                long span = ticks[right] - ticks[left];
                vx = (positions[b] - positions[a]) / span;
                vy = (positions[b+1] - positions[a+1]) / span;
                vz = (positions[b+2] - positions[a+2]) / span;
                double ahead = Math.max(0, at - ticks[right]);
                // Follow the measured segment for one missing tick, then taper to a three-tick maximum lead.
                double lead = ahead <= 1 ? ahead : 1 + 2 * (1 - Math.exp(-(ahead - 1) * .5));
                double elapsed = Math.max(0,Math.min(span,at-ticks[left])) + lead;
                out[0] = positions[a] + elapsed * vx;
                out[1] = positions[a+1] + elapsed * vy;
                out[2] = positions[a+2] + elapsed * vz;
                return;
            }
            right = left;
        }
        int i = 3 * last;
        vx = latestVx; vy = latestVy; vz = latestVz;
        out[0] = positions[i]; out[1] = positions[i+1]; out[2] = positions[i+2];
    }

    private static double length(double x,double y,double z) { return Math.sqrt(x*x + y*y + z*z); }
}
