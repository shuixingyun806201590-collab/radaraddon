package haihou.frame.continuity;

/** Decisions use real render timestamps only. Generated presents never buy more work. */
final class RealFramePolicy {
    static final int REAL = 0, HISTORY = 1, PRESENT = 2, SKIP = 3;
    static final int WARM = 0, BELOW = 1, ENOUGH = 2, LIMITED = 3, COOLING = 4, READY = 5;
    private static final long MS = 1_000_000L;
    private static final long MAX_PAIR = 39 * MS, MIN_ACTIVE = 1500 * MS;
    // Leave room for the final sample crossing the 5 s reporting boundary.
    private static final long SWITCH_GAP = 5100 * MS;
    private static final long ENTER = 1000 * MS, EXIT = 3000 * MS;
    private static final int WINDOW = 20, STRIKES = 8;
    private final long cooldown;
    private final long[] samples = new long[WINDOW];
    private long last, sum, sinceLow, sinceHigh, started, stopped;
    private int previousId, count, cursor, late, severe, state = WARM;
    private boolean active, cooling, soft, held;
    private long restartDelay;
    private int usable;
    private double credit;

    RealFramePolicy() { this(Integer.getInteger("haihou.frame.cooldownMs", 2500)); }
    RealFramePolicy(int millis) { cooldown = Math.max(2500, millis) * MS; }

    static int realInterval(int micros, int multiplier) {
        return (int)((micros + (long)multiplier - 1L) / multiplier);
    }

    int state() { return state; }
    boolean softSkip() { return soft; }
    boolean cooldownSkip() { return held; }

    // Render thread only. Neither a second cut nor a world unload may erase
    // the restart deadline. A hard event bypasses the minimum ON residence.
    void clear() {
        if (active) {
            stopped(last);
            return;
        }
        last = sinceLow = sinceHigh = sum = 0;
        count = cursor = late = severe = usable = 0;
        soft = held = false;
        credit = 0;
        state = WARM;
    }

    void stopped(long now) {
        active = false;
        cooling = true;
        stopped = now;
        restartDelay = cooldown;
        clear();
        state = COOLING;
    }

    void confirmStop(long now) {
        if (!cooling) stopped(now);
        else stopped = now;
    }

    private void add(long dt) {
        if (count == WINDOW) {
            long old = samples[cursor];
            sum -= old;
            if (old > MAX_PAIR) late--;
        } else count++;
        // One GC pause cannot dominate the next twenty decisions.
        samples[cursor] = Math.min(50 * MS, dt);
        sum += samples[cursor];
        if (dt > MAX_PAIR) late++;
        cursor = (cursor + 1) % WINDOW;
    }

    int sample(int id, long now, int limit) { return sample(id, now, limit, false); }
    int sample(int id, long now, int limit, boolean pressure) {
        return sample(id, now, limit, pressure, true);
    }

    int sample(int id, long now, int limit, boolean pressure, boolean drained) {
        held = soft = false;
        if (last != 0 && id == previousId) return REAL; // ignored by the capture hook
        long dt = now - last;
        boolean gap = last == 0 || id != previousId + 1 || dt <= 0;
        previousId = id;
        if (gap) {
            if (active) stopped(now); else clear();
            last = now;
            return REAL;
        }
        last = now;
        int target = limit > 0 ? Math.min(116, limit) : 116;
        boolean bad = pressure || dt > MAX_PAIR;
        add(dt);
        boolean slow = sum > count * Math.round(1.e9 / 68) && sum * target >= count * 1_150_000_000L;
        boolean fast = sum < count * Math.round(1.e9 / 84) || sum * target < count * 1_040_000_000L;

        if (!active) {
            // Cold start tolerates 3 late frames per 11. Restarts must first
            // recover a 20-frame window with at least 90% usable pairs.
            // The clipped mean hides long stalls. Restart the demand timer on
            // a real stall or backpressure, never for one late active frame.
            usable = bad ? 0 : Math.min(4, usable + 1);
            boolean stable = (!cooling || usable == 4) && count == WINDOW && late <= (cooling ? 2 : 6)
                    && sum <= MAX_PAIR * count && !bad;
            if (!slow || target < 60 || pressure || dt >= 80 * MS) sinceLow = 0;
            else if (sinceLow == 0) sinceLow = now;
            boolean demand = sinceLow != 0 && now - sinceLow >= ENTER;
            boolean locked = !drained || (cooling && now - stopped < restartDelay);
            held = locked && demand;
            if (!demand || !stable || locked) {
                state = target < 60 ? LIMITED : locked ? COOLING : !slow ? ENOUGH : late > 2 ? BELOW : WARM;
                return REAL;
            }
            active = true;
            cooling = false;
            started = now;
            state = READY;
            return HISTORY;
        }

        severe = bad ? Math.min(STRIKES, severe + 1) : 0;
        if ((!fast && target >= 60) || bad) sinceHigh = 0;
        else if (sinceHigh == 0) sinceHigh = now;
        boolean recover = sinceHigh != 0 && now - sinceHigh >= EXIT;
        if (severe >= STRIKES || recover) {
            if (now - started >= Math.max(MIN_ACTIVE, SWITCH_GAP)) {
                stopped(now);
                restartDelay = Math.max(cooldown, SWITCH_GAP);
                state = recover ? (target < 60 ? LIMITED : ENOUGH) : BELOW;
                return REAL;
            }
            held = true;
        }
        if (bad || fast || target < 60) {
            credit = 0;
            soft = bad;
            state = bad ? BELOW : target < 60 ? LIMITED : ENOUGH;
            return HISTORY;
        }
        state = READY;
        // No accumulated burst after a transient stall or a fast interval.
        credit += Math.max(0, Math.min(1, dt * (target / 1.e9) - 1));
        if (credit < .9999999) return HISTORY;
        credit = Math.max(0, credit - 1);
        return PRESENT;
    }

    static boolean teleport(double distanceSquared, long elapsed) {
        // 150 m/s already travels 8.1 blocks during one 54 ms hitch.
        double range = Math.max(8, Math.min(128, elapsed * 320.e-9 + 4));
        return distanceSquared >= range * range;
    }

    // Normalized displacement of the far centre and roll. A camera turn
    // can be continuous yet too broad for clean interpolation of silhouettes.
    static boolean safeMotion(double x, double y, double roll, double w, double scale) {
        return w > 0 && x*x + y*y <= .018 * w*w && Math.abs(roll) <= .09
                && scale >= .92 && scale <= 1.08;
    }
}
