package com.yourname.radaraddon.campaign.soldier;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * SOLDIER-4A (PL-022 #14): the nearest cell with something over it (a roof, a balcony, a tree crown: SoldierGround.open is
 * false) a soldier can walk to, searched breadth-first over standable cells (a step up or down of one block) from where it
 * stands; at most {@code max} cells (taken from the shared flood budget). {@code free} rejects cells too close to a squad mate's
 * spot. Pure Java, top-level.
 */
public final class SoldierRoof {
    private SoldierRoof() {}

    /** {x, y, z} of the spot, or null; used[0] = cells visited. */
    public static int[] find(SoldierGround g, int x, int y, int z, int max, BiPredicate<Integer, Integer> free, int[] used) {
        ArrayDeque<int[]> q = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        q.add(new int[]{x, y, z});
        seen.add(SoldierReach.key(x, y, z));
        int n = 0;
        try {
            while (!q.isEmpty() && n < max) {
                int[] c = q.poll();
                n++;
                if (!g.open(c[0], c[1], c[2]) && free.test(c[0], c[2])) return c;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    for (int dy = -1; dy <= 1; dy++) {
                        int nx = c[0] + d[0], ny = c[1] + dy, nz = c[2] + d[1];
                        if (!g.standable(nx, ny, nz) || !seen.add(SoldierReach.key(nx, ny, nz))) continue;
                        q.add(new int[]{nx, ny, nz});
                        break;
                    }
                }
            }
            return null;
        } finally {
            if (used != null && used.length > 0) used[0] = n;
        }
    }
}
