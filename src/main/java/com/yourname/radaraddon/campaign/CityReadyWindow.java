package com.yourname.radaraddon.campaign;

import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.LongPredicate;

/** Loaded-only lookahead. The first cold request keeps its ticket and place in line. */
final class CityReadyWindow {
    static final int PROBES = 64;
    private long front = Long.MIN_VALUE;
    private int next;

    void reset() { front = Long.MIN_VALUE; next = 0; }

    // A miss advances the cursor so a long unloaded prefix cannot hide the resident tail.
    int behind(List<Long> order, int head, Set<Long> done, BooleanSupplier room, LongPredicate ready) {
        long key = order.get(head);
        if (front != key || next <= head || next >= order.size()) {
            front = key;
            next = head + 1;
        }
        for (int n = 0; n < PROBES && next < order.size() && room.getAsBoolean(); n++) {
            int i = next++;
            Long candidate = order.get(i);
            if (!done.contains(candidate) && ready.test(candidate)) return i;
        }
        return -1;
    }

    // Extra iterations are read-only and still share the caller's wall-clock deadline.
    static int slices(boolean idle) { return idle ? 16 * 20 : 16; }
}
