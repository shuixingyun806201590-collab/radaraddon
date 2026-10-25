package com.yourname.radaraddon.client.observer.replay;

import java.io.IOException;

/** Conservative retained-object budget, checked before allocations. */
final class ReplayReadBudget {
    private long bytes;
    void add(long amount) throws IOException {
        if (amount < 0 || bytes > ReplayLimits.MAX_MEMORY_BYTES - amount)
            throw new IOException("录像超过内存预算");
        bytes += amount;
    }
}
