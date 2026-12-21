package com.yourname.radaraddon.munition.terrain;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import com.yourname.radaraddon.world.TerrainPacing;
import java.util.concurrent.BlockingQueue;

/** Fixed worker. The queue carries jobs only; this class cannot see a level. */
final class AmmoHeightWorker implements Runnable {
    private final BlockingQueue<AmmoHeightJob> queue;
    private final BlockingQueue<AmmoHeightSample> results;

    private final boolean secondary;

    AmmoHeightWorker(BlockingQueue<AmmoHeightJob> queue, BlockingQueue<AmmoHeightSample> results, boolean secondary) {
        this.queue = queue;
        this.results = results;
        this.secondary = secondary;
    }

    // Leave speculative work on the deque where it can still be promoted or invalidated.
    // A take already waiting on an empty deque may finish one job before yielding.
    private boolean deferLookahead() {
        long now = System.nanoTime();
        if (!TerrainPacing.contended(now)
                && !(DhGroundMemoryGuard.pressure() >= 2 && TerrainPacing.integrated(now) > 0)) return false;
        AmmoHeightJob next = queue.peek();
        return next != null && next.speculative();
    }

    @Override
    public void run() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                if (secondary && deferLookahead()) {
                    Thread.sleep(3L);
                    continue;
                }
                AmmoHeightJob job = queue.take();
                // Only workers can wait for space; the server thread always polls/offers.
                results.put(sample(job));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static AmmoHeightSample sample(AmmoHeightJob job) {
        AmmoHeightDimension dim = AmmoBaseHeightService.dimension(job.dimensionId());
        if (job.column() == null || dim == null || dim.generation.get() != job.generation()) {
            return failed(job);
        }
        int max = Integer.MIN_VALUE;
        for (int ix = 0; ix < AmmoBaseHeightService.GRID; ix++) {
            for (int iz = 0; iz < AmmoBaseHeightService.GRID; iz++) {
                int x = (job.chunkX() << 4) + AmmoBaseHeightService.localColumn(ix);
                int z = (job.chunkZ() << 4) + AmmoBaseHeightService.localColumn(iz);
                if (Math.abs((long) x) > 30_000_000L || Math.abs((long) z) > 30_000_000L) return failed(job);
                int height;
                try {
                    height = job.column().sample(x, z);
                } catch (Throwable ignored) {
                    return failed(job);
                }
                if (height == Integer.MIN_VALUE) return failed(job);
                if (height > max) max = height;
            }
        }
        if (dim.generation.get() != job.generation()) return failed(job);
        return new AmmoHeightSample(job.dimensionId(), job.chunkKey(), job.generation(), job.configVersion(), max);
    }

    private static AmmoHeightSample failed(AmmoHeightJob job) {
        return new AmmoHeightSample(job.dimensionId(), job.chunkKey(), job.generation(),
                job.configVersion(), Integer.MIN_VALUE);
    }
}
