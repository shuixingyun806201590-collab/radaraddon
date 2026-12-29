package com.yourname.radaraddon.cannon;

import net.minecraft.world.phys.Vec3;

/** All vectors are ship-local. The camera and world origin never affect convergence. */
public final class CannonConvergence {
    public static final int DEFAULT = 400;
    public static final double DEAD_ZONE = .25;
    private CannonConvergence() {}

    public static int meters(int distance) {
        return Math.max(100, Math.min(800, Math.round(distance / 50f) * 50));
    }

    public static Vec3 direction(Vec3 origin, Vec3 muzzle, Vec3 forward, Vec3 right, int distance) {
        if (origin == null) return forward;
        Vec3 offset = muzzle.subtract(origin);
        Vec3 up = right.cross(forward);
        double lat = offset.dot(right), height = offset.dot(up);
        if (Math.abs(lat) <= DEAD_ZONE && Math.abs(height) <= DEAD_ZONE) return forward;
        // Project the muzzle onto each dead-zone axis so a centred gun never toes out.
        double ahead = meters(distance) - offset.dot(forward);
        if (ahead <= 0) ahead = meters(distance);
        Vec3 aim = forward.scale(ahead);
        if (Math.abs(lat) > DEAD_ZONE) aim = aim.subtract(right.scale(lat));
        if (Math.abs(height) > DEAD_ZONE) aim = aim.subtract(up.scale(height));
        return aim.normalize();
    }
}
