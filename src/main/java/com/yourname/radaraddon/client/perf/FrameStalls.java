package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.RadarAddonMod;
import java.lang.management.ManagementFactory;

/** Correlate the same frame, not independent window maxima. No extra fences,
 * flushes or GPU waits. CPU time excludes sleeping and driver waits. */
final class FrameStalls {
    private static final java.lang.management.ThreadMXBean CPU = ManagementFactory.getThreadMXBean();
    private static final boolean ENABLED = CPU.isCurrentThreadCpuTimeSupported() && CPU.isThreadCpuTimeEnabled();
    private static long lastCpu, peak, entity, worst, cpuUs, singleUs, entityUs, meshUs, waitUs, tickAgeUs;
    private static int bytes, kind, fences, maxBytes, maxKind, timeouts, heap, ships, arrivals, packets, over100;
    private FrameStalls() {}

    static void upload(long ns, int size, int path) {
        if (ns > peak) { peak = ns; bytes = size; kind = path; }
    }
    static void entities(long ns) { entity += ns; }
    static void timeout() { fences++; }
    static void arrived() { arrivals++; }

    static void sample(long delta, long mesh, long wait, int vs, long tickStart) {
        long cpu = ENABLED ? CPU.getCurrentThreadCpuTime() : -1;
        if (delta > 100_000_000L) over100++;
        if (delta > worst && delta >= 50_000_000L) {
            worst = delta;
            cpuUs = lastCpu > 0 && cpu >= lastCpu ? (cpu - lastCpu) / 1000 : -1;
            maxKind = kind;
            maxBytes = bytes;
            singleUs = peak / 1000;
            entityUs = entity / 1000;
            meshUs = mesh / 1000;
            waitUs = wait / 1000;
            ships = vs;
            packets = arrivals;
            timeouts = fences;
            tickAgeUs = tickStart == 0 ? 0 : Math.max(0, System.nanoTime() - tickStart) / 1000;
            Runtime vm = Runtime.getRuntime();
            heap = (int)((vm.totalMemory() - vm.freeMemory()) >> 20);
        }
        lastCpu = cpu;
        clear();
    }
    private static void clear() {
        peak = entity = 0;
        kind = bytes = fences = arrivals = 0;
    }
    static void finish(boolean reset) {
        int bypass = UploadBackoff.drain();
        if (worst > 0) RadarAddonMod.LOGGER.info("[FrameStalls] over100={} worstUs={} cpuUs={} heapMiB={} entitiesUs={} meshUs={} meshWaitUs={} shipJobs={} arrivals={} uploadPath={} singleUs={} singleBytes={} fenceTimeouts={} activeTickUs={} windowBypasses={}",
                over100, worst / 1000, cpuUs, heap, entityUs, meshUs, waitUs, ships, packets,
                switch (maxKind) { case 1 -> "plain"; case 2 -> "named"; case 3 -> "stream"; default -> "none"; },
                singleUs, maxBytes, timeouts, tickAgeUs, bypass);
        worst = over100 = 0;
        if (reset) lastCpu = 0;
        clear();
    }
}
