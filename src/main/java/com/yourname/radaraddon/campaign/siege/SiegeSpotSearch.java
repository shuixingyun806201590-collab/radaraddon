package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S5 (11-12 audit): every hull centre round an origin, nearest first, whose square ({@code half}: the blueprint's largest half
 * extent + 1, rotation-proof) stands on level ground - each column at the centre's top or one lower ({@link SiegeSpotCheck#column}),
 * solid under it, clear {@code height} blocks over the centre's floor. The 11-06 search tried 97 points on 4 m rings in 8 directions:
 * the 13-wide square fits a town's 15-wide main street only with its centre within a block of the middle line (and the plaza, and
 * junctions), which those points almost never hit - most defenders waited for ever. This tries every block within {@link #REACH} of the
 * origin on one patch read ({@link SiegeSpotPatch}). The caller still checks the town sector, nodes, spawn, players, street level,
 * water at the centre, other tanks and vehicles. Pure Java, top-level.
 */
public final class SiegeSpotSearch {
    /** Centres tried round each origin (metres). */
    public static final int REACH = 24;
    /** Offsets (dx, dz) within REACH, nearest first (ties in a fixed order). */
    private static final int[] DX, DZ;

    static {
        int n = 0;
        long[] keys = new long[(2 * REACH + 1) * (2 * REACH + 1)];
        for (int dz = -REACH; dz <= REACH; dz++) {
            for (int dx = -REACH; dx <= REACH; dx++) {
                int d2 = dx * dx + dz * dz;
                if (d2 > REACH * REACH) continue;
                keys[n++] = ((long) d2 << 32) | ((long) (dz + REACH) << 16) | (dx + REACH);
            }
        }
        keys = java.util.Arrays.copyOf(keys, n);
        java.util.Arrays.sort(keys);
        DX = new int[n];
        DZ = new int[n];
        for (int i = 0; i < n; i++) {
            DX[i] = (int) (keys[i] & 0xFFFF) - REACH;
            DZ[i] = (int) ((keys[i] >> 16) & 0xFFFF) - REACH;
        }
    }

    private SiegeSpotSearch() {
    }

    /** Offsets in the order they are tried. */
    public static int count() {
        return DX.length;
    }

    public static int dx(int k) {
        return DX[k];
    }

    public static int dz(int k) {
        return DZ[k];
    }

    /** The first offset k ≥ from (nearest first) whose centre (cx + dx, cz + dz) fits, -1 when none is left. */
    public static int next(SiegeSpotPatch p, int half, int height, int cx, int cz, int from) {
        for (int k = Math.max(0, from); k < DX.length; k++) if (fits(p, half, height, cx + DX[k], cz + DZ[k])) return k;
        return -1;
    }

    /** The hull's floor at centre (x, z): the highest column top under its square; {@link Integer#MIN_VALUE} if any is unknown. */
    public static int floor(SiegeSpotPatch p, int half, int x, int z) {
        int floor = Integer.MIN_VALUE;
        for (int dz = -half; dz <= half; dz++) {
            for (int dx = -half; dx <= half; dx++) {
                int t = p.topAt(x + dx, z + dz);
                if (t == Integer.MIN_VALUE) return Integer.MIN_VALUE;
                floor = Math.max(floor, t);
            }
        }
        return floor;
    }

    /**
     * The hull's square at centre (x, z) stands on solid ground no column of which rises over its floor ({@link #floor}) or lies more
     * than {@link SiegeSpotCheck#DROP} under it, clear {@code height} blocks over the floor.
     */
    public static boolean fits(SiegeSpotPatch p, int half, int height, int x, int z) {
        int centre = p.topAt(x, z);
        if (centre == Integer.MIN_VALUE) return false;
        // corners and edge middles first: in a street too narrow for the square they are the walls (an early no before the full floor)
        for (int dz = -half; dz <= half; dz += half) {
            for (int dx = -half; dx <= half; dx += half) {
                int t = p.topAt(x + dx, z + dz);
                if (t == Integer.MIN_VALUE || Math.abs(t - centre) > SiegeSpotCheck.DROP) return false;
            }
        }
        int floor = floor(p, half, x, z);
        if (floor == Integer.MIN_VALUE) return false;
        for (int dz = -half; dz <= half; dz++) {
            for (int dx = -half; dx <= half; dx++) {
                int i = p.index(x + dx, z + dz);
                if (SiegeSpotCheck.column(p.top[i], p.solid[i], floor) != SiegeSpotCheck.OK) return false;
                if (p.ceil[i] < floor + height) return false;
            }
        }
        return true;
    }
}
