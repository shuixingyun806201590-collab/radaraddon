package com.yourname.radaraddon.client.perf;

import java.util.Arrays;
import java.util.Locale;

/** Render-thread intervals. A spark command may be observed on another thread.
 * Flags overlap. Keep the raw intervals in the main report and CSV. */
public final class FlightTraceContext {
    private static volatile long sparkUntil;
    private static long correctionUntil;
    private static boolean paused;
    private FlightTraceContext() {}

    public static void sparkStop() { sparkUntil = System.nanoTime() + 15_000_000_000L; }
    public static void corrected(long now) { correctionUntil = now + 1_500_000_000L; }
    public static void pause(boolean value) { paused |= value; }
    public static void reset() { paused = false; correctionUntil = 0; }

    public static int interval(long start, boolean gap, long flips, long polls) {
        return interval(start, gap, flips == 1 && polls == 1);
    }

    public static int interval(long start, boolean gap, boolean verified) {
        long spark = sparkUntil;
        int bits = (gap ? 1 : 0) | (verified ? 0 : 2) | (paused ? 4 : 0)
                | (correctionUntil != 0 && correctionUntil > start ? 8 : 0)
                | (spark != 0 && spark > start ? 16 : 0);
        paused = false;
        return bits;
    }

    public static final class Summary {
        private final long[] times;
        private final int[] reasons = new int[5];
        private int n, spikes;
        private long elapsed, skipped;
        public Summary(int count) { times = new long[count]; }

        public void add(long ns, int bits) {
            if (bits != 0 || ns <= 0) {
                skipped += Math.max(0, ns);
                for (int i=0; i<5; i++) if ((bits & (1<<i)) != 0) reasons[i]++;
                return;
            }
            times[n++] = ns;
            elapsed += ns;
            if (ns > 100_000_000L) spikes++;
        }

        public String report() {
            String counts = String.format(Locale.ROOT,
                    "context_flags (overlap): gap2s=1 unverified_render=2 paused=4 position_jump32_1.5s=8 spark_stop_15s=16 counts=%s excluded_s=%.3f%n",
                    Arrays.toString(reasons), skipped / 1e9);
            if (n == 0) return counts + "unflagged n=0\n";
            Arrays.sort(times,0,n);
            int k = (n + 99) / 100;
            long tail = 0;
            for (int i=n-k; i<n; i++) tail += times[i];
            return counts + String.format(Locale.ROOT,
                    "unflagged n=%d active_s=%.3f Hz=%.2f low1=%.2f p99_ms=%.3f over100=%d over100_per_min=%.2f%n",
                    n,elapsed/1e9,n*1e9/elapsed,k*1e9/tail,times[(99*n-1)/100]/1e6,spikes,spikes*60e9/elapsed);
        }
    }
}
