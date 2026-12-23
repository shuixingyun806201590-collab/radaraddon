package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import com.yourname.radaraddon.world.BackgroundBudget;
import java.util.concurrent.locks.LockSupport;
import java.util.function.IntConsumer;

/**
 * One callback for a detached city read. The city executor is serial. Never put
 * this on the file writer, synchronous journal/undo path, or a server thread.
 */
final class CampaignJournalPacer implements IntConsumer {
    private static final long MS = 1_000_000L;
    private static volatile long lastAssembly;
    private long previous, paused;

    static void assembling() {
        lastAssembly = System.nanoTime();
    }

    static long delay(int rows, long elapsed, int band, boolean emergency,
                      long sinceAssembly, long paused) {
        if (band <= 0 && !emergency) return 0;
        // Bounded pause across the entire file, even during repeated spawns.
        if (sinceAssembly >= 0 && sinceAssembly < 1500 * MS && paused < 1500 * MS)
            return Math.min(20 * MS, Math.min(1500 * MS - paused, 1500 * MS - sinceAssembly));
        if (rows <= 0) return 0;
        // A batch of 4096 rows takes at least 1/3/6 ms according to pressure.
        long cost = rows * (emergency ? 1500L : band >= 2 ? 750L : 250L);
        return Math.max(0, cost - Math.max(0, elapsed));
    }

    @Override public void accept(int rows) {
        long now = System.nanoTime();
        for (;;) {
            long assembly = lastAssembly;
            long remaining = delay(rows, now - previous, BackgroundBudget.LIVE.band(),
                    DhGroundMemoryGuard.emergency(), assembly == 0 ? -1 : now - assembly, paused);
            if (remaining == 0 || Thread.currentThread().isInterrupted()) break;
            LockSupport.parkNanos(this, remaining);
            long next = System.nanoTime();
            if (assembly != 0 && now - assembly >= 0 && now - assembly < 1500 * MS)
                paused += Math.max(0, next - now);
            now = next;
        }
        previous = now;
    }
}
