package com.yourname.radaraddon.campaign;

/**
 * The generator-height memo of one world (PERF2-T, card docs/ai/tasks/2026-10-30-perf2-terrain-taov-spawn.md): long key -> int height in
 * two open-addressing generations instead of a boxed HashMap that was cleared whole at 200 000 entries. Writes go to the young table;
 * when it holds LIMIT keys it becomes the old one (the previous old one is dropped) and a hit in the old table is copied back to the
 * young one, so the most recent LIMIT..2*LIMIT keys always survive a turnover (the old clear() lost every key at once, the aircraft and
 * road probes all missed again). Values are stored as given: a hit returns exactly what the generator answered. No Minecraft types
 * (offline tests run it as is). Server thread. Top-level class.
 */
final class CampaignHeightMemo {
    static final int ABSENT = Integer.MIN_VALUE;
    final int limit;
    private long[] youngKeys, oldKeys;
    private int[] youngVals, oldVals;
    private boolean[] youngUsed, oldUsed;
    private int youngSize, oldSize;
    long hits, misses, turnovers;

    CampaignHeightMemo(int limit) {
        this.limit = Math.max(16, limit);
        int slots = Integer.highestOneBit(this.limit * 2 - 1) << 1;
        youngKeys = new long[slots];
        youngVals = new int[slots];
        youngUsed = new boolean[slots];
    }

    /** The stored height for key, or ABSENT. Counts a hit or a miss. */
    int get(long key) {
        int v = find(youngKeys, youngVals, youngUsed, key);
        if (v != ABSENT) {
            hits++;
            return v;
        }
        if (oldKeys != null) {
            v = find(oldKeys, oldVals, oldUsed, key);
            if (v != ABSENT) {
                hits++;
                put(key, v);
                return v;
            }
        }
        misses++;
        return ABSENT;
    }

    /** Whether key is stored, without counting a hit or a miss and without copying an old-table hit forward (PERF-2b peek). */
    boolean contains(long key) {
        return find(youngKeys, youngVals, youngUsed, key) != ABSENT || oldKeys != null && find(oldKeys, oldVals, oldUsed, key) != ABSENT;
    }

    void put(long key, int value) {
        if (value == ABSENT) return;
        if (youngSize >= limit) turnover();
        int mask = youngKeys.length - 1;
        for (int i = slot(key, mask); ; i = (i + 1) & mask) {
            if (!youngUsed[i]) {
                youngUsed[i] = true;
                youngKeys[i] = key;
                youngVals[i] = value;
                youngSize++;
                return;
            }
            if (youngKeys[i] == key) {
                youngVals[i] = value;
                return;
            }
        }
    }

    private void turnover() {
        long[] k = oldKeys;
        int[] v = oldVals;
        boolean[] u = oldUsed;
        oldKeys = youngKeys;
        oldVals = youngVals;
        oldUsed = youngUsed;
        oldSize = youngSize;
        if (k == null) {
            k = new long[youngKeys.length];
            v = new int[youngKeys.length];
            u = new boolean[youngKeys.length];
        } else java.util.Arrays.fill(u, false);
        youngKeys = k;
        youngVals = v;
        youngUsed = u;
        youngSize = 0;
        turnovers++;
    }

    private static int find(long[] keys, int[] vals, boolean[] used, long key) {
        int mask = keys.length - 1;
        for (int i = slot(key, mask); used[i]; i = (i + 1) & mask) if (keys[i] == key) return vals[i];
        return ABSENT;
    }

    private static int slot(long key, int mask) {
        long h = key * 0x9E3779B97F4A7C15L;
        return (int) (h ^ (h >>> 32)) & mask;
    }

    int size() {
        return youngSize + oldSize;
    }

    void clear() {
        java.util.Arrays.fill(youngUsed, false);
        youngSize = 0;
        oldKeys = null;
        oldVals = null;
        oldUsed = null;
        oldSize = 0;
    }
}
