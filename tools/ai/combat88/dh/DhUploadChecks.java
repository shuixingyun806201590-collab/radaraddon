package com.yourname.radaraddon.client.perf;

import java.util.concurrent.atomic.AtomicInteger;

/** Emulate DH's inclusive comparison with the actual policy. */
public final class DhUploadChecks {
    private static boolean admit(AtomicInteger count, int pool, boolean refresh, boolean emergency, long time) {
        int old = count.getAndIncrement();
        int limit = DhUploadPressure.threshold(pool, count, refresh, emergency, time);
        assert count.get() == old + 1 : "policy changed the count";
        assert limit <= pool;
        if (old > limit) {
            count.decrementAndGet();
            assert count.get() == old;
            return false;
        }
        return true;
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
        for (long interval : new long[] {50_000_000L, 1_000_000_000L}) {
            busy(true, 4, interval);
            busy(false, 4, interval);
            busy(false, 0, interval);
        }
    }
}
