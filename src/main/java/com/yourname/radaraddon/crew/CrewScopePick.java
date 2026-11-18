package com.yourname.radaraddon.crew;

/**
 * SCOPE-M1 (card 3.1.4, 3.7 #9b, CREW 11-18): which sight a crew gun uses, written down (never the scan order). A modern scope
 * block bound to the gun's mount beats a T0 scope hung on it (the player placed and bound it to this very gun); several modern
 * scopes bound to one mount: the lowest block position (x, then y, then z). A modern scope block bound to a weapon station
 * ({@code rcws}) is never a gun's sight. Kinds by registry path: {@code cannonscope_1} = M1 day (I type), {@code cannonscope_2}
 * = M1 with thermal (II type), card 7 Q3. Pure (no Minecraft). Top-level.
 */
public final class CrewScopePick {
    private CrewScopePick() {}

    /** {@link CrewGunOptics} kind of a modern scope block by its registry path; {@code KIND_NONE} if not one. */
    public static int kindOfId(String path) {
        if ("cannonscope_1".equals(path)) return CrewGunOptics.KIND_M1_DAY;
        if ("cannonscope_2".equals(path)) return CrewGunOptics.KIND_M1_TIS;
        if ("cannon_scope".equals(path)) return CrewGunOptics.KIND_T0;
        return CrewGunOptics.KIND_NONE;
    }

    /** A modern scope block counts for the mount: bound to it, and not to a weapon station. */
    public static boolean counts(boolean boundToThisMount, boolean rcws) {
        return boundToThisMount && !rcws;
    }

    /** True when {@code a} (x, y, z) sorts before {@code b}. */
    public static boolean before(int ax, int ay, int az, int bx, int by, int bz) {
        if (ax != bx) return ax < bx;
        if (ay != by) return ay < by;
        return az < bz;
    }

    /** Index of the lowest position among {@code xyz} ({x, y, z} each), -1 if none. */
    public static int lowest(int[][] xyz) {
        int best = -1;
        for (int i = 0; xyz != null && i < xyz.length; i++) {
            if (xyz[i] == null || xyz[i].length < 3) continue;
            if (best < 0 || before(xyz[i][0], xyz[i][1], xyz[i][2], xyz[best][0], xyz[best][1], xyz[best][2])) best = i;
        }
        return best;
    }

    /** The sight kind: a modern one wins over T0; none of either → the P3 sight. */
    public static int choose(int modernKind, boolean t0Hung) {
        if (modernKind == CrewGunOptics.KIND_M1_DAY || modernKind == CrewGunOptics.KIND_M1_TIS) return modernKind;
        return t0Hung ? CrewGunOptics.KIND_T0 : CrewGunOptics.KIND_NONE;
    }
}
