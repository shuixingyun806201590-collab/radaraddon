package com.yourname.radaraddon.gps;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.ArrayList;

/** Allocation at a worker's selection site can stall every client holding or waiting for its monitor. */
public final class GpsIoQueueCheck {
    private static volatile int matches;

    private static void exercise(ArrayList<GpsTileWrite> empty, ArrayList<GpsTileWrite> full) {
        int correct = 0;
        GpsTileWrite first = full.get(0), last = full.get(full.size() - 1);
        for (int i = 0; i < 100_000; i++) {
            synchronized (full) {
                // The head and middle entries are retrying. At 10 the tail is due, at 20 the head wins again.
                if (GpsTileStore.firstDueWrite(empty, 100) == null) correct++;
                if (GpsTileStore.firstDueWrite(full, 5) == null) correct++;
                if (GpsTileStore.firstDueWrite(full, 10) == last) correct++;
                if (GpsTileStore.firstDueWrite(full, 20) == first) correct++;
            }
        }
        matches = correct;
    }

    public static void main(String[] args) {
        ArrayList<GpsTileWrite> empty = new ArrayList<>(), full = new ArrayList<>();
        for (int i = 0; i < GpsTileStore.MAX_WRITES; i++) {
            GpsTileWrite job = new GpsTileWrite(Path.of("tile" + i), null);
            job.retryAt = i == GpsTileStore.MAX_WRITES - 1 ? 10 : 20;
            full.add(job);
        }
        ThreadMXBean meter = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        meter.setThreadAllocatedMemoryEnabled(true);
        long id = Thread.currentThread().getId();
        for (int i = 0; i < 4; i++) {
            meter.getThreadAllocatedBytes(id);
            exercise(empty, full);
        }
        long before = meter.getThreadAllocatedBytes(id);
        exercise(empty, full);
        long bytes = meter.getThreadAllocatedBytes(id) - before;
        if (bytes != 0 || matches != 400_000) throw new AssertionError("bytes=" + bytes + " matches=" + matches);
        System.out.println("PASS 400000 empty, ready, skipped-retry and FIFO selections; 0 bytes allocated");
    }
}
