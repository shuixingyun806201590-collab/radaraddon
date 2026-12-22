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
        debt = charge(last == 0 ? 0 : now - last, allocated, pressure, debt);
        if (debt != 0) {
            long until = now + Math.min(36 * MS, debt);
            long remaining;
            while ((remaining = until - System.nanoTime()) > 0 && !Thread.currentThread().isInterrupted())
                LockSupport.parkNanos(remaining);
        }
        last = System.nanoTime();
        debt = Math.max(0, debt - (last - now));
    }
}
