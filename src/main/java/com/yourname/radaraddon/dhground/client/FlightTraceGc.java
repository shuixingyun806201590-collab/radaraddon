package com.yourname.radaraddon.dhground.client;

import java.lang.management.GarbageCollectorMXBean;
import java.util.List;

/** Classify once per recording. The old aggregate remains available for CSV consumers.
 * Never interpret a concurrent cycle duration as time spent paused. */
final class FlightTraceGc {
    static final String CSV = "gc_cycle_n,gc_cycle_ms,gc_pause_n,gc_pause_ms";
    static final int WIDTH = 4;
    private final GarbageCollectorMXBean[] beans;
    private final int[] channel;
    private final long[] priorCount, priorMs;
    private final long[] totals = new long[WIDTH];
    private final boolean[] present = new boolean[WIDTH];
    final String names;

    FlightTraceGc(List<GarbageCollectorMXBean> collectors) {
        beans = collectors.toArray(GarbageCollectorMXBean[]::new);
        channel = new int[beans.length];
        priorCount = new long[beans.length];
        priorMs = new long[beans.length];
        StringBuilder labels = new StringBuilder();
        for (int i = 0; i < beans.length; i++) {
            String name = beans[i].getName();
            if (i != 0) labels.append(", ");
            labels.append(name);
            int slot = name.endsWith(" Cycles") ? 0 : name.endsWith(" Pauses") ? 2 : -1;
            channel[i] = slot;
            if (slot >= 0) present[slot] = present[slot + 1] = true;
        }
        names = labels.toString();
        sample(null, 0, 0);
    }

    /** One read per bean metric per boundary. No names, management discovery or iteration objects per frame. */
    void sample(long[] row, int legacy, int split) {
        long events = 0, time = 0;
        for (int j = 0; j < WIDTH; j++) totals[j] = present[j] ? 0 : -1;
        for (int i = 0; i < beans.length; i++) {
            long count = beans[i].getCollectionCount(), ms = beans[i].getCollectionTime();
            long n = priorCount[i] < 0 || count < priorCount[i] ? -1 : count - priorCount[i];
            long t = priorMs[i] < 0 || ms < priorMs[i] ? -1 : ms - priorMs[i];
            priorCount[i] = count;
            priorMs[i] = ms;
            events += Math.max(0, n);
            time += Math.max(0, t);
            int j = channel[i];
            if (j < 0) continue;
            totals[j] = n < 0 || totals[j] < 0 ? -1 : totals[j] + n;
            totals[j + 1] = t < 0 || totals[j + 1] < 0 ? -1 : totals[j + 1] + t;
        }
        if (row != null) {
            row[legacy] = events;
            row[legacy + 1] = time;
            System.arraycopy(totals, 0, row, split, WIDTH);
        }
    }
}
