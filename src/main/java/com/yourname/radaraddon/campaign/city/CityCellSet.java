package com.yourname.radaraddon.campaign.city;

import java.util.AbstractSet;
import java.util.HashSet;
import java.util.Iterator;

/** Keep HashSet's exact iteration order for seeded layouts. Only accelerate repeated membership reads.
 * Build a primitive index lazily after writes settle. Zero is the empty slot and has its own lookup. */
final class CityCellSet extends AbstractSet<Long> {
    private final HashSet<Long> cells = new HashSet<>();
    private volatile long[] index;
    private int reads;

    private static int slot(long key, long[] table) {
        long h = key * 0x9E3779B97F4A7C15L;
        h ^= h >>> 32;
        int mask = table.length-1;
        int at = (int)(h ^ (h >>> 16)) & mask;
        while (table[at] != 0 && table[at] != key) at = (at+1) & mask;
        return at;
    }

    boolean contains(long key) {
        if (cells.isEmpty()) return false;
        if (key == 0) return cells.contains(0L);
        long[] table = index;
        if (table == null) {
            int n = cells.size();
            if (n > 1_048_576 || ++reads < 64 + n / 4) return cells.contains(key);
            table = new long[Integer.highestOneBit(n + n/2) << 1];
            for (Long cell : cells) {
                if (cell != null && cell != 0L) table[slot(cell,table)] = cell;
            }
            index = table;
        }
        return table[slot(key,table)] == key;
    }

    private void invalidate() { index = null; reads = 0; }
    @Override public int size() { return cells.size(); }
    @Override public boolean contains(Object value) { return cells.contains(value); }
    @Override public boolean add(Long key) {
        if (!cells.add(key)) return false;
        // House placement alternates many membership checks and small writes.
        // Preserve the seeded iteration order in cells. Append to the primitive
        // mirror once hot, rebuilding lazily only on growth or removal.
        long[] table = index;
        if (table != null && key != null && key != 0L) {
            if (cells.size() * 4L > table.length * 3L) invalidate();
            else table[slot(key, table)] = key;
        }
        return true;
    }
    @Override public boolean remove(Object key) {
        if (!cells.remove(key)) return false;
        invalidate();
        return true;
    }
    @Override public void clear() { cells.clear(); invalidate(); }
    @Override public Iterator<Long> iterator() {
        Iterator<Long> it = cells.iterator();
        return new Iterator<>() {
            public boolean hasNext() { return it.hasNext(); }
            public Long next() { return it.next(); }
            public void remove() { it.remove(); invalidate(); }
        };
    }
}
