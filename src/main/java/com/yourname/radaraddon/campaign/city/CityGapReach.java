package com.yourname.radaraddon.campaign.city;

import java.util.Arrays;

/** Bounded eight-neighbour search, reused by one planner. No key boxing or
 * per-cell queue entries. A rejected cell stays blocked for this query only. */
final class CityGapReach {
    interface Ground { boolean free(int x, int z); }

    private final int radius, side;
    private final byte[] depth;
    private final int[] queue;
    private int originX, originZ;

    CityGapReach(int radius) {
        if (radius < 0 || radius >= Byte.MAX_VALUE) throw new IllegalArgumentException("radius");
        this.radius = radius;
        this.side = radius * 2 + 1;
        depth = new byte[side * side];
        queue = new int[depth.length];
    }

    CityGapReach search(int x, int z, Ground ground) {
        Arrays.fill(depth, (byte) 0);
        originX = x - radius;
        originZ = z - radius;
        queue[0] = radius * side + radius;
        depth[queue[0]] = 1; // The start belongs to the patch even if it is occupied.
        int tail = 1;
        for (int i = 0; i < tail; i++) {
            int row = queue[i], d = depth[row];
            if (d > radius) continue;
            // Only interior cells can have distance strictly less than radius.
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int next = row + dx * side + dz;
                    if (depth[next] != 0) continue;
                    if (ground.free(originX + next / side, originZ + next % side)) {
                        depth[next] = (byte) (d + 1);
                        queue[tail++] = next;
                    } else {
                        depth[next] = -1;
                    }
                }
            }
        }
        return this;
    }

    boolean contains(int x, int z) {
        int ix = x - originX, iz = z - originZ;
        return ix >= 0 && ix < side && iz >= 0 && iz < side && depth[ix * side + iz] > 0;
    }
}
