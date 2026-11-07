package com.yourname.radaraddon.client.observer;

import net.minecraft.world.phys.Vec3;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Resolves terrain and followed-hull clearance together, with a fixed ray budget and no world access of its own.
 * The terrain callback returns the last safe point along a segment, or null for unavailable geometry.
 * Hull queries must treat unavailable transforms as occupied. With no verified pose the live camera holds its last frame.
 */
public final class ObserverCollision {
    public static final int MAX_RAYS = 24;
    private static final int GOALS = 10;
    private static final double EPS = 1e-5, MIN_MOVE = .001;
    private ObserverCollision() {}

    public static Vec3 resolve(Vec3 center, Vec3 desired, double outerRadius,
                               Function<Vec3, Vec3> terrainClip, Predicate<Vec3> insideHull) {
        if (terrainClip == null) return null;
        return resolve(center, desired, outerRadius, null, null, 0,
                (from, to) -> terrainClip.apply(to), insideHull, (from, to) -> true);
    }

    /**
     * previousOffset belongs to the previous target centre, while previousWorldPosition is the actual old lens.
     * Translation follows the target only after a world-terrain sweep; relative orbit steps also sweep the hull.
     * The hull predicate uses the current render transform, so it must not be applied to target translation.
     */
    public static Vec3 resolve(Vec3 center, Vec3 desired, double outerRadius,
                               Vec3 previousOffset, Vec3 previousWorldPosition, double dt,
                               BiFunction<Vec3, Vec3, Vec3> terrainClip, Predicate<Vec3> insideHull,
                               BiPredicate<Vec3, Vec3> crossesHull) {
        if (!finite(center) || !finite(desired) || !Double.isFinite(outerRadius) || outerRadius < 0
                || !Double.isFinite(dt) || dt < 0 || terrainClip == null || insideHull == null || crossesHull == null
                || (previousOffset == null) != (previousWorldPosition == null)
                || (previousOffset != null && (!finite(previousOffset) || !finite(previousWorldPosition)))) return null;
        int[] rays = {0};
        Vec3 previous = null;
        if (previousOffset != null) {
            previous = center.add(previousOffset.x, previousOffset.y, previousOffset.z);
            if (finite(previous) && insideHull.test(previous)) {
                // Rotation can engulf the previous world-relative offset. The only emergency correction is the
                // shortest exit on that same ray; never invent a top view or leave the lens inside the moving hull.
                // This correction can exceed the normal speed limit, but still requires a clear world-terrain sweep.
                Vec3 recovered = radialExit(center, previous, outerRadius, insideHull);
                if (recovered != null && safeExact(center, recovered, terrainClip, insideHull, rays)
                        && clearSegment(previousWorldPosition, recovered, terrainClip, rays)) previous = recovered;
                else return safeExact(center, previousWorldPosition, terrainClip, insideHull, rays) ? previousWorldPosition : null;
            }
            // A moving target must not carry its camera through a wall between two otherwise safe endpoints.
            if (!safeExact(center, previous, terrainClip, insideHull, rays)
                    || !clearSegment(previousWorldPosition, previous, terrainClip, rays)) {
                return safeExact(center, previousWorldPosition, terrainClip, insideHull, rays) ? previousWorldPosition : null;
            }
            if (dt == 0) return previous;
        }

        double step = Math.max(8, Math.min(160, (outerRadius + 2) * 2)) * Math.min(dt, .1);
        double angle = Math.toRadians(100) * Math.min(dt, .1);
        Vec3 wanted = desired.subtract(center);
        double radius = length(wanted);
        if (!Double.isFinite(radius) || radius < .01) return previous;
        double azimuth = Math.atan2(wanted.z, wanted.x);
        double pitch = Math.atan2(wanted.y, Math.hypot(wanted.x, wanted.z));
        double side = previous == null ? 1 : Math.signum(wrap(Math.atan2(previous.z-center.z, previous.x-center.x)-azimuth));
        if (side == 0) side = 1;
        for (int i = 0; i < GOALS && rays[0] < MAX_RAYS - (previous == null ? 0 : 3); i++) {
            // Candidates stay near the requested azimuth. No world-cardinal or fixed overhead fallback exists.
            double turn = switch (i) { case 4, 7 -> side * 10; case 5, 8 -> -side * 10; default -> 0; };
            double lift = switch (i) { case 2 -> 6; case 3, 7, 8 -> 12; case 6 -> 24; case 9 -> -6; default -> 0; };
            Vec3 at = i == 0 ? desired : polar(center, azimuth + Math.toRadians(turn),
                    clamp(pitch + Math.toRadians(lift), -Math.PI * .49, Math.PI * .49), radius + (i == 1 ? .35 : 0));
            Vec3 goal = candidate(center, at, terrainClip, insideHull, rays);
            if (goal == null) continue;
            if (previous == null) return goal;
            Vec3 next = step(center, previous, goal, step, angle);
            if (distance(previous, next) < MIN_MOVE) return previous;
            if (insideHull.test(next) || crossesHull.test(previous, next)) {
                // Long hull corners sometimes need a little more radius before the angular step is possible.
                // Move outward along the existing direction, not upward or to the opposite side of the ship.
                Vec3 offset = previous.subtract(center); double r = length(offset);
                if (r > .01) {
                    Vec3 outward = center.add(offset.x * (1 + step/r), offset.y * (1 + step/r), offset.z * (1 + step/r));
                    if (safeMove(center, previous, outward, terrainClip, insideHull, crossesHull, rays)) return outward;
                }
                continue;
            }
            if (safeMove(center, previous, next, terrainClip, insideHull, crossesHull, rays)) return next;
            // A smaller safe step approaches an obstruction without snapping to a different candidate.
            next = step(center, previous, goal, step * .5, angle * .5);
            if (distance(previous, next) >= MIN_MOVE
                    && safeMove(center, previous, next, terrainClip, insideHull, crossesHull, rays)) return next;
        }
        if (previous == null) {
            // A preserved zoom can exceed the new target's loaded terrain or the segment budget after a cut.
            // Try shorter points on the SAME requested ray; every one must still clear both hull and terrain.
            for (double factor : new double[]{.75, .5, .25, .125}) {
                Vec3 at = center.add(wanted.x * factor, wanted.y * factor, wanted.z * factor);
                Vec3 safe = candidate(center, at, terrainClip, insideHull, rays);
                if (safe != null) return safe;
            }
        }
        // A transiently blocked path keeps the freshly validated camera. Input can continue to steer away.
        return previous;
    }

    private static boolean safeMove(Vec3 center, Vec3 previous, Vec3 next,
                                    BiFunction<Vec3, Vec3, Vec3> terrainClip, Predicate<Vec3> insideHull,
                                    BiPredicate<Vec3, Vec3> crossesHull, int[] rays) {
        return !insideHull.test(next) && !crossesHull.test(previous, next)
                && safeExact(center, next, terrainClip, insideHull, rays)
                && clearSegment(previous, next, terrainClip, rays);
    }

    private static boolean safeExact(Vec3 center, Vec3 at, BiFunction<Vec3, Vec3, Vec3> clip,
                                     Predicate<Vec3> insideHull, int[] rays) {
        Vec3 safe = candidate(center, at, clip, insideHull, rays);
        return safe != null && distance(safe, at) <= EPS;
    }

    private static boolean clearSegment(Vec3 from, Vec3 to, BiFunction<Vec3, Vec3, Vec3> clip, int[] rays) {
        if (distance(from, to) <= EPS) return true;
        Vec3 end = clip(from, to, clip, rays);
        return end != null && distance(end, to) <= EPS;
    }

    private static Vec3 candidate(Vec3 center, Vec3 at, BiFunction<Vec3, Vec3, Vec3> clip,
                                  Predicate<Vec3> insideHull, int[] rays) {
        Vec3 end = clip(center, at, clip, rays);
        return end == null || insideHull.test(end) ? null : end;
    }

    private static Vec3 clip(Vec3 from, Vec3 to, BiFunction<Vec3, Vec3, Vec3> clip, int[] rays) {
        if (!finite(from) || !finite(to) || rays[0] >= MAX_RAYS) return null;
        Vec3 ray = to.subtract(from); double length = length(ray);
        if (!Double.isFinite(length) || length < EPS) return null;
        rays[0]++;
        Vec3 clipped = clip.apply(from, to);
        if (!finite(clipped)) return null;
        Vec3 along = clipped.subtract(from);
        double ux = ray.x / length, uy = ray.y / length, uz = ray.z / length;
        double distance = along.x * ux + along.y * uy + along.z * uz;
        // A callback must not move the lens past an obstruction or behind the ray origin.
        if (!Double.isFinite(distance) || distance < EPS || distance > length + EPS) return null;
        double dx = along.x - ux * distance, dy = along.y - uy * distance, dz = along.z - uz * distance;
        if (Math.hypot(Math.hypot(dx, dy), dz) > Math.max(1e-5, length * 1e-8)) return null;
        return clipped;
    }

    private static Vec3 step(Vec3 center, Vec3 from, Vec3 to, double maxDistance, double maxAngle) {
        Vec3 a = from.subtract(center), b = to.subtract(center);
        double ar = length(a), br = length(b), ay = Math.atan2(a.z, a.x), by = Math.atan2(b.z, b.x);
        double ap = Math.atan2(a.y, Math.hypot(a.x, a.z)), bp = Math.atan2(b.y, Math.hypot(b.x, b.z));
        double dy = wrap(by - ay), dp = bp - ap, dr = br - ar;
        double t = Math.min(1, maxAngle / Math.max(1e-9, Math.max(Math.abs(dy), Math.abs(dp))));
        t = Math.min(t, maxDistance / Math.max(1e-9, Math.abs(dr)));
        Vec3 next = polar(center, ay + dy*t, ap + dp*t, ar + dr*t);
        if (distance(from, next) <= maxDistance) return next;
        double lo = 0, hi = t;
        for (int i = 0; i < 16; i++) {
            double mid = (lo + hi) * .5;
            if (distance(from, polar(center, ay+dy*mid, ap+dp*mid, ar+dr*mid)) <= maxDistance) lo = mid;
            else hi = mid;
        }
        return polar(center, ay + dy*lo, ap + dp*lo, ar + dr*lo);
    }

    private static Vec3 radialExit(Vec3 center, Vec3 previous, double outerRadius, Predicate<Vec3> insideHull) {
        Vec3 d = previous.subtract(center); double r = length(d);
        if (!Double.isFinite(r) || r < .01) return null;
        // outerRadius describes the unpadded world hull. Inflation is .35 on EACH axis, so its diagonal
        // grows by up to sqrt(3)*.35, not .35. A two-block bracket safely encloses that shell before bisection.
        double lo = r, hi = Math.max(r + 2, outerRadius + 2);
        Vec3 outside = center.add(d.x * hi/r, d.y * hi/r, d.z * hi/r);
        if (!finite(outside) || insideHull.test(outside)) return null;
        // The followed hull is a convex transformed AABB; a bounded bisection finds its radial exit.
        for (int i = 0; i < 24; i++) {
            double mid = (lo + hi) * .5;
            if (insideHull.test(center.add(d.x * mid/r, d.y * mid/r, d.z * mid/r))) lo = mid;
            else hi = mid;
        }
        hi += .01;
        return center.add(d.x * hi/r, d.y * hi/r, d.z * hi/r);
    }

    private static Vec3 polar(Vec3 center, double azimuth, double pitch, double radius) {
        double horizontal = Math.cos(pitch) * radius;
        return center.add(Math.cos(azimuth) * horizontal, Math.sin(pitch) * radius, Math.sin(azimuth) * horizontal);
    }

    private static double length(Vec3 v) { return Math.hypot(Math.hypot(v.x, v.y), v.z); }
    private static double distance(Vec3 a, Vec3 b) { return length(a.subtract(b)); }
    private static double clamp(double v, double low, double high) { return Math.max(low, Math.min(high, v)); }
    private static double wrap(double angle) { return Math.atan2(Math.sin(angle), Math.cos(angle)); }

    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }
}
