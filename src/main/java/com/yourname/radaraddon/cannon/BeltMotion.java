package com.yourname.radaraddon.cannon;

/**
 * Visual history only. Authoritative rounds leave the magazine as soon as the block event
 * arrives. Keep the moving prefix for two ticks (six rounds at 3600 RPM, with room for jitter).
 * All fields are owned by one block entity and dropped with it. No per-frame allocations.
 */
final class BeltMotion {
    private final CannonMagazine magazine;
    private final int volley;
    private final CannonAmmo[] spent = new CannonAmmo[12];
    private final long[] start = new long[spent.length];
    private int count, skipped, queued;
    private long sampleTick, queuedAt;
    private long revision = Long.MIN_VALUE;

    BeltMotion(CannonMagazine magazine, int volley) {
        this.magazine = magazine;
        this.volley = volley;
    }

    boolean snapshot(long now, long version, int pending, int rounds, byte[] belt) {
        if (version <= revision) return false;
        revision = version;
        // Same inventory at trigger release: keep the last cartridges moving into the receiver.
        if (!magazine.matches(rounds, belt)) {
            count = skipped = 0;
            magazine.restore(rounds, belt);
        }
        // A chunk or refill update can be sent before the server drains the block-event queue.
        // Its belt already excludes that volley. Never subtract it from a newly loaded belt.
        queued = pending > 0 && pending <= volley ? pending : 0;
        queuedAt = now;
        return true;
    }

    void fire(long now, int fired) {
        if (fired <= 0 || fired > volley) return;
        boolean included = fired == queued && (queuedAt == Long.MIN_VALUE || now >= queuedAt && now-queuedAt <= 2);
        queued = 0;
        if (included) return;
        trim(now);
        skipped = 0;
        int n = Math.min(fired, magazine.rounds());
        if (n == 0) return;
        if (count+n > spent.length) drop(count+n-spent.length);
        for (int i = 0; i < n; i++) {
            start[count] = now;
            spent[count++] = magazine.consume();
        }
    }

    private void drop(int n) {
        count -= n;
        if (count > 0) {
            System.arraycopy(start, n, start, 0, count);
            System.arraycopy(spent, n, spent, 0, count);
        }
        skipped = 0;
    }

    private void trim(long now) {
        if (count == 0) return;
        if (now < start[count-1]) {
            // A rewound level clock must not replay an old draw.
            count = skipped = 0;
            return;
        }
        int n = 0;
        while (n < count && now-start[n] >= 2) ++n;
        if (n > 0) drop(n);
    }

    private static double fraction(float partial) {
        return Float.isFinite(partial) ? Math.min(1, Math.max(0, partial)) : 0;
    }

    /**
     * Each round integrates 0 -> 1 -> 0 pitches/tick over two ticks. Neighbouring triangular
     * velocities add to exactly one pitch/tick per firing barrel. Never extrapolate past empty.
     */
    float advance(long now, float partial) {
        trim(now);
        sampleTick = now;
        skipped = 0;
        double phase = 0, f = fraction(partial);
        for (int i = 0; i < count; i++) {
            double t = now - start[i] + f;
            if (t >= 2) ++skipped;
            else phase += t <= 1 ? .5*t*t : 1-.5*(2-t)*(2-t);
        }
        return (float)phase;
    }

    CannonAmmo round(long now, int offset) {
        if (offset < 0) return null;
        trim(now);
        int hidden = sampleTick == now ? skipped : 0;
        int moving = count-hidden;
        return offset < moving ? spent[hidden+offset] : magazine.at(offset-moving);
    }

    /** Tiny transverse movement in pitch units. It cannot reverse the forward feed. */
    float quiver(long now, float partial) {
        if (count == 0) return 0;
        double t = now - start[count-1] + fraction(partial);
        if (!(t > 0 && t < 2)) return 0;
        double decay = 1-.5*t;
        return (float)(.025 * decay * decay * Math.sin(2*Math.PI*t));
    }
}
