package com.yourname.radaraddon.diag.hitch;

import java.util.ArrayList;
import java.util.List;

/** Last few seconds of stack samples of one thread (sampler writes, the hitch check reads a time window). Top-level type. */
final class HitchRing {
    static final int SIZE = 2048;
    private final long[] at = new long[SIZE];
    private final StackTraceElement[][] stacks = new StackTraceElement[SIZE][];
    private int head, filled;
    volatile Thread thread;

    synchronized void add(long nanos, StackTraceElement[] stack) {
        at[head] = nanos;
        stacks[head] = stack;
        head = (head + 1) % SIZE;
        if (filled < SIZE) filled++;
    }

    /** Samples taken in [from, to] (System.nanoTime), oldest first. */
    synchronized List<StackTraceElement[]> window(long from, long to) {
        List<StackTraceElement[]> out = new ArrayList<>();
        for (int k = filled; k > 0; k--) {
            int i = Math.floorMod(head - k, SIZE);
            if (at[i] >= from && at[i] <= to && stacks[i] != null) out.add(stacks[i]);
        }
        return out;
    }

    synchronized void clear() {
        head = filled = 0;
        java.util.Arrays.fill(stacks, null);
    }
}
