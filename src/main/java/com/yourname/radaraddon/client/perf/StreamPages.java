package com.yourname.radaraddon.client.perf;

/** Classify only the write itself. A busy GL fence is not evidence of a slow mapping. */
final class StreamPages {
    static final int COUNT = 4;
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disablePagePacing");
    private final int[] strikes = new int[COUNT];
    private final long[] retry = new long[COUNT];
    private int mask;
    private long probeAfter;
    private int probeCursor;

    // At least two pages are needed to wrap without overwriting an in-flight draw.
    // With fewer, retry one cold page at a time instead of waiting for all 30 s.
    // The caller must still poll the selected page's fence before writing it.
    int probe(int current, long now) {
        if (Integer.bitCount(mask) < COUNT - 1 || now - probeAfter < 0) return -1;
        for (int i = 0; i < COUNT; i++) {
            int candidate = (probeCursor + i) % COUNT;
            if (candidate != current && parked(candidate, now)) {
                probeCursor = (candidate + 1) % COUNT;
                probeAfter = now + 250_000_000L;
                return candidate;
            }
        }
        return -1;
    }

    boolean parked(int page, long now) {
        return (mask & (1 << page)) != 0 && now - retry[page] < 0;
    }

    int mask() { return mask; }

    void record(int page, int bytes, long start, long end) {
        if (OFF || bytes < (32 << 10)) return;
        // 4.62 MB uploads measured ~0.53 ms vs ~8.84 ms in alternating pairs.
        // Ignore isolated outliers. Retest parked pages after 30 seconds.
        if (end - start > Math.max(100_000L, bytes * 3L / 4)) {
            if (++strikes[page] >= 3) {
                if (Integer.bitCount(mask) == COUNT - 2 && (mask & (1 << page)) == 0)
                    probeAfter = end + 250_000_000L;
                mask |= 1 << page;
                retry[page] = end + 30_000_000_000L;
                strikes[page] = 2;
            }
        } else {
            strikes[page] = 0;
            mask &= ~(1 << page);
        }
    }
}
