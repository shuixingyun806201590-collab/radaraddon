package com.yourname.radaraddon.campaign.road;

import java.util.HashMap;
import java.util.Map;

/**
 * Which blocks are road, one bit per column, stored per 16×16 chunk (four longs). A zone's whole network (hundreds of
 * thousands of columns) fits in a few thousand small arrays; a query is one hash lookup. Also used as the coarse "cell is
 * road" memo of the router (cell coordinates instead of block coordinates).
 */
public final class RoadMask {
    private final HashMap<Long, long[]> chunks = new HashMap<>();
    private int count;

    static long chunkKey(int x, int z) {
        return ((long) (x >> 4) << 32) ^ ((z >> 4) & 0xffffffffL);
    }

    public boolean set(int x, int z) {
        long[] bits = chunks.computeIfAbsent(chunkKey(x, z), k -> new long[4]);
        int bit = ((x & 15) << 4) | (z & 15);
        long m = 1L << (bit & 63);
        if ((bits[bit >> 6] & m) != 0) return false;
        bits[bit >> 6] |= m;
        count++;
        return true;
    }

    public boolean test(int x, int z) {
        long[] bits = chunks.get(chunkKey(x, z));
        if (bits == null) return false;
        int bit = ((x & 15) << 4) | (z & 15);
        return (bits[bit >> 6] & (1L << (bit & 63))) != 0;
    }

    /** Fills a disc of the given radius (in blocks) around a column. */
    public void disc(int x, int z, double radius) {
        int r = (int) Math.ceil(radius);
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                if (dx * dx + dz * dz <= radius * radius + 0.25) set(x + dx, z + dz);
    }

    /** Adds every column of {@code o} (RD-7: a union of per-edge masks). */
    public void addAll(RoadMask o) {
        for (Map.Entry<Long, long[]> en : o.chunks.entrySet()) {
            long[] bits = chunks.computeIfAbsent(en.getKey(), k -> new long[4]), add = en.getValue();
            for (int w = 0; w < 4; w++) { count += Long.bitCount(add[w] & ~bits[w]); bits[w] |= add[w]; }
        }
    }

    public int count() {
        return count;
    }

    public int chunkCount() {
        return chunks.size();
    }

    public boolean chunkHasRoad(int chunkX, int chunkZ) {
        return chunks.containsKey(((long) chunkX << 32) ^ (chunkZ & 0xffffffffL));
    }

    public Map<Long, long[]> raw() {
        return chunks;
    }

    public void clear() {
        chunks.clear();
        count = 0;
    }
}
