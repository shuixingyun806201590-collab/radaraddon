package com.yourname.radaraddon.client.eo;

/**
 * Where a warhead camera may sit so it is in front of the weapon's own model, and when a weapon is still on its
 * rail. Collision boxes are much smaller than the meshes (bread missiles 0.5, ordnance 0.8 against 1.5-3.5 block
 * half-lengths), so a box-based offset left the eye inside the missile. Pure: no Minecraft types.
 */
public final class EoSeekerEye {
    /** Clearance in front of the nose, blocks. */
    public static final double MARGIN = 0.6;
    /** Reach that cleared bread missiles in the full-screen warhead view. */
    public static final double MIN_REACH = 2.6;
    public static final double RAIL_SPEED = 0.35;
    public static final int RAIL_TICKS = 120;

    private EoSeekerEye() {}

    /**
     * Distance from the entity origin to the camera along the body axis. Modular ordnance is centred on its origin
     * and {@code segments * 0.5} long each way; others use the box estimate with a floor.
     */
    public static double reach(double bbWidth, double bbHeight, int segments) {
        if (segments > 0) return Math.max(MIN_REACH, segments * 0.5 + MARGIN);
        double box = bbWidth * 0.85 + bbHeight * 0.55;
        return Math.max(MIN_REACH, Double.isFinite(box) ? box : MIN_REACH);
    }

    /** Still seated or creeping off the rail: no useful picture, only the rack and the aircraft. */
    public static boolean onRail(double speedPerTick, int ageTicks) {
        return Double.isFinite(speedPerTick) && speedPerTick < RAIL_SPEED && ageTicks >= 0 && ageTicks < RAIL_TICKS;
    }
}
