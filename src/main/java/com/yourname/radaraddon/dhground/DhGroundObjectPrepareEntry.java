package com.yourname.radaraddon.dhground;

import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Server-owned lease state, not exposed to generation workers. */
final class DhGroundObjectPrepareEntry<W> {
    final DhGroundObjectPrepareKey<W> key;
    final long enqueued;
    final LinkedHashMap<UUID, Long> holds = new LinkedHashMap<>();
    CompletableFuture<Boolean> future;
    long ticket, requested, started, ready = Long.MIN_VALUE, unheldAt = Long.MIN_VALUE;
    double priority;
    boolean actualWorld, objectRequested, retried;
    long resumeAt = Long.MIN_VALUE;
    DhGroundObjectPrepareEntry(DhGroundObjectPrepareKey<W> key, long tick, double priority) {
        this.key = key; this.enqueued = tick; this.requested = tick; this.priority = priority;
    }
    boolean held(long tick) {
        if (!holds.isEmpty()) holds.values().removeIf(until -> tick > until);
        return !holds.isEmpty();
    }
}
