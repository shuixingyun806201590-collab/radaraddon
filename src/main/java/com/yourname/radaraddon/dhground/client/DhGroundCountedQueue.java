package com.yourname.radaraddon.dhground.client;

import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/** Nonblocking MPSC handoff. The count is a scheduling estimate, never a
 * correctness gate: an in-flight producer can briefly overstate it.
 * Increment before publication; clear drains instead of resetting the count
 * under an outstanding producer. All removals pass through poll(). */
final class DhGroundCountedQueue<E> {
    private final ConcurrentLinkedQueue<E> queue = new ConcurrentLinkedQueue<>();
    private final AtomicInteger pending = new AtomicInteger();
    void add(E item) {
        Objects.requireNonNull(item);
        pending.incrementAndGet();
        try { queue.add(item); }
        catch (RuntimeException | Error failure) { pending.decrementAndGet(); throw failure; }
    }
    E poll() {
        E item = queue.poll();
        if (item != null) pending.decrementAndGet();
        return item;
    }
    int size() { return Math.max(0, pending.get()); }
    boolean isEmpty() { return queue.isEmpty(); }
    void clear() { while (poll() != null) {} }
}
