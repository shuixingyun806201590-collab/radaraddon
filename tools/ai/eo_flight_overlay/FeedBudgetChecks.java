package com.yourname.radaraddon.client.eo;

import java.util.Random;

/** Production scheduling behavior: background compatibility, central cadence, fairness and reentrancy. */
public final class FeedBudgetChecks {
    private static int checks;
    private static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    public static void main(String[] args) {
        if (args.length == 0) backgroundDifferential();
        focusedBoundaries();
        System.out.println("PASS " + checks + " feed budget checks");
    }

    private static void backgroundDifferential() {
        var old = new LegacySubviewSchedule();
        var current = new EoSubviewSchedule();
        var random = new Random(20261213L);
        long now = 1_000_000_000L;
        for (int i = 0; i < 12000; i++) {
            now += random.nextInt(35) * 1_000_000L;
            String id = "view-" + random.nextInt(8);
            int priority = random.nextInt(4);
            boolean before = old.claim(id, priority, now), after = current.claim(id, priority, now);
            check(before == after, "default claim changed at " + i);
            if (after) {
                long duration = random.nextInt(400) * 1_000_000L;
                // No nested view, even a focused one, may enter an in-progress render.
                check(!current.claim(id, priority, now, true), "reentrant focused render");
                // Keep the differential counter/request stream identical.
                old.claim(id, priority, now);
                current.finish(duration);
                old.finish(duration);
            }
            check(old.granted == current.granted && old.deferred == current.deferred
                    && old.totalNanos == current.totalNanos, "background statistics changed at " + i);
            if (i % 997 == 0) { old.reset(); current.reset(); }
        }
    }

    private static void focusedBoundaries() {
        long start = 1_000_000_000L;
        long[] costs = {0, 1, 10_000_000L, 12_500_000L, 16_000_000L, 50_000_000L,
                333_333_333L, 1_000_000_000L, 2_000_000_000L};
        for (long cost : costs) {
            var s = new EoSubviewSchedule();
            check(s.claim("rack", 2, start, true), "initial central grant");
            check(!s.claim("rack", 2, start + 10, true), "central render serialized");
            s.finish(cost);
            long wait = Math.max(50_000_000L, cost * 4);
            check(!s.claim("rack", 2, start + wait - 1, true), "central budget before boundary " + cost);
            check(s.claim("rack", 2, start + wait, true), "central grant at boundary " + cost);
            s.finish(1_000_000L);
            check(!s.claim("rack", 2, start + wait + 50_000_000L), "focus release returns to 200 ms");
            check(s.claim("rack", 2, start + wait + 200_000_000L), "background after focus release");
            s.finish(1);
        }

        var fair = new EoSubviewSchedule();
        check(fair.claim("rack", 2, start, true), "fair initial central grant");
        fair.finish(10_000_000L);
        check(!fair.claim("wall", 1, start + 50_000_000L), "wall retains 200 ms floor");
        check(!fair.claim("rack", 2, start + 50_000_000L, true), "central does not starve waiting wall");
        check(fair.claim("wall", 1, start + 200_000_000L), "waiting wall gets its turn");
        fair.finish(10_000_000L);
        check(fair.claim("rack", 2, start + 250_000_000L, true), "central resumes after wall");
        fair.finish(10_000_000L);

        var slow = new EoSubviewSchedule();
        check(slow.claim("rack", 2, start, true), "overflow initial grant");
        slow.finish(Long.MAX_VALUE);
        check(!slow.claim("rack", 2, start + 1_000_000_000L, true), "overflow must not erase cooldown");
        slow.reset();
        check(slow.claim("rack", 2, start + 1_000_000_001L, true), "world reset clears old capture debt");
        slow.finish(1);

        var stale = new EoSubviewSchedule();
        check(stale.claim("rack", 2, start, true), "stale initial grant");
        stale.finish(1_000_000L);
        check(!stale.claim("gone-wall", 1, start + 1), "inactive wall initially deferred");
        check(stale.claim("rack", 2, start + 300_000_000L, true), "stale view cannot hold focused queue");
        stale.finish(1);
    }
}
