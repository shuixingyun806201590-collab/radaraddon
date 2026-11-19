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

    /**
     * User 11-19 ("自动识别炮镜位置": a saved turret's modern scope had no binding, the crew got the plain sight): the mount an
     * UNBOUND modern scope at {@code scope} belongs to - the one it would auto-bind to on placement: the nearest scope mount
     * (CBC mount or turret trunnion) within the block's bind radius (a cube of {@code radius}, squared distance below
     * {@code radius}² + 1, as ModernCannonScopeBlockEntity.findNearestMount), ties to the lowest position. {@code mounts}:
     * {x, y, z} each (null entries skipped). Index into {@code mounts}, -1 if none in reach.
     */
    public static int bindTarget(int[] scope, int[][] mounts, int radius) {
        int best = -1;
        long bestD = (long) radius * radius + 1;
        for (int i = 0; scope != null && mounts != null && i < mounts.length; i++) {
            int[] m = mounts[i];
            if (m == null || m.length < 3) continue;
            long dx = m[0] - scope[0], dy = m[1] - scope[1], dz = m[2] - scope[2];
            if (Math.abs(dx) > radius || Math.abs(dy) > radius || Math.abs(dz) > radius) continue;
            long d = dx * dx + dy * dy + dz * dz;
            if (d > bestD || d == bestD && best < 0) continue;
            if (d == bestD && !before(m[0], m[1], m[2], mounts[best][0], mounts[best][1], mounts[best][2])) continue;
            bestD = d;
            best = i;
        }
        return best;
    }

    /** User 11-19: an unbound modern scope (no mount, not a weapon station's) is the crew's for the mount it would bind to. */
    public static boolean countsUnbound(boolean bound, boolean rcws, boolean bindsHere) {
        return !bound && !rcws && bindsHere;
    }

    /** The sight kind: a modern one wins over T0; none of either → the P3 sight. */
    public static int choose(int modernKind, boolean t0Hung) {
        if (modernKind == CrewGunOptics.KIND_M1_DAY || modernKind == CrewGunOptics.KIND_M1_TIS) return modernKind;
        return t0Hung ? CrewGunOptics.KIND_T0 : CrewGunOptics.KIND_NONE;
    }
}
