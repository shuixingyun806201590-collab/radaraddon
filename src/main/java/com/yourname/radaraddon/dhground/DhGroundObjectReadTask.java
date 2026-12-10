package com.yourname.radaraddon.dhground;

import java.util.concurrent.CompletableFuture;

/** Cancelling a result does not mean its blocking foreign API call has physically stopped. */
public final class DhGroundObjectReadTask<T> {
    public final long started = System.nanoTime();
    public final CompletableFuture<T> result = new CompletableFuture<>();
    volatile Thread runner;
    public volatile boolean cancelled;
    public void cancel() {
        cancelled = true; result.cancel(false);
        Thread thread = runner; if (thread != null) thread.interrupt();
    }
    public boolean expired(long now, long timeoutNanos) { return now - started > timeoutNanos; }
}
