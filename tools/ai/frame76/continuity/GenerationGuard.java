package haihou.frame.continuity;

import java.util.concurrent.atomic.AtomicBoolean;

/** One producer, one generation worker, one presenter. Never wait on a GPU from the render hook. */
final class GenerationGuard {
    static final GenerationGuard NGX = new GenerationGuard();
    private static final long FRAME = 14_285_715L, RESET_GAP = 1_500_000_000L;
    private static final class Drain {
        final long after;
        volatile int shown, retired;
        Drain(long now) { after = now; }
    }

    private volatile Drain drain;
    private volatile long dispatchStarted, lastDispatchReset;
    private long lastRequestedReset;
    private final AtomicBoolean pressure = new AtomicBoolean();
    private volatile long failedAt;

    // Late work keeps its history evaluation. Only hide the optional midpoint.
    // A single slow enqueue or evaluation casts at most one vote on the next sample.
    void begin(long now, boolean reset) {
        dispatchStarted = now;
        if (reset) lastDispatchReset = now;
    }

    void finish(long elapsed) {
        if (elapsed >= FRAME) pressure.set(true);
        dispatchStarted = 0;
    }

    void enqueueWait(long wait) { if (wait >= 4_000_000L) pressure.set(true); }

    boolean pressure(long now) {
        long start = dispatchStarted;
        return pressure.getAndSet(false) || (start != 0 && now - start >= FRAME);
    }

    boolean late(long issued, long now) { return now - issued >= FRAME; }

    // Snapshot creation is serialized on the producer. Throttle before SR copies
    // the reset flag into the job. Never silently reuse an invalid camera pair.
    boolean reserveReset(long now) {
        if (!ready(now)) return false;
        lastRequestedReset = now;
        return true;
    }

    void fail(long issued) { failedAt = issued; }
    boolean failed() {
        long failure = failedAt;
        Drain d = drain;
        return failure != 0 && (d == null || failure - d.after > 0);
    }

    // Called once per actual stop. Keep the cutoff even after rearming so a
    // delayed work item cannot switch from rejected to admitted on check #2.
    void cut(long now) {
        drain = new Drain(now);
        pressure.set(false);
    }

    boolean obsolete(long issued) {
        Drain d = drain;
        return failed() || (d != null && issued - d.after <= 0);
    }

    void presented() {
        Drain d = drain;
        if (d != null && d.shown < 3) d.shown++;
    }

    // Called only after SR waited the batch completions and released its fences.
    void retired(long produced) {
        Drain d = drain;
        if (d != null && d.retired < 3 && produced - d.after > 0) d.retired++;
    }

    boolean ready(long now) {
        Drain d = drain;
        long dispatched = lastDispatchReset;
        return !failed() && dispatchStarted == 0 && (d == null || (d.shown >= 3 && d.retired >= 3))
                && (lastRequestedReset == 0 || now - lastRequestedReset >= RESET_GAP)
                && (dispatched == 0 || now - dispatched >= RESET_GAP);
    }
}
