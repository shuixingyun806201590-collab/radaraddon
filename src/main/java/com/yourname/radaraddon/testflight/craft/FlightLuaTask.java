package com.yourname.radaraddon.testflight.craft;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A leased cockpit samples the latest immutable controls on every physics edge.
 * A queued edge has no effect yet. Do not wait behind another Lua program for
 * seconds or replay a stale edge after a missed deadline. Once claimed, the
 * worker keeps CC's exclusive access and its original timeout/error contract.
 */
public final class FlightLuaTask extends FutureTask<Void> {
    static final long QUEUE_NS = 50_000_000L;
    private static final AtomicIntegerFieldUpdater<FlightLuaTask> CLAIM =
            AtomicIntegerFieldUpdater.newUpdater(FlightLuaTask.class, "claimed");
    private static final AtomicLong dropped = new AtomicLong();
    private static volatile long runningSince, workerId;
    private static volatile long lastQueue, lastRun;
    private volatile int claimed;
    private final long queued = System.nanoTime();

    private final AtomicBoolean pending;

    private FlightLuaTask(Callable<Void> job, AtomicBoolean pending) {
        super(job);
        this.pending = pending;
    }

    static Future<Void> submit(ExecutorService pool, Callable<Void> job, AtomicBoolean pending) {
        // Leave at most one abandoned queue entry per cockpit. Never pay
        // another queue delay until the worker reaches that entry.
        if (!pending.compareAndSet(false, true)) {
            dropped.incrementAndGet();
            return CompletableFuture.completedFuture(null);
        }
        try {
            FlightLuaTask task = new FlightLuaTask(job, pending);
            pool.execute(task);
            return task;
        } catch (RuntimeException | Error error) {
            pending.set(false);
            throw error;
        }
    }

    @Override public void run() {
        pending.set(false);
        if (!CLAIM.compareAndSet(this, 0, 1)) return;
        long begin = System.nanoTime();
        lastQueue = begin - queued;
        if (lastQueue >= QUEUE_NS) {
            skip();
            return;
        }
        workerId = Thread.currentThread().getId();
        runningSince = begin;
        try {
            super.run();
        } finally {
            lastRun = System.nanoTime() - begin;
            runningSince = 0;
        }
    }

    private void skip() {
        dropped.incrementAndGet();
        set(null);
    }

    @Override public Void get(long timeout, TimeUnit unit)
            throws InterruptedException, ExecutionException, TimeoutException {
        long budget = unit.toNanos(timeout);
        if (budget <= QUEUE_NS || claimed != 0) return super.get(timeout, unit);
        long start = System.nanoTime();
        try {
            return super.get(Math.max(0L, QUEUE_NS - (start - queued)), TimeUnit.NANOSECONDS);
        } catch (TimeoutException waiting) {
            if (CLAIM.compareAndSet(this, 0, 2)) {
                lastQueue = System.nanoTime() - queued;
                skip();
            }
            return super.get(Math.max(0L, budget - (System.nanoTime() - start)), TimeUnit.NANOSECONDS);
        }
    }

    public static long activeWorker() { return runningSince != 0 ? workerId : -1L; }
    public static String status() {
        long begin = runningSince;
        return " flightLuaQueuedUs=" + lastQueue/1000 + " flightLuaRunUs=" + lastRun/1000
                + " runningUs=" + (begin == 0 ? 0 : (System.nanoTime()-begin)/1000)
                + " staleEdges=" + dropped.get();
    }
}
