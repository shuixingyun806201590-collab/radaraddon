package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import com.yourname.radaraddon.world.BackgroundBudget;
import com.yourname.radaraddon.world.FlightWorkPressure;
import com.yourname.radaraddon.world.TerrainPacing;

import java.lang.management.ManagementFactory;
import java.util.concurrent.locks.LockSupport;

/**
 * One instance per detached planner worker. Charge bytes as well as elapsed
 * time: a road search and a page of block writes have very different costs.
 * Only the detached planner parks. Recheck emergency and interrupts in short steps.
 */
final class CityPlanningSlice implements Runnable {
    private static final long MS = 1_000_000L;
    private com.sun.management.ThreadMXBean counter;
    private long last, baseline = -1, debt;

    CityPlanningSlice() {
        try {
            if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                    && bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled()) counter = bean;
        } catch (RuntimeException | LinkageError unsupported) {
            counter = null; // The elapsed-time budget is always available.
        }
    }

    private long bytes() {
        if (counter == null) return -1;
        try { return counter.getCurrentThreadAllocatedBytes(); }
        catch (RuntimeException | LinkageError unavailable) {
            counter = null;
            return -1;
        }
    }

    // Divide before multiplying whole seconds so a large gap between
    // checkpoints costs its full byte count, even beyond 8 GiB.
    private static long nanos(long bytes, long rate) {
        if (bytes <= 0) return 0;
        long seconds = bytes / rate;
        if (seconds >= Long.MAX_VALUE / 1_000_000_000L) return Long.MAX_VALUE;
        return seconds * 1_000_000_000L + (bytes % rate) * 1_000_000_000L / rate;
    }

    static long charge(long elapsed, long allocated, int pressure, long debt) {
        if (pressure <= 0 || elapsed < 0) return 0;
        long work = Math.min(12 * MS, elapsed) * (pressure >= 2 ? 4 : 2);
        long cost = Math.max(work, nanos(allocated, (pressure >= 2 ? 16L : 256L) << 20));
        long delta = cost - elapsed;
        return delta > Long.MAX_VALUE - debt ? Long.MAX_VALUE : Math.max(0, debt + delta);
    }

    static int heapPressure(long used, long max) {
        return used >= max * .85 ? 2 : used >= max * .72 ? 1 : 0;
    }

    static int heapPressure() {
        Runtime vm = Runtime.getRuntime();
        return heapPressure(vm.totalMemory() - vm.freeMemory(), vm.maxMemory());
    }

    private static int pressure(long now) {
        int level = Math.max(FlightWorkPressure.backgroundLevel(), TerrainPacing.integrated(now));
        level = Math.max(level, heapPressure());
        return level == 0 && TerrainPacing.contended(now) ? 1 : level;
    }

    @Override public void run() {
        if (Thread.currentThread().isInterrupted()) return;
        long now = System.nanoTime();
        boolean emergency = DhGroundMemoryGuard.emergency();
        if (!emergency && last != 0 && now - last < MS) return;
        int level = emergency ? 2 : pressure(now);
        long current = bytes();
        long allocated = baseline < 0 || current < baseline ? 0 : current - baseline;
        baseline = current;
        long elapsed = last == 0 ? 0 : now - last;
        last = now;
        debt = charge(elapsed, allocated, level, debt);
        if (level == 0) return;

        var budget = BackgroundBudget.LIVE;
        long excess = budget.charge(allocated);
        if (excess > 0)
            debt = Math.max(debt, nanos(excess, (budget.band() >= 2 ? 16L : 64L) << 20) - elapsed);

        // A short park bounds response time, not the pause or the byte bill.
        // Guard publishes commit/RAM thresholds with hysteresis, and clears on disconnect.
        while ((emergency || debt > 0) && !Thread.currentThread().isInterrupted()) {
            long step = emergency ? 50 * MS : Math.min(debt, 25 * MS);
            LockSupport.parkNanos(this, step);
            long next = System.nanoTime();
            debt = Math.max(0, debt - (next - last));
            last = next;
            emergency = DhGroundMemoryGuard.emergency();
            if (!emergency && debt > 0 && pressure(next) == 0) debt = 0;
        }
    }
}
