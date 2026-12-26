package com.yourname.radaraddon.campaign.city;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

/** Dense first-insertion IDs. The table stores id + 1, so every long (including zero) is a valid column. */
final class CityColumns {
    private int[] table = new int[16];
    long[] keys = new long[12];
    int size;

    private int slot(long key) {
        long h = key * 0x9E3779B97F4A7C15L;
        h ^= h >>> 32;
        int mask = table.length - 1, at = (int)(h ^ (h >>> 16)) & mask;
        while (table[at] != 0 && keys[table[at] - 1] != key) at = (at + 1) & mask;
        return at;
    }

    boolean contains(long key) { return find(key) >= 0; }

    int find(long key) { return table[slot(key)] - 1; }

    int intern(long key) {
        int at = slot(key);
        if (table[at] != 0) return table[at] - 1;
        if (size == keys.length) {
            keys = Arrays.copyOf(keys, size * 2);
            table = new int[table.length * 2];
            for (int i = 0; i < size; i++) table[slot(keys[i])] = i + 1;
            at = slot(key);
        }
        keys[size] = key;
        table[at] = size + 1;
        return size++;
    }

    void clear() {
        Arrays.fill(table, 0);
        size = 0;
    }

    // Long.hashCode(x,z) has many collisions, including tree bins. Replaying
    // first insertions into a default JDK collection preserves their exact order.
    // Do not pre-size it. A published plan may have multiple first readers.
    HashSet<Long> asSet(Runnable checkpoint) {
        HashSet<Long> set = new HashSet<>();
        for (int i = 0; i < size; i++) {
            if (checkpoint != null && (i & 2047) == 0) checkpoint.run();
            set.add(keys[i]);
        }
        return set;
    }

    /** Append/lookup stay primitive. Switch once for legacy iteration, deletion or null keys. */
    static final class SetView extends AbstractSet<Long> {
        private volatile CityColumns columns = new CityColumns();
        private HashSet<Long> view;

        private synchronized HashSet<Long> view() {
            if (columns != null) {
                view = columns.asSet(null); // never park while holding the publication lock
                columns = null;
            }
            return view;
        }

        boolean add(long key) {
            CityColumns c = columns;
            if (c == null) return view.add(key);
            int before = c.size;
            return c.intern(key) == before;
        }
        boolean contains(long key) {
            CityColumns c = columns;
            return c != null ? c.find(key) >= 0 : view.contains(key);
        }
        @Override public int size() {
            CityColumns c = columns;
            return c != null ? c.size : view.size();
        }
        @Override public boolean contains(Object key) {
            return key instanceof Long k ? contains(k.longValue()) : columns == null && view.contains(key);
        }
        @Override public boolean add(Long key) { return key == null ? view().add(null) : add(key.longValue()); }
        @Override public boolean remove(Object key) { return contains(key) && view().remove(key); }
        @Override public Iterator<Long> iterator() { return view().iterator(); }
        @Override public void clear() {
            if (columns != null) columns.clear(); else view.clear();
        }
    }

    /** Street kinds are updated in place. Keep HashMap traversal for siege seeding. */
    static final class IntMap extends AbstractMap<Long, Integer> {
        private static final class Data {
            final CityColumns columns = new CityColumns();
            int[] values = new int[columns.keys.length];
            // Monuments and quays can remove and reinsert cells early. Record
            // these rare structural changes without boxing every later probe.
            final java.util.BitSet deleted = new java.util.BitSet();
            int[] edits;
            int count;

            void record(int id) {
                if (edits == null) {
                    edits = new int[columns.size + 16];
                    for (int i = 0; i < columns.size; i++) edits[count++] = i;
                }
                if (count == edits.length) edits = Arrays.copyOf(edits, count * 2);
                edits[count++] = id;
            }

            int find(long key) {
                int id = columns.find(key);
                return id >= 0 && !deleted.get(id) ? id : -1;
            }
        }
        private volatile Data data = new Data();
        private HashMap<Long, Integer> view;

        private synchronized HashMap<Long, Integer> view() {
            if (data != null) {
                Data d = data;
                view = new HashMap<>();
                int size = d.edits == null ? d.columns.size : d.count;
                for (int i = 0; i < size; i++) {
                    int id = d.edits == null ? i : d.edits[i];
                    if (id < 0) view.remove(d.columns.keys[~id]);
                    else view.put(d.columns.keys[id], d.values[id]);
                }
                data = null;
            }
            return view;
        }

        Integer value(long key) {
            Data d = data;
            if (d == null) return view.get(key);
            int id = d.find(key);
            return id < 0 ? null : d.values[id];
        }
        @Override public Integer get(Object key) {
            return key instanceof Long k ? value(k) : data == null ? view.get(key) : null;
        }
        @Override public boolean containsKey(Object key) {
            Data d = data;
            return d != null ? key instanceof Long k && d.find(k) >= 0 : view.containsKey(key);
        }
        @Override public Integer put(Long key, Integer value) {
            if (key == null || value == null) return view().put(key, value);
            return putValue(key, value);
        }
        Integer putValue(long key, int value) {
            Data d = data;
            if (d == null) return view.put(key, value);
            int before = d.columns.size;
            int id = d.columns.intern(key);
            if (id == d.values.length) d.values = Arrays.copyOf(d.values, d.columns.keys.length);
            boolean added = id == before || d.deleted.get(id);
            if (added && d.edits != null) {
                d.deleted.clear(id);
                d.record(id);
            }
            Integer previous = added ? null : d.values[id];
            d.values[id] = value;
            return previous;
        }
        @Override public int size() {
            Data d = data;
            return d != null ? d.columns.size - d.deleted.cardinality() : view.size();
        }
        @Override public Integer remove(Object key) {
            Data d = data;
            if (d == null) return view.remove(key);
            if (!(key instanceof Long k)) return null;
            int id = d.find(k);
            if (id < 0) return null;
            d.deleted.set(id);
            d.record(~id);
            return d.values[id];
        }
        @Override public Set<Entry<Long, Integer>> entrySet() { return view().entrySet(); }
    }
}
