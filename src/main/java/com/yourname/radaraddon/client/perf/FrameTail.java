package com.yourname.radaraddon.client.perf;

/** Rolling across log boundaries for full seconds, window-local for slowest 1%.
 * RenderTick START intervals, using the same rounding as DhGroundFrameTrace. */
public final class FrameTail {
    private final long[] top = new long[128];
    private long duration;
    private int count, secondCount, misses;
    private double minimum = Double.POSITIVE_INFINITY;

    public void record(long ns) {
        count++;
        if (ns > 1_000_000_000L / 70) misses++;
        duration += ns;
        secondCount++;
        if (duration >= 1_000_000_000L) {
            minimum = Math.min(minimum, secondCount * 1e9 / duration);
            secondCount = 0;
            duration = 0;
        }
        // Insertion into a bounded descending prefix, no per-frame allocations.
        int pos = Math.min(count, top.length) - 1;
        if (count > top.length && ns <= top[pos]) return;
        while (pos > 0 && top[pos - 1] < ns) {
            top[pos] = top[pos - 1];
            pos--;
        }
        top[pos] = ns;
    }

    public double low() {
        int n = Math.max(1, (int)Math.round(count * 0.01));
        if (count == 0 || n > top.length) return -1;
        long sum = 0;
        for (int i = 0; i < n; i++) sum += top[i];
        return n * 1e9 / sum;
    }

    public double minimum() { return Double.isFinite(minimum) ? minimum : -1; }
    public int misses() { return misses; }

    public void reset(boolean discontinuity) {
        count = misses = 0;
        minimum = Double.POSITIVE_INFINITY;
        if (discontinuity) {
            duration = 0;
            secondCount = 0;
        }
    }
}
