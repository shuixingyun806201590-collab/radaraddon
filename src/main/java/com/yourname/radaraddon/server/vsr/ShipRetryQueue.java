package com.yourname.radaraddon.server.vsr;

import java.util.ArrayDeque;
import java.util.TreeMap;

/** Due-time buckets. A blocked read is retried in the next bucket, never at the head of this one. */
final class ShipRetryQueue<T> {
    private final TreeMap<Long, ArrayDeque<T>> buckets = new TreeMap<>();
    private int count;

    void add(long at, T value) {
        buckets.computeIfAbsent(at, ignored -> new ArrayDeque<>()).addLast(value);
        count++;
    }

    T next(long now) {
        if (count == 0) return null;
        long first = buckets.firstKey();
        if (first > now) return null;
        ArrayDeque<T> due = buckets.get(first);
        T item = due.removeFirst();
        if (due.isEmpty()) buckets.remove(first);
        count--;
        return item;
    }

    int size() { return count; }
    void clear() { buckets.clear(); count = 0; }

    // Both auto-resend sources share this limit. Even an old backlog cannot trigger a catch-up burst.
    static int sends(int pressure) { return pressure >= 2 ? 1 : pressure == 1 ? 3 : 8; }
}
