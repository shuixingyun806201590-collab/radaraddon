package com.yourname.radaraddon.worldgen.zone;

import java.lang.management.ManagementFactory;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Run with the production snapshot, -ea and optionally -XX:-DoEscapeAnalysis. No client/server initialization. */
public final class ScalarBinding85Check {
    private static volatile double sink;
    private static final class Context { int x; }
    private record Probe(TerrainWorldSnapshot expected) {
        double compute(Context c) {
            if (TerrainWorldSnapshot.bound() != expected) throw new AssertionError("wrong world");
            return c.x * .125 - 49.75;
        }
    }

    private static TerrainWorldSnapshot publish(Object owner, long seed) {
        TerrainWorldSnapshot.begin(owner, seed);
        TerrainWorldSnapshot.publish(owner, seed, null, null);
        return TerrainWorldSnapshot.capture(owner, seed);
    }

    private static double legacy(Probe f, Context c) {
        try (var ignored = TerrainWorldSnapshot.bound() == f.expected ? null : TerrainWorldSnapshot.bind(f.expected)) {
            return f.compute(c);
        }
    }

    private static double loop(Probe f, Context c, int n, boolean fast) {
        double sum = 0;
        for (int i = 0; i < n; i++) {
            c.x = i * 997;
            sum += fast ? f.expected.sampleBound(f, c, Probe::compute) : legacy(f, c);
        }
        if (TerrainWorldSnapshot.bound() != null) throw new AssertionError("leaked binding");
        return sum;
    }

    private static void checkNested(Probe f, Probe g, Context c) {
        assert TerrainWorldSnapshot.bound() == null;
        double result = f.expected.sampleBound(f, c, (a, ctx) -> {
            assert a.expected.sampleBound(a, ctx, Probe::compute) == a.compute(ctx);
            double other = g.expected.sampleBound(g, ctx, Probe::compute);
            assert TerrainWorldSnapshot.bound() == a.expected;
            try (var scope = TerrainWorldSnapshot.bind(g.expected)) {
                assert a.expected.sampleBound(a, ctx, Probe::compute) == other;
                assert TerrainWorldSnapshot.bound() == g.expected;
                assert g.compute(ctx) == other;
            }
            assert TerrainWorldSnapshot.bound() == a.expected;
            return a.compute(ctx);
        });
        assert result == legacy(f, c);
        assert TerrainWorldSnapshot.bound() == null;
        RuntimeException failure = new RuntimeException("density fault");
        try (var scope = TerrainWorldSnapshot.bind(g.expected)) {
            try {
                f.expected.sampleBound(f, c, (a, ctx) -> {
                    assert TerrainWorldSnapshot.bound() == a.expected;
                    try { scope.close(); throw new AssertionError("misordered close"); }
                    catch (IllegalStateException ok) { /* marker did not expose the outer token */ }
                    throw failure;
                });
                throw new AssertionError("lost failure");
            } catch (RuntimeException ex) { assert ex == failure; }
            assert TerrainWorldSnapshot.bound() == g.expected;
        }
        assert TerrainWorldSnapshot.bound() == null;
    }

    public static void main(String[] args) throws Exception {
        if (!ScalarBinding85Check.class.desiredAssertionStatus()) throw new AssertionError("use -ea");
        Object owner = new Object();
        Probe a = new Probe(publish(owner, 41)), b = new Probe(publish(owner, 42));
        assert !a.expected.isCurrent() && b.expected.isCurrent();
        Context c = new Context();
        for (int i = -32768; i < 32768; i++) {
            c.x = i;
            assert Double.doubleToRawLongBits(legacy(b, c)) ==
                    Double.doubleToRawLongBits(b.expected.sampleBound(b, c, Probe::compute));
        }
        checkNested(a, b, c);
        var pool = Executors.newFixedThreadPool(2);
        var barrier = new CyclicBarrier(2);
        try {
            Runnable task = () -> {
                Context worker = new Context();
                b.expected.sampleBound(b, worker, (f, ctx) -> {
                    try { barrier.await(5, TimeUnit.SECONDS); }
                    catch (Exception ex) { throw new AssertionError(ex); }
                    return f.compute(ctx);
                });
                for (int i = 0; i < 500; i++) checkNested(b, a, worker);
            };
            var first = pool.submit(task);
            var second = pool.submit(task);
            first.get(); second.get();
        } finally { pool.shutdownNow(); }
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        int n = 500000;
        sink = loop(b, c, n, false);
        assert loop(b, c, n, true) == sink;
        long id = Thread.currentThread().getId();
        long start = bean.getThreadAllocatedBytes(id);
        sink = loop(b, c, n, false);
        long mid = bean.getThreadAllocatedBytes(id);
        assert loop(b, c, n, true) == sink;
        long end = bean.getThreadAllocatedBytes(id);
        assert end - mid < n;
        System.out.printf("PASS 65536 exact values, nested/throw/parallel, %d probes old=%d new=%d bytes%n",
                n, mid - start, end - mid);
        TerrainWorldSnapshot.end(owner);
        assert !b.expected.isCurrent() && TerrainWorldSnapshot.bound() == null;
    }
}
