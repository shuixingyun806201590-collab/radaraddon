package haihou.frame.continuity;

/** One sample per real world render. Neither the presenter nor generated frames count. */
final class RealFramePolicy {
    static final int REAL = 0, HISTORY = 1, PRESENT = 2;
    static final int WARM = 0, BELOW = 1, ENOUGH = 2, LIMITED = 3, COOLING = 4, READY = 5;
    private static final int WINDOW = 32, RECENT = 8;
    private static final long FLOOR = 14_285_715L;
    private final long[] intervals = new long[WINDOW];
    private long last, cooldown, started, sum, recent, excess;
    private int count, cursor, previousId, stalls, retries, clean;
    private boolean active;
    private double credit;
    private int state = WARM;

    static int realInterval(int micros, int multiplier) {
        return (int)((micros + (long)multiplier - 1L) / multiplier);
    }

    int state() { return state; }

    void clear() {
        last = cooldown = sum = recent = excess = 0;
        stalls = count = cursor = retries = clean = 0;
        state = WARM;
        active = false;
        credit = 0;
    }

    private static long startupExcess(long interval) {
        // For startup demand, compare only the sub-20 ms samples with 100 FPS.
        return interval >= 20_000_000L ? interval - 10_000_000L : 0L;
    }

    private void add(long dt) {
        if (count >= RECENT) recent -= intervals[(cursor - RECENT) & (WINDOW - 1)];
        if (count == WINDOW) {
            long old = intervals[cursor];
            sum -= old;
            excess -= startupExcess(old);
            if (old >= 22_000_000L) stalls--;
        } else count++;
        intervals[cursor] = dt;
        cursor = (cursor + 1) & (WINDOW - 1);
        recent += dt;
        sum += dt;
        // A hitch on a fast native stream must not create demand for a cold
        // NGX start. Exclude outliers ONLY for the "already fast enough" check.
        // Keep the unmodified timings for the 70 FPS floor and all exits.
        excess += startupExcess(dt);
        if (dt >= 22_000_000L) stalls++;
    }

    int sample(int id, long now, int limit) {
        return sample(id, now, limit, false);
    }

    int sample(int id, long now, int limit, boolean backpressure) {
        if (last != 0 && id == previousId) return REAL;
        long dt = now - last;
        if (last == 0 || id != previousId + 1 || dt <= 0 || dt > 250_000_000L) {
            clear();
            last = now;
            previousId = id;
            return REAL;
        }
        previousId = id;
        last = now;
        add(dt);
        if (backpressure) {
            if (dt >= 33_000_000L) clean = 0;
            active = false;
            credit = 0;
            state = COOLING;
            return REAL;
        }
        int target = limit > 0 ? Math.min(116, limit) : 116;
        // Exact rolling rate (including slow frames). Single late intervals need
        // not tear down the whole history. Repeated spikes still force a cooldown.
        boolean tooSlow = sum > WINDOW * FLOOR;
        // A queue ramp can make just the short window late. Suppress its
        // midpoints while the rolling rate is still good; do not oscillate NGX.
        boolean delayed = recent > RECENT * 15_500_000L;
        boolean pressure = dt >= 33_000_000L || stalls > 3 || tooSlow;
        boolean enough = active
            ? sum * 103L <= WINDOW * 1_000_000_000L
            : sum - excess <= WINDOW * 10_000_000L;
        // Do not start eight frames after a spike has left the short window
        // but is still biasing the long window. Wait for a full fresh sample.
        if (dt >= 33_000_000L) clean = 0;
        else if (clean < WINDOW) clean++;
        if (active && (pressure || target < 100 || enough)) {
            active = false;
            credit = 0;
            if (pressure) {
                cooldown = now + (500_000_000L << retries);
                retries = Math.min(3, retries + 1);
            } else cooldown = now + 400_000_000L;
        }
        if (!active) {
            if (target < 100) state = LIMITED;
            else if (count < WINDOW) state = WARM;
            else if (pressure || delayed) state = BELOW;
            else if (enough) state = ENOUGH;
            else if (clean < WINDOW || now < cooldown || dt >= 20_000_000L) state = COOLING;
            else {
                active = true;
                started = now;
                state = READY;
                return HISTORY;
            }
            return REAL;
        }
        if (now - started >= 4_000_000_000L) retries = 0;
        state = delayed ? BELOW : READY;
        if (delayed || dt >= 20_000_000L) {
            credit = 0;
            return HISTORY;
        }
        // A frame can buy at most one midpoint. Do not catch up after a stall.
        credit = Math.max(0, Math.min(2, credit + dt * (target / 1.e9) - 1));
        if (credit < 1 || dt < 1.e9 / target) return HISTORY;
        credit -= 1;
        return PRESENT;
    }
}
