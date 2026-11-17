package com.yourname.radaraddon.hullwalk.mc;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;

/**
 * Shared hull walking (CREW-P1b card 3.15, R11): the angle between a ship's up and the world's up. Routes assume the hull's
 * "up" is the world's; a vehicle parked on a slope or on its side is not walked (TK-019: 12 degrees untested). Top-level.
 */
public final class HullUp {
    private HullUp() {}

    /** Degrees between the ship's up axis and the world's; NaN when unknown. */
    public static double tiltDeg(Object ship) {
        if (ship == null) return Double.NaN;
        Vec3 up = VsPhysics.directionToWorld(ship, new Vec3(0, 1, 0), false);
        if (up == null || up.lengthSqr() < 1e-9) return Double.NaN;
        double c = Math.max(-1, Math.min(1, up.normalize().y));
        return Math.toDegrees(Math.acos(c));
    }
}
