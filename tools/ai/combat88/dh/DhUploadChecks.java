package com.yourname.radaraddon.client.perf;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.DoubleSupplier;

/** Emulate DH's inclusive comparison with the actual policy. */
public final class DhUploadChecks {
    private static boolean admit(AtomicInteger count, int pool, boolean refresh, boolean emergency, long time) {
        return admit(count, pool, refresh, emergency, time, null);
    }

    private static boolean admit(AtomicInteger count, int pool, boolean refresh, boolean emergency, long time,
                                 DoubleSupplier heap) {
        int old = count.getAndIncrement();
        int limit = heap == null ? DhUploadPressure.threshold(pool, count, refresh, emergency, time)
                : DhUploadPressure.threshold(pool, count, refresh, emergency, time, heap);
        assert count.get() == old + 1 : "policy changed the count";
        assert limit <= pool;
        if (old > limit) {
            count.decrementAndGet();
            assert count.get() == old;
            return false;
        }
        return true;
    }

    private static void saturated(int pool) {
        AtomicInteger jobs = new AtomicInteger(), samples = new AtomicInteger();
        DoubleSupplier full = () -> { samples.incrementAndGet(); return .999; };
        int first = 0, refresh = 0;
        for (int i = 0; i <= 600; i++) {
            long now = i * 50_000_000L;
            if (admit(jobs, pool, true, true, now, full)) refresh++;
            for (int j = 0; j < 8; j++) if (admit(jobs, pool, false, true, now, full)) first++;
            boolean probe = i != 0 && i % 20 == 0;
            assert jobs.get() == (probe ? 1 : 0) : "probe cadence " + i;
            if (probe) assert jobs.decrementAndGet() == 0;
            assert !admit(jobs, pool, false, true, now, full) : "instant completion bought a second probe";
        }
        assert first == 20 && refresh == 10 && samples.get() == 121;
        assert jobs.get() == 0;
        System.out.println("PASS saturation pool " + pool + " first " + first + " refresh " + refresh);
    }

    private static void recovery() {
        AtomicInteger jobs = new AtomicInteger(), other = new AtomicInteger();
        assert admit(jobs, 4, false, true, 0, () -> .979);
        assert jobs.decrementAndGet() == 0;
        assert !admit(jobs, 4, false, true, 250_000_000L, () -> .98);
        assert !admit(jobs, 4, false, true, 500_000_000L, () -> .95);
        assert admit(other, 4, false, true, 500_000_000L, () -> .85) : "trees share cooldown";
        assert admit(jobs, 4, false, true, 750_000_000L, () -> .949) : "heap recovery";
        assert jobs.decrementAndGet() == 0;
        assert !admit(jobs, 4, false, true, 1_000_000_000L, () -> 1);
        assert admit(jobs, 4, false, false, 1_000_000_001L, () -> { throw new AssertionError(); });
        assert jobs.decrementAndGet() == 0;
        // An existing group holds the slot across a long stall and clock wrap.
        long start = Long.MAX_VALUE - 500_000_000L;
        assert !admit(other, 4, false, true, start, () -> 1);
        assert !admit(other, 4, false, true, start + 7_000_000_000L, () -> 1);
        assert other.decrementAndGet() == 0;
        assert admit(other, 4, false, true, start + 7_000_000_001L, () -> 1);
        assert other.decrementAndGet() == 0;
        assert !admit(other, 4, false, true, start + 7_000_000_002L, () -> 1);
        assert other.get() == 0;
        System.out.println("PASS heap hysteresis, independent trees, recovery, busy probes and no catch-up");
    }

    private static void overlappingTickets() {
        AtomicInteger jobs = new AtomicInteger();
        DoubleSupplier full = () -> 1;
        assert !admit(jobs, 4, false, true, 0, full);
        // Two sections increment before either compares. The second rolls back
        // first; the first still has the original zero ticket and a free probe.
        int first = jobs.getAndIncrement(), second = jobs.getAndIncrement();
        assert second > DhUploadPressure.threshold(4, jobs, false, true, 1_000_000_000L, full);
        assert jobs.decrementAndGet() == 1;
        assert first <= DhUploadPressure.threshold(4, jobs, false, true, 1_000_000_001L, full);
        // An older completion between increment and comparison can make the
        // current count look idle. DH still rejects the original nonzero ticket.
        int raced = jobs.getAndIncrement();
        assert jobs.decrementAndGet() == 1;
        assert raced > DhUploadPressure.threshold(4, jobs, false, true, 2_000_000_001L, full);
        assert jobs.decrementAndGet() == 0;
        assert admit(jobs, 4, false, true, 3_000_000_001L, full);
        assert jobs.decrementAndGet() == 0;
        System.out.println("PASS overlapping increments, racing completion and balanced rollback");
    }

    private static void busy(boolean emergency, int pool, long interval) {
        AtomicInteger jobs = new AtomicInteger();
        int first = 0, refresh = 0, cap = emergency || pool == 0 ? 1 : 2;
        for (int i = 1; i <= 600; i++) {
            if (jobs.get() > 0) jobs.decrementAndGet();
            long now = i * interval;
            if (admit(jobs, pool, true, emergency, now)) refresh++;
            assert !admit(jobs, pool, true, emergency, now);
            for (int j = 0; j < 8; j++) if (admit(jobs, pool, false, emergency, now)) first++;
            assert jobs.get() > 0 && jobs.get() <= cap;
        }
        assert first > refresh && refresh >= 100 : first + "/" + refresh;
        System.out.println("PASS cap " + cap + " pool " + pool + " first " + first + " refresh " + refresh);
    }

    public static void main(String[] args) {
        AtomicInteger a = new AtomicInteger(), b = new AtomicInteger();
        assert DhUploadPressure.threshold(4, a, true) == 4; // default healthy state
        assert admit(a, 4, true, false, 1);
        assert !admit(a, 4, true, false, 1);
        assert admit(a, 4, false, false, 1);
        assert !admit(a, 4, false, false, 1);
        assert !admit(a, 4, false, true, 2);
        assert a.get() == 2;
        a.decrementAndGet();
        assert !admit(a, 4, false, true, 3);
        a.decrementAndGet();
        assert !admit(a, 4, true, true, 4);
        assert admit(b, 4, true, true, 4) : "world state crossed";
        assert admit(a, 4, true, true, 400_000_005L) : "abandoned new section";
        System.out.println("PASS native limit, pressure escalation, balanced refusal, separate trees and TTL");
        saturated(4);
        saturated(0);
        recovery();
        overlappingTickets();
        for (long interval : new long[] {50_000_000L, 1_000_000_000L}) {
            busy(true, 4, interval);
            busy(false, 4, interval);
            busy(false, 0, interval);
        }
    }
}
