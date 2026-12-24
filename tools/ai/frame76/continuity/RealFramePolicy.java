package haihou.frame.continuity;

/** Decisions use real render timestamps only. Generated presents never buy more work. */
final class RealFramePolicy {
    static final int REAL = 0, HISTORY = 1, PRESENT = 2;
    static final int WARM = 0, BELOW = 1, ENOUGH = 2, LIMITED = 3, COOLING = 4, READY = 5;
    private static final long MAX_PAIR = 39_000_000L;
    private long last;
    private int previousId, demand, recovered, misses;
    private boolean active;
    private double credit;
    private int state = WARM;

    static int realInterval(int micros, int multiplier) {
        return (int)((micros + (long)multiplier - 1L) / multiplier);
    }

    int state() { return state; }

    void clear() {
        last = 0;
        demand = recovered = misses = 0;
        state = WARM;
        active = false;
        credit = 0;
    }

    private int stop(int why) {
        active = false;
        state = why;
        demand = recovered = misses = 0;
        credit = 0;
        return REAL;
    }

    int sample(int id, long now, int limit) {
        return sample(id, now, limit, false);
    }

    int sample(int id, long now, int limit, boolean backpressure) {
        if (last != 0 && id == previousId) return REAL;
        long dt = now - last;
        boolean discontinuity = last == 0 || id != previousId + 1 || dt <= 0 || dt > 250_000_000L;
        previousId = id;
        last = now;
        if (discontinuity) return stop(WARM);
        if (backpressure) return stop(COOLING);
        int target = limit > 0 ? Math.min(116, limit) : 116;
        if (target < 60) return stop(LIMITED);

        // A single late image cannot be repaired retroactively. Never bridge
        // a long freeze. Allow one moderately late capture to maintain history.
        if (dt > MAX_PAIR) {
            demand = recovered = 0;
            credit = 0;
            if (!active || dt >= 50_000_000L || ++misses > 1) return stop(BELOW);
            state = BELOW;
            return HISTORY;
        }
        misses = 0;
        // Need at least 15% output headroom under a low user cap. Use a
        // short vote, not the average of the last half second of fast flight.
        long enter = Math.max(14_285_714L, 1_150_000_000L / target);
        long leave = Math.max(12_500_000L, 1_040_000_000L / target);
        demand = ((demand << 1) | (dt >= enter ? 1 : 0)) & 15;
        if (!active) {
            if (dt < enter || Integer.bitCount(demand) < 2) {
                state = dt < enter ? ENOUGH : WARM;
                return REAL;
            }
            active = true;
            state = READY;
            return HISTORY; // establish a consecutive native colour/depth pair
        }
        if (dt < leave) {
            credit = 0;
            if (++recovered >= 4) return stop(ENOUGH);
            state = ENOUGH;
            return HISTORY;
        }
        recovered = 0;
        state = READY;
        // At most one midpoint between real frames. Never carry whole frames
        // of credit over a stall, a camera cut, or a return to native speed.
        credit += Math.min(1, dt * (target / 1.e9) - 1);
        if (credit < .9999999) return HISTORY;
        credit = Math.max(0, credit - 1);
        return PRESENT;
    }

    // Normalized displacement of the far centre and roll. A camera turn
    // can be continuous yet too broad for clean interpolation of silhouettes.
    static boolean safeMotion(double x, double y, double roll, double w, double scale) {
        return w > 0 && x*x + y*y <= .018 * w*w && Math.abs(roll) <= .09
                && scale >= .92 && scale <= 1.08;
    }
}
