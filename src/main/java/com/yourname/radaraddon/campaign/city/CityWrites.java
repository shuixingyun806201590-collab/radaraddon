package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;

/** Append order is write order. A replacement retires its previous slot, including when the value is identical. */
final class CityWrites {
    private static final int SHIFT = 14, PAGE = 1 << SHIFT, MASK = PAGE - 1;
    private final ArrayList<long[]> keys = new ArrayList<>();
    private final ArrayList<int[]> states = new ArrayList<>();
    private int[] table = new int[128]; // one-based position, zero is empty
    private int used, count;

    private long key(int i) { return keys.get(i >>> SHIFT)[i & MASK]; }
    private int state(int i) { return states.get(i >>> SHIFT)[i & MASK]; }
    private int slot(long key) {
        long h = key * 0x9E3779B97F4A7C15L;
        h ^= h >>> 32;
        int mask = table.length - 1, at = (int)(h ^ (h >>> 16)) & mask;
        while (table[at] != 0 && key(table[at] - 1) != key) at = (at + 1) & mask;
        return at;
    }
    void put(long k, int value) {
        if (count >= table.length * 3 / 4) {
            int[] old = table;
            table = new int[old.length * 2];
            for (int pos : old) if (pos != 0) table[slot(key(pos - 1))] = pos;
        }
        int at = slot(k), before = table[at] - 1;
        if (before >= 0) states.get(before >>> SHIFT)[before & MASK] = -1;
        else count++;
        if ((used & MASK) == 0) { keys.add(new long[PAGE]); states.add(new int[PAGE]); }
        keys.get(used >>> SHIFT)[used & MASK] = k;
        states.get(used >>> SHIFT)[used & MASK] = value;
        table[at] = ++used;
    }
    int get(long k) {
        int i = table[slot(k)] - 1;
        return i < 0 ? -1 : state(i);
    }
    int size() { return count; }
    void visit(CityPlan.BlockVisitor visitor, java.util.List<String> palette) {
        for (int i = 0, end = used; i < end; i++) {
            int id = state(i);
            if (id < 0) continue;
            long k = key(i);
            visitor.visit(CityPlan.unpackX(k), CityPlan.unpackY(k), CityPlan.unpackZ(k), palette.get(id));
        }
    }
}
