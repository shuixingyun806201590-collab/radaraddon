package com.yourname.radaraddon.campaign.soldier;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * SOLDIER-2 (user 11-09 "ai 就是喜欢刷在无路可走的房子里面"): can a soldier standing at a cell walk out into the open? Flood over
 * standable cells (four ways; a step up of one, a drop of up to two; wooden doors pass, SoldierWorld) for at most a node budget:
 * reaching an open cell (sky above, SoldierGround.open) at least {@link #OUT} cells from the start means a way out; a start that
 * is itself open passes when its connected area holds at least {@link #MIN_REGION} cells (not a walled yard or pit). A sealed
 * room fails. Reads only what SoldierGround answers (loaded chunks). Pure Java, top-level.
 */
public final class SoldierReach {
    public static final int MAX_NODES = 320, MIN_REGION = 24, OUT = 3;
    public static final int WAY_OUT = 0, OPEN_AREA = 1, SEALED = 2, TOO_SMALL = 3, BUDGET = 4;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[] RISE = {0, 1, -1, -2};

    private SoldierReach() {}

    /** True for the results a soldier may be placed at. */
    public static boolean ok(int result) {
        return result == WAY_OUT || result == OPEN_AREA;
    }

    /** Result for a soldier at (x, y, z) (feet cell); maxNodes caps the cells visited (SoldierPathBudget.FLOOD_PER_TICK shares it). */
    public static int check(SoldierGround g, int x, int y, int z, int maxNodes) {
        return check(g, x, y, z, maxNodes, null);
    }

    /** As above; used[0] gets the cells visited (for the shared budget). */
    public static int check(SoldierGround g, int x, int y, int z, int maxNodes, int[] used) {
        int[] n = used != null ? used : new int[1];
        n[0] = 0;
        int r = flood(g, x, y, z, maxNodes, n);
        return r;
    }

    private static int flood(SoldierGround g, int x, int y, int z, int maxNodes, int[] used) {
        if (!g.standable(x, y, z)) return SEALED;
        boolean startOpen = g.open(x, y, z);
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{x, y, z});
        seen.add(key(x, y, z));
        int visited = 0;
        while (!q.isEmpty()) {
            int[] c = q.pollFirst();
            used[0] = ++visited;
            if (visited > maxNodes) return startOpen ? OPEN_AREA : BUDGET;
            if (!startOpen && g.open(c[0], c[1], c[2]) && Math.abs(c[0] - x) + Math.abs(c[2] - z) >= OUT) return WAY_OUT;
            if (startOpen && visited >= MIN_REGION) return OPEN_AREA;
            for (int[] d : DIRS) {
                int nx = c[0] + d[0], nz = c[2] + d[1];
                for (int r : RISE) {
                    int ny = c[1] + r;
                    if (!g.standable(nx, ny, nz)) continue;
                    if (seen.add(key(nx, ny, nz))) q.addLast(new int[]{nx, ny, nz});
                    break;
                }
            }
        }
        return startOpen ? TOO_SMALL : SEALED;
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }
}
