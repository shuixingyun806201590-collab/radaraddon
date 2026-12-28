package com.yourname.radaraddon.client;

/**
 * Per-entity presentation time on the shared frame clock. All units except receiptNanos are server ticks.
 * A constant one-way transit time cancels from successive arrivals. Only changes in delivery spacing
 * contribute to jitter; otherwise a stable high-latency connection would be buffered twice.
 */
final class FlightPlayout {
    private final double initialCadence, maximumDelay;
    private long lastTick, lastReceipt;
    private double cadence, jitter, wanted, delay, lastClock, cursor;

    FlightPlayout(double expectedCadence, double maximumDelay) {
        this.initialCadence = expectedCadence;
        this.maximumDelay = maximumDelay;
        reset();
    }

    void reset() {
        lastTick = Long.MIN_VALUE;
        cadence = initialCadence;
        jitter = 0;
        delay = wanted = Math.min(initialCadence, maximumDelay);
        lastClock = Double.NaN;
    }

    void observe(long tick, long receiptNanos, double serverRate) {
        if (tick <= lastTick) return;
        if (lastTick != Long.MIN_VALUE) {
            long span = tick - lastTick;
            double received = Math.max(0L, receiptNanos-lastReceipt) * 2e-8 * serverRate;
            // Coalesced arrivals and late packets both count. Limit the effect of a single long outage.
            double spacingError = Math.min(maximumDelay, Math.abs(received - span));
            jitter += (spacingError - jitter) * (spacingError > jitter ? .45 : .12);
            cadence += (Math.min(maximumDelay, span) - cadence) * .25;
            // A predictable stream needs less than one packet of reserve. Missing samples have a bounded lead.
            wanted = Math.min(maximumDelay, Math.max(.75, cadence - .75) + 1.5 * jitter);
        }
        lastTick = tick;
        lastReceipt = receiptNanos;
    }

    double sample(double clock) {
        if (Double.isNaN(lastClock)) {
            lastClock = clock;
            cursor = clock - delay;
        } else if (clock > lastClock) {
            double step = clock - lastClock;
            // Reserve builds at up to 20% of playback speed and drains at up to 8%, with no time reversal.
            delay += Math.max(-.08 * step, Math.min(.2 * step, wanted - delay));
            cursor = clock - delay;
            lastClock = clock;
        }
        return cursor;
    }

    // Integrate a linear velocity fade, preserving position and velocity continuity at both joins.
    // 250 ms steady, 150 ms braking at 20 TPS; never coast beyond 6.5 ticks of actual travel.
    static double missileLead(double ticks) {
        if (ticks <= 5) return ticks;
        double braking = Math.min(3, ticks - 5);
        return 5 + braking * (1 - braking / 6);
    }

    double delay() { return delay; }
}
