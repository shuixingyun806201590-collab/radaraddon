package com.yourname.radaraddon.debug;

/** Shared only by diagnostic workers. No game thread waits on this gate. */
public final class StallCaptureGate {
    private static boolean busy;
    private static long resume;
    private StallCaptureGate() {}

    public static boolean enter(long now,long elapsed) {
        var vm=Runtime.getRuntime();
        return acquire(now,elapsed,vm.totalMemory()-vm.freeMemory(),vm.maxMemory(),
                com.yourname.radaraddon.dhground.DhGroundMemoryGuard.emergency());
    }

    static synchronized boolean acquire(long now,long elapsed,long used,long max,boolean emergency) {
        if (busy || (resume!=0 && now-resume<0) || elapsed<0 || elapsed>=1_500_000_000L) return false;
        // Capturing a stack may itself have to wait for a stalled JVM.
        if (max>0 && used>=max*(emergency ? .95 : .985)) return false;
        if (emergency && elapsed>=350_000_000L) return false;
        busy=true;
        return true;
    }

    public static synchronized void leave(long start,long now) {
        long cost=now-start;
        long delay=cost>=25_000_000L ? 30_000_000_000L : cost>=5_000_000L ? 3_000_000_000L : 250_000_000L;
        resume=now+delay;
        busy=false;
    }
}
