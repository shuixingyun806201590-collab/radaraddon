package com.yourname.radaraddon.client.observer;

import net.minecraft.world.phys.Vec3;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Resolves terrain and followed-hull clearance together, with a fixed ray budget and no world access of its own.
 * The terrain callback returns the last safe point along centre-to-candidate, or null for unavailable geometry.
 * Hull queries must treat unavailable transforms as occupied. No safe candidate means the caller exits the camera.
 */
public final class ObserverCollision {
    public static final int MAX_RAYS = 8;
    private ObserverCollision() {}

    public static Vec3 resolve(Vec3 center, Vec3 desired, double outerRadius,
                               Function<Vec3, Vec3> terrainClip, Predicate<Vec3> insideHull) {
        if (!finite(center) || !finite(desired) || !Double.isFinite(outerRadius) || outerRadius < 0
                || terrainClip == null || insideHull == null) return null;
        Vec3 safe = candidate(center, desired, terrainClip, insideHull);
        if (safe != null) return safe;
        double r = outerRadius + 2;
        // Every fallback starts beyond the hull's enclosing radius. Clipping may pull it inward again,
        // so clearance is checked AFTER every ray, never repaired by pushing through a terrain obstruction.
        for (int i = 0; i < MAX_RAYS - 1; i++) {
            Vec3 at = switch (i) {
                case 0 -> center.add(0, r, 0);
                case 1 -> center.add(r, r * .6, 0);
                case 2 -> center.add(-r, r * .6, 0);
                case 3 -> center.add(0, r * .6, r);
                case 4 -> center.add(0, r * .6, -r);
                case 5 -> center.add(r * .75, r * .75, r * .75);
                case 6 -> center.add(-r * .75, r * .75, -r * .75);
                default -> throw new AssertionError(i);
            };
            safe = candidate(center, at, terrainClip, insideHull);
            if (safe != null) return safe;
        }
        return null;
    }

    private static Vec3 candidate(Vec3 center, Vec3 at, Function<Vec3, Vec3> terrainClip, Predicate<Vec3> insideHull) {
        if (!finite(at)) return null;
        Vec3 ray = at.subtract(center);
        double length = Math.hypot(Math.hypot(ray.x, ray.y), ray.z);
        if (!Double.isFinite(length) || length < .01) return null;
        Vec3 clipped = terrainClip.apply(at);
        if (!finite(clipped)) return null;
        Vec3 along = clipped.subtract(center);
        double ux = ray.x / length, uy = ray.y / length, uz = ray.z / length;
        double distance = along.x * ux + along.y * uy + along.z * uz;
        // A callback must not move the lens past an obstruction or behind the ray origin.
        if (!Double.isFinite(distance) || distance < .01 || distance > length + 1e-5) return null;
        double dx = along.x - ux * distance, dy = along.y - uy * distance, dz = along.z - uz * distance;
        if (Math.hypot(Math.hypot(dx, dy), dz) > Math.max(1e-5, length * 1e-8)) return null;
        return insideHull.test(clipped) ? null : clipped;
    }

    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }
}
