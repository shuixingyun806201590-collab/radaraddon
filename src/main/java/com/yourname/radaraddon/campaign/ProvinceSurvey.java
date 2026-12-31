package com.yourname.radaraddon.campaign;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;

/** One job per province. Only the server thread polls and publishes completed surveys. */
final class ProvinceSurvey {
    private static final Logger LOG = LogUtils.getLogger();
    private static final AtomicInteger THREADS = new AtomicInteger();
    private static ExecutorService pool;

    static synchronized ExecutorService workers() {
        if (pool == null) {
            pool = Executors.newFixedThreadPool(2, work -> {
                Thread t = new Thread(work, "radaraddon-province-" + THREADS.incrementAndGet());
                t.setDaemon(true);
                return t;
            });
        }
        return pool;
    }

    static synchronized void stop() {
        if (pool != null) pool.shutdownNow();
        pool = null;
    }

    private final long requested;
    private CompletableFuture<ProvinceGrid> pending;
    private long retryAt;
    private int failures;

    ProvinceSurvey(long now) {
        requested = now;
    }

    boolean allowFallback(long now) {
        return failures > 0 || now - requested >= 40;
    }

    boolean due(long now) {
        return pending == null && now >= retryAt;
    }

    void submit(CampaignRegion source, TerrainWorldSnapshot snapshot, int[] sites, long key, int previousStep) {
        CampaignRegion region = new CampaignRegion();
        region.id = source.id;
        region.x = source.x.clone();
        region.z = source.z.clone();
        region.exclusions.addAll(source.exclusions);
        // Temporary site holes do not belong to the province. No world or mutable city data crosses threads.
        long queued = System.nanoTime();
        pending = CompletableFuture.supplyAsync(() -> {
            long start = System.nanoTime();
            try (var scope = snapshot == null ? null : TerrainWorldSnapshot.bind(snapshot)) {
                var grid = new ProvinceGrid(region, snapshot == null ? null : snapshot.guide(), sites, key, previousStep);
                long elapsed = System.nanoTime() - start;
                if (elapsed > 1_000_000_000L || start - queued > 1_000_000_000L)
                    LOG.warn("Province survey zone={} queueMs={} scanMs={} cells={} step={}", region.id,
                            (start - queued) / 1_000_000L, elapsed / 1_000_000L, grid.district.length, grid.step);
                return grid;
            }
        }, workers());
    }

    ProvinceGrid poll() {
        if (pending == null || !pending.isDone()) return null;
        var completed = pending;
        pending = null;
        return completed.join();
    }

    void failed(int zone, long now, RuntimeException error) {
        long delay = Math.min(1200L, 200L << Math.min(failures++, 3));
        retryAt = now + delay;
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        LOG.error("Province survey failed zone={} attempt={} retryInTicks={}", zone, failures, delay, cause);
    }
}
