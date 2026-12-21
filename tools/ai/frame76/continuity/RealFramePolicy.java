package haihou.frame.continuity;

/** One sample per real world render. Never sample the presenter or generated frames. */
final class RealFramePolicy {
    static final int REAL = 0, HISTORY = 1, PRESENT = 2;
    private static final long FLOOR = 1_000_000_000L / 70;
    private static final int WINDOW = 128;
    private final boolean[] late = new boolean[WINDOW];
    private long last, cooldown, started;
    private int count, previousId, misses, retries;
    private boolean active;
    private double average, credit;

    static int realInterval(int micros, int multiplier) {
        return (int)((micros + (long)multiplier - 1L) / multiplier);
    }

    void clear() {
        last = cooldown = 0;
        misses = count = retries = 0;
        active = false;
        credit = average = 0;
    }

    int sample(int id, long now, int limit) {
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
        int i = count & (WINDOW - 1);
        if (count >= WINDOW && late[i]) misses--;
        late[i] = dt > FLOOR;
        if (late[i]) misses++;
        average = count++ == 0 ? dt : average + (dt - average) * .075;
        int target = limit > 0 ? Math.min(116, limit) : 116;
        boolean pressure = dt >= 22_000_000L || misses > 1 || average > FLOOR;
        if (active && (pressure || target < 100 || average < 1.e9 / 103)) {
            active = false;
            credit = 0;
            if (pressure) {
                retries = Math.min(4, retries + 1);
                cooldown = now + (1_000_000_000L << retries);
            } else cooldown = now + 1_000_000_000L;
        }
        if (!active) {
            // Reserve headroom for dispatch. Above 100 real FPS there is no gap to fill.
            if (count < WINDOW || now < cooldown || pressure || target < 100 ||
                    average > 1.e9 / 82 || average < 1.e9 / 99 || dt > FLOOR) return REAL;
            active = true;
            started = now;
            return HISTORY;
        }
        if (now - started >= 5_000_000_000L) retries = 0;
        // Keep X2 history continuous. Spend at most one midpoint on this real interval.
        // A long frame creates no debt and is never used to catch up later.
        if (dt > FLOOR) {
            credit = 0;
            return HISTORY;
        }
        credit = Math.max(0, credit + dt * (target / 1.e9) - 1);
        if (credit < 1 || dt < 1.e9 / target) return HISTORY;
        credit = Math.min(1, credit - 1);
        return PRESENT;
    }
}
