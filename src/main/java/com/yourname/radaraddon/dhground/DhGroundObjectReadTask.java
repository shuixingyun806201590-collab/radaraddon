package com.yourname.radaraddon.dhground;

import java.util.concurrent.CompletableFuture;

/** Cancelling a result does not mean its blocking foreign API call has physically stopped. */
public final class DhGroundObjectReadTask<T> {
    public final long started = System.nanoTime();
    public final CompletableFuture<T> result = new CompletableFuture<>();
    volatile Thread runner;
    private volatile long completedAt;
    private volatile boolean finished;

    void finish(T value) {
        completedAt = System.nanoTime();
        finished = true;
        result.complete(value);
    }
    public volatile boolean cancelled;
    public void cancel() {
        cancelled = true; result.cancel(false);
        Thread thread = runner; if (thread != null) thread.interrupt();
    }
    // A completed page may wait for a slow client or server tick. Only the
    // worker's own time is subject to the IO deadline.
    public boolean expired(long now, long timeoutNanos) {
        return (finished ? completedAt : now) - started > timeoutNanos;
    }
}
