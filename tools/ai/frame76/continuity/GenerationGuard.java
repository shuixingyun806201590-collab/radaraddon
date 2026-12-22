package haihou.frame.continuity;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Only optional native X2 work can expire. SR always queues, presents and
 * retires the real image with its original semaphores, even under pressure.
 * The render thread and the generation worker never wait on one another here.
 */
final class GenerationGuard {
    static final GenerationGuard NGX = new GenerationGuard();
    private static final long FRAME = 14_285_715L;
    private static final long RETRY = 500_000_000L;
    private final AtomicLong blockedUntil = new AtomicLong();
    private volatile long dispatchStarted;

    private void backoff(long now, long duration) {
        long old, until = now + duration;
        do {
            old = blockedUntil.get();
            if (old != 0 && old - until >= 0) return;
        } while (!blockedUntil.compareAndSet(old, until));
    }

    void begin(long now) { dispatchStarted = now; }

    // Age out any pending work from a camera or world we just left.
    void cut(long now) { backoff(now, FRAME); }

    void finish(long now, long elapsed) {
        if (elapsed >= FRAME) backoff(now, elapsed >= 50_000_000L ? 4_000_000_000L : RETRY);
        dispatchStarted = 0;
    }

    void enqueueWait(long now, long wait) {
        if (wait >= 4_000_000L) backoff(now, wait >= FRAME ? 2_000_000_000L : RETRY);
    }

    boolean blocked(long now) {
        long start = dispatchStarted;
        if (start != 0 && now - start >= FRAME) backoff(now, RETRY);
        long until = blockedUntil.get();
        return until != 0 && until - now > 0;
    }

    // The worker asks twice, first to reserve batch capacity, then just before
    // allocating Vulkan commands. A rejection must be monotone for this job.
    boolean expired(long issued, long now) {
        long until = blockedUntil.get();
        if (until != 0 && until - issued > 0) return true;
        if (now - issued < FRAME) return false;
        backoff(now, RETRY);
        return true;
    }
}
