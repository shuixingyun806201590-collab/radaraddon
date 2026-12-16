package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** Single writer on the render thread. DH queue readers never touch the world or wait. */
public final class GenerationPressure {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableDhGenerationPacing");
    private static final AtomicLong deferred = new AtomicLong();
    private static volatile int limit;
    private static volatile long expires;
    private static List<GarbageCollectorMXBean> collectors;
    private static long last, since, previousGc, relaxAt;
    private static int frames, slow;
    private static long nextPoll;
    private static int busyPolls, polls, contention;
    static int drainContention() {
        int n = contention;
        contention = 0;
        return n;
    }
    private static int arrivals, recentFrames, recentLate, bursts;
    private static long recentStart;

    static void chunkArrived() {
        if (!OFF && !unsupported && last != 0 && arrivals < 4096) arrivals++;
    }

    static int drainBursts() {
        int n = bursts;
        bursts = 0;
        return n;
    }

    // Live chunk arrivals can precede a heap/GC response by a full second.
    // Throttle only additional distant work, and only during repeated late frames.
    private static void arrivalWindow(long now, long delta) {
        recentFrames++;
        if (delta >= 33_000_000L) recentLate++;
        long span = now - recentStart;
        if (span < 250_000_000L) return;
        if (recentLate >= 2 && recentLate * 4 >= recentFrames &&
                arrivals * 1_000_000_000L >= 32L * span) {
            bursts++;
            if (limit != 1 || relaxAt - now < 1_250_000_000L) relaxAt = now + 1_250_000_000L;
            expires = now + 2_500_000_000L;
            limit = 1;
        }
        recentStart = now;
        arrivals = recentFrames = recentLate = 0;
    }
    private static boolean unsupported;

    private GenerationPressure() {}

    static void frame(boolean playing, long now) {
        frame(playing, now, null);
    }

    static void frame(boolean playing, long now, java.util.function.BooleanSupplier busyPool) {
        if (OFF || unsupported) return;
        long delta = now - last;
        if (!playing || last == 0 || delta <= 0 || delta > 2_000_000_000L) {
            last = playing ? now : 0;
            since = now;
            previousGc = -1;
            limit = frames = slow = 0;
            expires = relaxAt = 0;
            nextPoll = recentStart = now;
            arrivals = recentFrames = recentLate = 0;
            busyPolls = polls = 0;
            return;
        }
        last = now;
        arrivalWindow(now, delta);
        frames++;
        if (delta >= 33_000_000L) slow++;
        if (now - nextPoll >= 0) {
            nextPoll = now + 250_000_000L;
            polls++;
            if (busyPool != null && busyPool.getAsBoolean()) busyPolls++;
        }
        long elapsed = now - since;
        if (elapsed < 1_000_000_000L) return;
        long gc = 0;
        try {
            if (collectors == null) collectors = ManagementFactory.getGarbageCollectorMXBeans();
            for (int i = 0; i < collectors.size(); i++)
                gc += Math.max(0, collectors.get(i).getCollectionCount());
        } catch (RuntimeException | LinkageError unavailable) {
            limit = 0;
            unsupported = true;
            return;
        }
        Runtime vm = Runtime.getRuntime();
        double used = (vm.totalMemory() - vm.freeMemory()) / (double) vm.maxMemory();
        double rate = previousGc < 0 ? 0 : (gc - previousGc) * 1e9 / elapsed;
        boolean busy = busyPolls >= 2 && busyPolls * 2 >= polls;
        update(now, frames, slow, used, rate, busy);
        busyPolls = polls = 0;
        previousGc = gc;
        frames = slow = 0;
        since = now;
    }

    static void update(long now, int count, int late, double used, double collectionsPerSecond) {
        update(now, count, late, used, collectionsPerSecond, false);
    }

    static void update(long now, int count, int late, double used, double collectionsPerSecond, boolean busy) {
        // Neither a slow GPU alone nor the normal heap sawtooth should throttle generation.
        int wanted = 0;
        if (late >= 3 && late * 5 >= count && used >= 0.78 && collectionsPerSecond >= 3.0)
            wanted = used >= 0.90 && collectionsPerSecond >= 6.0 ? 1 : 2;
        // Give live terrain priority before the old 20% slow-frame threshold. Never
        // resize the worker pool in flight, drop work, or stop the last DH group.
        if (busy && late >= 2 && late * 10 >= count && used >= 0.74 && collectionsPerSecond >= 2.0) {
            contention++;
            int shared = collectionsPerSecond >= 4.0 || used >= 0.88 ? 1 : 2;
            wanted = wanted == 0 ? shared : Math.min(shared, wanted);
        }
        if (wanted != 0) com.yourname.radaraddon.world.TerrainPacing.contention(now);
        if (wanted != 0 && (limit == 0 || wanted <= limit)) {
            limit = wanted;
            relaxAt = now + 3_000_000_000L;
        } else if (limit != 0 && now >= relaxAt) {
            limit = limit == 1 ? 2 : 0;
            relaxAt = now + 2_000_000_000L;
        }
        expires = now + 2_500_000_000L;
    }

    /** Called only when DH itself could start another group. Always allow the first. */
    public static boolean busy(int active) {
        if (OFF || active < 1) return false;
        int cap = limit;
        if (DhGroundMemoryGuard.pressure() == 0
                && (cap == 0 || active < cap || System.nanoTime() - expires >= 0)) return false;
        deferred.incrementAndGet();
        return true;
    }

    static long drainDeferrals() { return deferred.getAndSet(0); }
}
