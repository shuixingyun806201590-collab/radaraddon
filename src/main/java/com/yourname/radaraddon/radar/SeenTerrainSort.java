package com.yourname.radaraddon.radar;

/**
 * PERF-2: sorts keys ascending and moves each key's height with it (keys unique, as map keys are). Quicksort on the
 * pair of arrays, insertion sort below 16. No boxing, no allocation.
 */
final class SeenTerrainSort {
    private SeenTerrainSort() {}

    static void sort(long[] k, short[] h, int n) {
        quick(k, h, 0, n - 1);
    }

    private static void quick(long[] k, short[] h, int lo, int hi) {
        while (hi - lo > 16) {
            long p = median(k[lo], k[(lo + hi) >>> 1], k[hi]);
            int i = lo, j = hi;
            while (i <= j) {
                while (k[i] < p) i++;
                while (k[j] > p) j--;
                if (i <= j) swap(k, h, i++, j--);
            }
            // recurse into the smaller side, loop on the larger (stack depth stays logarithmic)
            if (j - lo < hi - i) {
                quick(k, h, lo, j);
                lo = i;
            } else {
                quick(k, h, i, hi);
                hi = j;
            }
        }
        for (int i = lo + 1; i <= hi; i++) {
            long kv = k[i];
            short hv = h[i];
            int j = i - 1;
            while (j >= lo && k[j] > kv) {
                k[j + 1] = k[j];
                h[j + 1] = h[j];
                j--;
            }
            k[j + 1] = kv;
            h[j + 1] = hv;
        }
    }

    private static long median(long a, long b, long c) {
        return a < b ? (b < c ? b : Math.max(a, c)) : (a < c ? a : Math.max(b, c));
    }

    private static void swap(long[] k, short[] h, int a, int b) {
        long t = k[a];
        k[a] = k[b];
        k[b] = t;
        short s = h[a];
        h[a] = h[b];
        h[b] = s;
    }
}
