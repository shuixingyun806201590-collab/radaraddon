package com.yourname.radaraddon.campaign.road;

import java.util.HashMap;

/**
 * GV-16: the pavement height of the built road, per centerline sample, indexed by 16×16 chunk — so the ground AI can find the road where
 * the world heightmap does not show it: in an RD-3 tunnel (a bore under a hill: the heightmap top is the hill) the nav terrain asks
 * {@link #y} for the column and drives on the pavement it gives. Each sample stores x, z and the centerline y ("the first free block
 * above the pavement", {@link RoadLine#y}). A query looks at the samples of the chunks within the radius and answers the nearest one's
 * y. A zone network is ~15 k samples: a few hundred small arrays. Not thread-safe (server thread, like {@link RoadMask}). Top-level class.
 */
public final class RoadDeck {
    /** No built road sample within the radius. */
    public static final int NONE = Integer.MIN_VALUE;
    private final HashMap<Long, int[]> chunks = new HashMap<>();
    private int count;

    static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xffffffffL);
    }

    /** Adds a centerline sample: column (x, z), first free block above its pavement y. */
    public void add(int x, int z, int y) {
        long key = chunkKey(x >> 4, z >> 4);
        int[] a = chunks.get(key);
        if (a == null) {
            a = new int[1 + 3 * 8];
            chunks.put(key, a);
        }
        int n = a[0];
        if (1 + 3 * (n + 1) > a.length) {
            a = java.util.Arrays.copyOf(a, 1 + 3 * Math.max(n + 1, n * 2));
            chunks.put(key, a);
        }
        a[1 + 3 * n] = x;
        a[2 + 3 * n] = z;
        a[3 + 3 * n] = y;
        a[0] = n + 1;
        count++;
    }

    /** y of the nearest sample within {@code radius} blocks of column (x, z) ("first free block above the pavement"), else {@link #NONE}. */
    public int y(int x, int z, double radius) {
        int r = (int) Math.ceil(radius);
        double best = radius * radius + 0.25;
        int out = NONE;
        for (int cx = (x - r) >> 4; cx <= (x + r) >> 4; cx++) {
            for (int cz = (z - r) >> 4; cz <= (z + r) >> 4; cz++) {
                int[] a = chunks.get(chunkKey(cx, cz));
                if (a == null) continue;
                for (int i = 0; i < a[0]; i++) {
                    double dx = a[1 + 3 * i] - x, dz = a[2 + 3 * i] - z, d = dx * dx + dz * dz;
                    if (d <= best) {
                        best = d;
                        out = a[3 + 3 * i];
                    }
                }
            }
        }
        return out;
    }

    public int count() {
        return count;
    }

    public void clear() {
        chunks.clear();
        count = 0;
    }
}
