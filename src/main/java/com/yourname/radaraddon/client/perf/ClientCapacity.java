package com.yourname.radaraddon.client.perf;

/** Conservative process-local ceilings, not an estimate of dedicated GPU memory. */
public final class ClientCapacity {
    private static final int CORES = Runtime.getRuntime().availableProcessors();
    private static final long HEAP = Runtime.getRuntime().maxMemory() >> 20;
    static final int PAGE = page(CORES, HEAP);
    static final long CACHE = 4L * PAGE;
    // Sample heap headroom once per second; do not try to reconfigure the collector.
    private static long next;
    private static boolean tight;
    private ClientCapacity() {}

    static boolean tight() { return tight; }

    static void update(long now) {
        if (next != 0 && now - next < 0) return;
        next = now + 1_000_000_000L;
        Runtime vm = Runtime.getRuntime();
        tight = pressure(tight, vm.totalMemory() - vm.freeMemory(), vm.maxMemory());
    }

    static boolean pressure(boolean current, long used, long limit) {
        return limit > 0 && used >= limit * (current ? 0.76 : 0.88);
    }

    static int page(int cores, long heapMiB) {
        if (cores <= 4 || heapMiB < 4096) return 2 << 20;
        if (cores <= 8 || heapMiB < 8192) return 4 << 20;
        return 8 << 20;
    }
}
