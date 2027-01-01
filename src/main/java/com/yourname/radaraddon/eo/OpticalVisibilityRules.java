package com.yourname.radaraddon.eo;

/** Pure occlusion decision used after exact geometry, before any target measurement is published. */
public final class OpticalVisibilityRules {
    private OpticalVisibilityRules() {}
    static final double MOUNT_RANGE_SQ = 12 * 12;
    static boolean ignoreMount(boolean own, boolean turret, double distanceSq) {
        return own && turret && distanceSq >= 0 && distanceSq <= MOUNT_RANGE_SQ;
    }
    public static OpticalVisibility surface(long hitShip, long ownerShip, boolean hasSurface, OpticalVisibility status) {
        if (status == OpticalVisibility.CLEAR && hasSurface && ownerShip > 0 && hitShip == ownerShip)
            return OpticalVisibility.BLOCKED;
        return status;
    }
    public static OpticalVisibility observed(OpticalTargetKind targetKind, OpticalVisibility ray,
                                            boolean hasHit, boolean sameIdentity, double separationSquared) {
        if (ray == null || ray == OpticalVisibility.UNKNOWN || !Double.isFinite(separationSquared)) return OpticalVisibility.UNKNOWN;
        if (ray == OpticalVisibility.BLOCKED) return OpticalVisibility.BLOCKED;
        if (!hasHit) return OpticalVisibility.CLEAR;
        if (!sameIdentity && separationSquared > .04) return OpticalVisibility.BLOCKED;
        if (separationSquared > .25 && targetKind != OpticalTargetKind.ENTITY && targetKind != OpticalTargetKind.MUNITION)
            return OpticalVisibility.BLOCKED;
        return OpticalVisibility.CLEAR;
    }
}
