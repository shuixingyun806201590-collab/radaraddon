package com.yourname.radaraddon.client;

/** Cold-release visual age. The server-confirmed launch creates the clock; only a new display frame advances it. */
final class ReleaseAnimationTime {
    private final long received;
    private final double leadTicks;
    private long lastFrame = Long.MIN_VALUE;
    private double age;

    ReleaseAnimationTime(long receivedNanos, int rttMillis, double serverRate) {
        received = receivedNanos;
        // Half RTT converted into server ticks. Only offsets the short local eject animation.
        leadTicks = Math.min(1.5, Math.max(0, rttMillis) * .01 * serverRate);
    }

    double sample(long frameNanos, double rate, int entityAge, int igniteTicks) {
        if (lastFrame == Long.MIN_VALUE) {
            double waitTicks = Math.max(0,frameNanos - received) * 2e-8 * rate;
            // Receiving a tracking packet or first seeing the entity late must never put it back on its rail.
            if (entityAge >= igniteTicks || entityAge > 2 || waitTicks > 2 || waitTicks >= igniteTicks)
                return Double.POSITIVE_INFINITY;
            lastFrame = frameNanos;
        } else if (frameNanos > lastFrame) {
            age += (frameNanos - lastFrame) * 2e-8 * rate;
            lastFrame = frameNanos;
        }
        // Begin on the rail even on a remote server; pay off the estimate at most 0.2 tick per tick.
        return age + Math.min(leadTicks, .2 * age);
    }
}
