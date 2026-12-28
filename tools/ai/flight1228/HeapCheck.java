package com.yourname.radaraddon.world;

/** Half-second synthetic replay of heap, timing, and whole-process allocation counters. Run with -ea. */
public final class HeapCheck {
    private static final long M = 1L << 20, H = 500_000_000L;
    private static final BackgroundBudget budget = new BackgroundBudget();
    private static long t, bytes;

    private static boolean sample(int host, int timing, int used, int mib) {
        budget.update(t += H, host, timing, used * M, 10240 * M, bytes += mib * M);
        return budget.remainingKiB() == 8192;
    }

    public static void main(String[] args) {
        if (!HeapCheck.class.desiredAssertionStatus()) throw new IllegalStateException("Run with -ea");
        for (int i = 0; i < 6; i++) {
            assert !sample(0, 2, 10000, 450);
            assert !sample(1, 0, 10000, 450);
            assert !sample(1, 2, 10000, 30);
            assert !sample(1, 2, 9300, 450);
        }
        for (int i = 0; i < 3; i++) assert !sample(1, 2, 9950, 450);
        t += H * 5; // don't count a gap toward sustained pressure
        assert !sample(1, 2, 9950, 450);
        for (int i = 0; i < 3; i++) assert !sample(1, 2, 9950, 450);
        assert sample(1, 2, 9950, 450);
        assert budget.band() == 2 && budget.cacheLimit(8192) == 2048;
        assert budget.admit(8 * M) && !budget.admit(1);
        t += H * 8;
        assert sample(1, 2, 10000, 450);
        budget.update(t += H, 1, 2, 10000 * M, 10240 * M, -1);
        assert budget.remainingKiB() == 8192;
        assert sample(1, 2, 9950, 0);
        assert sample(1, 2, 9600, 450);
        assert !sample(1, 2, 9200, 450);
        assert sample(3, 0, 4200, 0); // OS emergency retains its immediate path
        budget.reset();
        assert budget.band() == 0 && budget.cacheLimit(8192) == 8192;
        System.out.println("PASS sustained heap reserve, allocation, recovery, signal isolation and clock gaps");
    }
}
