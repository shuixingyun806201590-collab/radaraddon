package com.yourname.radaraddon.world;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;

/**
 * PERF-2 (spark XdITLvbybL): a long set that iterates its members from a packed array. ChunkHolderIndex walks its
 * loaded / ticking sets twice a tick per dimension; on a LongOpenHashSet that walk scans every slot of the table
 * (4.2 % of the busy server thread at 75k chunks). Same membership; removal swaps the last element in, so the order of
 * members differs from a hash set's (the callers never depended on either order). Not thread-safe (the index locks).
 */
final class DenseLongSet {
    private long[] items = new long[1024];
    private int size;
    private final Long2IntOpenHashMap slot = new Long2IntOpenHashMap();

    DenseLongSet() {
        slot.defaultReturnValue(-1);
    }

    boolean add(long v) {
        if (slot.get(v) >= 0) return false;
        if (size == items.length) items = Arrays.copyOf(items, size * 2);
        items[size] = v;
        slot.put(v, size++);
        return true;
    }

    boolean remove(long v) {
        int i = slot.remove(v);
        if (i < 0) return false;
        long last = items[--size];
        if (i != size) {
            items[i] = last;
            slot.put(last, i);
        }
        return true;
    }

    boolean contains(long v) {
        return slot.get(v) >= 0;
    }

    int size() {
        return size;
    }

    /** Member i, 0 <= i < size(). */
    long get(int i) {
        return items[i];
    }

    long[] toLongArray() {
        return Arrays.copyOf(items, size);
    }
}
