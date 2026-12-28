package com.yourname.radaraddon.dhground;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;

/** Single client writer, optional work only. The integrated server and DH workers
 * read published state without querying the OS, taking locks or loading a client class. */
public final class DhGroundMemoryGuard {
    private static final long SECOND = 1_000_000_000L;
    private static final boolean WINDOWS = System.getProperty("os.name", "").startsWith("Windows");
    private static final Policy policy = new Policy();
    private static volatile int level;
    private static volatile boolean emergency;
    private static long sampled;
    private static long nextSample, slowUntil, nextReport;
    private static boolean unavailable;
    private static com.sun.management.OperatingSystemMXBean os;
    private static boolean poolsChecked;
    private static MemoryPoolMXBean zHeap;
    private static long physical = -1, commit = -1, heap, max;

    private DhGroundMemoryGuard() {}

    static final class Policy {
        private int state;
        private long safeSince;
        private int good, tightSamples;
        private long lastTight;

        int update(long now, long phys, long available, long used, long ceiling) {
            return update(now, phys, available, used, ceiling, false, -1);
        }

        int update(long now, long phys, long available, long used, long ceiling, boolean slow, long afterGc) {
            // ZGC can fill almost the entire heap between cycles. Require independent
            // distress, and never latch critical on the following cycle's high water.
            boolean constrained = low(phys, 2047) || low(available, 4095) || (phys < 0 && available < 0);
            if ((constrained || slow) && ceiling > 0 && used > ceiling * .97
                    && (afterGc < 0 || afterGc > ceiling * .97)) {
                tightSamples = tightSamples == 0 || now <= lastTight || now - lastTight > 2 * SECOND
                        ? 1 : Math.min(6, tightSamples + 1);
                lastTight = now;
            } else tightSamples = 0;
            // Six half-second samples outlast the two-second hold from one slow frame.
            boolean saturated = tightSamples >= (constrained ? 3 : 6);
            boolean heapHigh = ceiling > 0 && used >= ceiling * .93
                    && (afterGc < 0 || afterGc >= ceiling * .85 || slow);
            int demand = low(phys, 1024) || low(available, 2048) || saturated ? 2
                    : low(phys, 2048) || low(available, 5120) || heapHigh ? 1 : 0;
            if (demand >= state || low(phys, state == 2 ? 1536 : 2560)
                    || low(available, state == 2 ? 3072 : 6144)) {
                state = Math.max(demand, state);
                good = 0;
            } else {
                if (good++ == 0) safeSince = now;
                // A long stall is not evidence of recovery. Require several real samples.
                if (good >= 5 && now - safeSince >= 3 * SECOND) { state--; good = 0; }
            }
            return state;
        }

        private static boolean low(long measured, long threshold) { return measured >= 0 && measured <= threshold; }
        void reset() { state = good = tightSamples = 0; lastTight = 0; }
    }

    /** Only the sampling thread queries MXBeans. Missing pool data falls back to the
     * sustained heap + OS/slow-frame test, including on non-ZGC JVMs. */
    private static long zHeapAfterGc() {
        try {
            if (!poolsChecked) {
                poolsChecked = true;
                for (var pool : ManagementFactory.getMemoryPoolMXBeans())
                    if ("ZHeap".equals(pool.getName())) { zHeap = pool; break; }
            }
            if (zHeap != null) {
                var usage = zHeap.getCollectionUsage();
                if (usage != null) return usage.getUsed() >> 20;
            }
        } catch (RuntimeException | LinkageError unsupported) { zHeap = null; }
        return -1;
    }

    /** No allocation on ordinary frame/tick checks. Log transitions and a slow heartbeat under stress. */
    public static boolean tick(long now, long last, long median) {
        if (last >= 150_000_000L || median >= 75_000_000L) slowUntil = now + 2 * SECOND;
        if (sampled != 0 && now - nextSample < 0) return false;
        nextSample = now + SECOND / 2;
        Runtime runtime = Runtime.getRuntime();
        long heap = (runtime.totalMemory() - runtime.freeMemory()) >> 20;
        long max = runtime.maxMemory() >> 20;
        long physical = -1, commit = -1;
        if (!unavailable) {
            try {
                if (os == null) os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
                physical = os.getFreeMemorySize() >> 20;
                // On the target Windows JDK this reports available commit, independently
                // checked against GlobalMemoryStatusEx. A swapless Linux host is not an alarm.
                commit = WINDOWS ? os.getFreeSwapSpaceSize() >> 20 : -1;
            } catch (RuntimeException | LinkageError unsupported) {
                unavailable = true;
                physical = commit = -1;
            }
        }
        long afterGc = max > 0 && heap >= max * .93 ? zHeapAfterGc() : -1;
        return publish(now, physical, commit, heap, max, afterGc);
    }

    static boolean publish(long now, long freeRam, long freeCommit, long used, long ceiling) {
        return publish(now, freeRam, freeCommit, used, ceiling, -1);
    }

    private static boolean publish(long now, long freeRam, long freeCommit, long used, long ceiling, long afterGc) {
        int old = level;
        physical = freeRam;
        commit = freeCommit;
        heap = used;
        max = ceiling;
        level = policy.update(now, freeRam, freeCommit, used, ceiling, slow(now), afterGc);
        // One published value for detached workers, with a larger exit margin.
        emergency = level == 2 && (freeCommit >= 0 && freeCommit <= (emergency ? 1536 : 1024)
                || freeRam >= 0 && freeRam <= (emergency ? 1024 : 640)
                || ceiling > 0 && used >= ceiling * (emergency ? .92 : .97));
        boolean first = sampled == 0;
        sampled = now;
        if (first || old != level || (level != 0 && now - nextReport >= 0)) {
            nextReport = now + 10 * SECOND;
            return true;
        }
        return false;
    }

    public static int pressure() { return level; }
    public static boolean emergency() { return emergency; }
    public static boolean critical() { return level == 2; }
    /** Only the client clipmap can use this floor. Keep all other level-2 gates closed.
     * Sampled on the client thread; never poll the OS from a draw or a worker. */
    public static boolean baseRoom() {
        return !critical() || (physical >= 640 && (commit >= 768 || (!WINDOWS && commit < 0))
                && max - heap >= 1024);
    }

    public static boolean slow(long now) { return slowUntil != 0 && now - slowUntil < 0; }

    public static int previewQuota(int pressure, boolean slow, boolean limited) {
        return pressure != 0 || slow ? 0 : limited ? 1 : 4;
    }

    public static long readSpacing(int pressure, boolean slow, boolean limited) {
        if (pressure == 2) return Long.MAX_VALUE;
        if (slow) return 500_000_000L;
        if (pressure == 1) return 250_000_000L;
        return limited ? 80_000_000L : 0L;
    }

    public static String status() {
        return "level=" + level + " emergency=" + emergency + " freeRamMiB=" + physical + " commitLeftMiB=" + commit
                + " heapMiB=" + heap + "/" + max + " baseRoom=" + baseRoom() + " slow=" + slow(System.nanoTime());
    }

    public static void clear() {
        level = 0;
        emergency = false;
        sampled = slowUntil = nextSample = nextReport = 0;
        policy.reset();
    }
}
