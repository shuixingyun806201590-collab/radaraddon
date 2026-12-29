package com.yourname.radaraddon.cannon;

import java.util.UUID;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Distances are in world blocks. The caller clips the tick segment to its first solid contact. */
final class CannonVtFuse {
    static final double MIN_DISTANCE = 12;
    static final int MIN_TICKS = 2;
    static final double MISS = Double.POSITIVE_INFINITY;

    private CannonVtFuse() {}

    static boolean protectedTarget(UUID operator, UUID entity, long own, long other) {
        return (operator != null && operator.equals(entity)) || (own != 0 && own == other);
    }

    static boolean armed(Vec3 muzzle, Vec3 point) {
        return muzzle.distanceToSqr(point) >= MIN_DISTANCE * MIN_DISTANCE;
    }

    /** Interpolate the exit from the safety sphere, even if a single tick spans the boundary. */
    static double armedFrom(Vec3 muzzle, Vec3 start, Vec3 end, int ticks, double armingDistance) {
        double safe = Math.max(MIN_DISTANCE, armingDistance);
        if (ticks < MIN_TICKS || muzzle.distanceToSqr(end) < safe * safe) return MISS;
        if (muzzle.distanceToSqr(start) >= safe * safe) return 0;
        Vec3 offset = start.subtract(muzzle), step = end.subtract(start);
        double a = step.lengthSqr(), b = offset.dot(step);
        if (a == 0) return MISS;
        return Math.min(1, (Math.sqrt(b*b + a * (safe * safe - offset.lengthSqr())) - b) / a);
    }

    /** First time a sphere swept along the armed portion touches the target's actual hitbox.
     * Distance to a box is convex. Find its minimum, then the entry on the decreasing side.
     * Using a box inflated on three axes alone would also trigger through its square corners. */
    static double entry(Vec3 start, Vec3 end, double armedFrom, AABB box, double radius) {
        if (!(radius > 0) || !(armedFrom >= 0 && armedFrom <= 1)) return MISS;
        double dx = end.x-start.x, dy = end.y-start.y, dz = end.z-start.z;
        double r2 = radius*radius, low = armedFrom, high = 1;
        if (distance(start, dx, dy, dz, low, box) <= r2) return low;
        for (int n=0; n<34; n++) {
            double t = (low+high)*.5;
            double slope = dx * gap(start.x+dx*t, box.minX, box.maxX)
                    + dy * gap(start.y+dy*t, box.minY, box.maxY)
                    + dz * gap(start.z+dz*t, box.minZ, box.maxZ);
            if (slope < 0) low = t;
            else high = t;
        }
        if (distance(start, dx, dy, dz, high, box) > r2 + 1e-10) return MISS;
        low = armedFrom;
        for (int n=0; n<34; n++) {
            double t = (low+high)*.5;
            if (distance(start, dx, dy, dz, t, box) > r2) low = t;
            else high = t;
        }
        return high;
    }

    private static double gap(double x, double min, double max) {
        return x < min ? x-min : x > max ? x-max : 0;
    }

    private static double distance(Vec3 start, double dx, double dy, double dz, double t, AABB box) {
        double x = gap(start.x+dx*t, box.minX, box.maxX);
        double y = gap(start.y+dy*t, box.minY, box.maxY);
        double z = gap(start.z+dz*t, box.minZ, box.maxZ);
        return x*x + y*y + z*z;
    }
}
