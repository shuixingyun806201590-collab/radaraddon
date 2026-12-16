package com.yourname.radaraddon.campaign.city;

import java.util.BitSet;

/** V55. Discover water bodies once, before any drainage can separate a shallow reach from its river.
 * Use the saved survey, including the rim, so replay never depends on chunks outside the snapshot.
 * Diagonals count for protection. Only short, isolated pools can be filled. */
final class CityChannels implements CityTerrain {
    private final CityTerrain source;
    private final int x0, z0, width;
    private final BitSet protectedWater;

    CityChannels(CityTerrain source, int cx, int cz, int radius) {
        this.source = source;
        width = CityHeights.span(radius);
        x0 = cx - width / 2;
        z0 = cz - width / 2;
        BitSet wet = new BitSet(width * width);
        protectedWater = new BitSet(width * width);
        for (int i = 0; i < width; i++)
            for (int j = 0; j < width; j++)
                if (source.wet(x0 + i, z0 + j)) wet.set(i * width + j);
        int[] queue = new int[wet.cardinality()];
        for (int start = wet.nextSetBit(0); start >= 0; start = wet.nextSetBit(start + 1)) {
            int count = 1, minX = width, maxX = 0, minZ = width, maxZ = 0;
            wet.clear(start);
            queue[0] = start;
            for (int next = 0; next < count; next++) {
                int i = queue[next] / width, j = queue[next] % width;
                minX = Math.min(minX, i); maxX = Math.max(maxX, i);
                minZ = Math.min(minZ, j); maxZ = Math.max(maxZ, j);
                for (int a = Math.max(0, i - 1); a <= Math.min(width - 1, i + 1); a++)
                    for (int b = Math.max(0, j - 1); b <= Math.min(width - 1, j + 1); b++) {
                        int k = a * width + b;
                        if (wet.get(k)) {
                            wet.clear(k);
                            queue[count++] = k;
                        }
                    }
            }
            if (count > CityPlanner.PONDS || maxX - minX >= 24 || maxZ - minZ >= 24
                    || minX == 0 || minZ == 0 || maxX == width - 1 || maxZ == width - 1)
                for (int i = 0; i < count; i++) protectedWater.set(queue[i]);
        }
    }

    @Override public int ground(int x, int z) { return source.ground(x, z); }
    @Override public int water(int x, int z) { return source.water(x, z); }
    @Override public int seaLevel() { return source.seaLevel(); }
    @Override public boolean blocked(int x, int z) { return source.blocked(x, z); }
    @Override public boolean channel(int x, int z) {
        int i = x - x0, j = z - z0;
        return i < 0 || j < 0 || i >= width || j >= width ? source.wet(x, z) : protectedWater.get(i * width + j);
    }
}
