package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.world.FlightWorkPressure;
import com.yourname.radaraddon.world.TerrainPacing;

import java.lang.management.ManagementFactory;
import java.util.concurrent.locks.LockSupport;

/**
 * One instance per detached planner worker. Charge bytes as well as elapsed
 * time: a road search and a page of block writes have very different costs.
 * A short upper bound on each pause and on carried debt guarantees progress.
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

    // Target a quarter core and ~96 MiB/s when hot, half a core and
    // ~256 MiB/s in recovery. Neither limit delays a healthy planner.
    static long charge(long elapsed, long allocated, int pressure, long debt) {
        if (pressure <= 0 || elapsed < 0) return 0;
        long work = Math.min(12 * MS, elapsed);
        long bytes = Math.max(0, Math.min(64L << 20, allocated));
        long duration = bytes * 1_000_000_000L / ((pressure >= 2 ? 96L : 256L) << 20);
        return Math.min(120 * MS, Math.max(0, debt + Math.max(work * (pressure >= 2 ? 4 : 2), duration) - elapsed));
    }

    static long streamDebt(long allocated, long elapsed) {
        long bytes = Math.max(0, Math.min(64L << 20, allocated));
        return Math.min(120 * MS, Math.max(0, bytes * 1_000_000_000L / (24L << 20) - elapsed));
    }

    @Override public void run() {
        if (Thread.currentThread().isInterrupted()) return;
        long now = System.nanoTime();
        if (last != 0 && now - last < MS) return;
        int pressure = Math.max(FlightWorkPressure.backgroundLevel(), TerrainPacing.integrated(now));
        if (pressure == 0) {
            Runtime vm = Runtime.getRuntime();
            if (TerrainPacing.contended(now) || vm.totalMemory() - vm.freeMemory() >= vm.maxMemory() * .85) pressure = 1;
        }
        if (pressure == 0) {
            last = now;
            baseline = -1;
            debt = 0;
            return;
        }
        long current = bytes();
        long allocated = baseline < 0 || current < baseline ? 0 : current - baseline;
        baseline = current;
        long elapsed = last == 0 ? 0 : now - last;
        // A parked planner must not count the rest period twice. Use the
        // existing extra headroom outside sustained, heap-tight streaming.
        boolean stream = pressure >= 2 && TerrainPacing.streaming(now);
        debt = charge(elapsed, allocated, pressure, debt);
        if (stream) debt = Math.max(debt, streamDebt(allocated, elapsed));
        var budget = com.yourname.radaraddon.world.BackgroundBudget.LIVE;
        long excess = budget.charge(allocated);
        if (excess > 0) {
            // The normal slice caps debt at 120ms. Apply the same cap when
            // the shared pool runs out, still allowing progress in every slice.
            long rate = (budget.band() >= 2 ? 16L : 64L) << 20;
            long rest = (Math.min(excess,64L<<20) * 1_000_000_000L) / rate - elapsed;
            debt = Math.max(debt,Math.min(120*MS,rest));
        }
        if (debt != 0) {
            long until = now + Math.min((stream ? 80 : 36) * MS, debt);
            long remaining;
            while ((remaining = until - System.nanoTime()) > 0 && !Thread.currentThread().isInterrupted())
                LockSupport.parkNanos(remaining);
        }
        last = System.nanoTime();
        debt = Math.max(0, debt - (last - now));
    }
}
