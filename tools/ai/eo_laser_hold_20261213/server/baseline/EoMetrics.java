package com.yourname.radaraddon.eo;

/** Bounded rolling server samples; queried on demand, never sorts in the tick path. */
public final class EoMetrics {
    private final long[] nanos = new long[1200];
    private int cursor, count;
    public long measurements, unknown, packets;
    public void sample(long duration) { nanos[cursor++ % nanos.length] = Math.max(0,duration); count = Math.min(nanos.length,count+1); }
    public double percentile(double p) {
        if (count == 0) return 0;
        long[] copy = java.util.Arrays.copyOf(nanos,count); java.util.Arrays.sort(copy);
        return copy[Math.min(count-1, (int)Math.ceil(count*p)-1)] / 1_000_000.0;
    }
}

