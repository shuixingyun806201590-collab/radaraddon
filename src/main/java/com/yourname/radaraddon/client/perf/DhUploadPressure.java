package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** DH 2.4.5b tests pre-increment outstanding <= poolSize. The original test,
 * rollback, completion and retry paths still own every ticket. */
public final class DhUploadPressure {
    private static final WeakHashMap<AtomicInteger, DhUploadPressure> TREES = new WeakHashMap<>();
    private static final long DEMAND_NS = 350_000_000L;
    private boolean firstWanted, refreshWanted;
    private long reservedAt;
    private int firstRun;

    private DhUploadPressure() {}

    public static int threshold(int original, AtomicInteger pending, boolean refresh) {
        boolean emergency = DhGroundMemoryGuard.emergency();
        if (!emergency && DhGroundMemoryGuard.pressure() < 2) return original;
        return threshold(original, pending, refresh, emergency, System.nanoTime());
    }

    // One weak key per tree. Values never retain a section, tree, count, level or loader.
    static synchronized int threshold(int original, AtomicInteger pending, boolean refresh,
                                      boolean emergency, long now) {
        DhUploadPressure tree = TREES.get(pending);
        if (tree == null) {
            tree = new DhUploadPressure();
            TREES.put(pending, tree);
        }
        // A completion can race this hint. DH still compares the exact ticket
        // from getAndIncrement() against the returned inclusive threshold.
        int active = pending.get() - 1;
        return tree.choose(original, active, refresh, emergency, now);
    }

    private int choose(int original, int active, boolean refresh, boolean emergency, long now) {
        int limit = Math.min(original, emergency || refresh ? 0 : 1);
        // DH visits refreshes first, then missing sections nearest-first.
        // If there is just one slot, let two new sections go before another
        // refresh. When both slots stay full, drain once per four new sections
        // for a pending refresh. Abandoned demand expires after a camera move.
        boolean reserve = refresh
                ? (emergency || original == 0) && firstRun < 2 && firstWanted
                : firstRun >= 4 && refreshWanted;
        if (active <= limit && reserve) {
            // Start the timer when a slot is available, not on the failed
            // request. Even after a multi-second stall the other queue gets a turn.
            if (reservedAt == 0) reservedAt = now;
            if (now - reservedAt < DEMAND_NS) limit = -1;
            else if (refresh) firstWanted = false;
            else refreshWanted = false;
        }
        if (active > limit) {
            if (refresh) refreshWanted = true;
            else firstWanted = true;
        } else {
            reservedAt = 0;
            if (refresh) {
                refreshWanted = false;
                firstRun = 0;
            } else {
                firstWanted = false;
                firstRun = Math.min(4, firstRun + 1);
            }
        }
        return limit;
    }
}
