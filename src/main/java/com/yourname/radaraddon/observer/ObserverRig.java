package com.yourname.radaraddon.observer;

/**
 * Stateless cinematic framing. Inputs are world-space centre, forward/up directions and
 * local half extents (right/up/forward). Forward cross up is right. The caller supplies
 * interpolated target transforms, applies world collision clipping and smooths the returned
 * pose; this class does not read a world, load a chunk or allocate game objects.
 */
public final class ObserverRig {
    public static final double MIN_DISTANCE_SCALE = 0.10;
    public static final double MAX_DISTANCE_SCALE = 16.0;
    public static final double MIN_FOV_DEGREES = 15.0;
    public static final double MAX_FOV_DEGREES = 110.0;
    public static final double DEFAULT_FOV_DEGREES = 62.0;
    public static final double MIN_HULL_CLEARANCE = 0.35;
    private static final double LN_2 = Math.log(2.0);
    private static final double EPS = 1.0e-12;
    private static final double BOUNDARY_EPS = 0.001;

    private ObserverRig() {}

    public static ObserverPose solve(ObserverView view,
            double cx, double cy, double cz, double fx, double fy, double fz,
            double ux, double uy, double uz, double halfWidth, double halfHeight,
            double halfLength, double distanceScale, double orbitDegrees, double fovDegrees) {
        // Far outside any supported world coordinates: only an arithmetic overflow guard,
        // not a limit on actual ships or targets accepted by the observer.
        cx = bounded(cx, -1.0e150, 1.0e150, 0);
        cy = bounded(cy, -1.0e150, 1.0e150, 0);
        cz = bounded(cz, -1.0e150, 1.0e150, 0);
        double fl = length(fx, fy, fz);
        if (!Double.isFinite(fl) || fl < EPS) { fx = 0; fy = 0; fz = 1; }
        else { fx /= fl; fy /= fl; fz /= fl; }
        double ul = length(ux, uy, uz);
        if (!Double.isFinite(ul) || ul < EPS) { ux = 0; uy = 1; uz = 0; }
        else { ux /= ul; uy /= ul; uz /= ul; }
        double dot = fx * ux + fy * uy + fz * uz;
        ux -= fx * dot; uy -= fy * dot; uz -= fz * dot;
        ul = length(ux, uy, uz);
        if (ul < EPS) {
            // Select a nonparallel reference even when forward is vertical.
            ux = 0; uy = Math.abs(fy) < 0.9 ? 1 : 0; uz = uy == 0 ? 1 : 0;
            dot = fx * ux + fy * uy + fz * uz;
            ux -= fx * dot; uy -= fy * dot; uz -= fz * dot;
            ul = length(ux, uy, uz);
        }
        ux /= ul; uy /= ul; uz /= ul;
        double rx = fy * uz - fz * uy, ry = fz * ux - fx * uz, rz = fx * uy - fy * ux;
        double horizontal = Math.hypot(fx, fz);
        double hx = horizontal > EPS ? fx / horizontal : 0;
        double hz = horizontal > EPS ? fz / horizontal : 1;
        double w = extent(halfWidth), h = extent(halfHeight), l = extent(halfLength);
        double radius = length(w, h, l);
        double scale = bounded(distanceScale, MIN_DISTANCE_SCALE, MAX_DISTANCE_SCALE, 1);
        double fov = bounded(fovDegrees, MIN_FOV_DEGREES, MAX_FOV_DEGREES, DEFAULT_FOV_DEGREES);
        // Frame the unzoomed preset first. Dolly zoom below scales only the gap outside
        // the hull, so a long ship's bounding sphere cannot prevent a side/wing close-up.
        double distance = radius * 1.15 / Math.sin(Math.toRadians(fov * 0.5));
        double px, py, pz, tx = 0, ty = 0, tz = 0, roll = 0;
        if (view == null) view = ObserverView.CHASE;
        switch (view) {
            case CHASE, WEAPON -> {
                // WEAPON frames a munition through WeaponChaseRig; framing a vehicle with it falls back to the chase.
                // Follow the tail and belly in the vehicle's own axes, including dives
                // and inverted flight. Position follows attitude; fixed roll is not a
                // full horizon-stabilizing gimbal.
                px = -fx * distance - ux * distance * 0.10;
                py = -fy * distance - uy * distance * 0.10;
                pz = -fz * distance - uz * distance * 0.10;
                tx = -ux * h * 0.10; ty = -uy * h * 0.10; tz = -uz * h * 0.10;
            }
            case FRONT -> {
                // A near-centre-height head-on shot, slightly below the nose.
                px = fx * distance - ux * h * 0.25;
                py = fy * distance - uy * h * 0.25;
                pz = fz * distance - uz * h * 0.25;
            }
            case WING_LEFT, WING_RIGHT -> {
                double side = view == ObserverView.WING_LEFT ? -1 : 1;
                double clearance = Math.max(0.75, Math.hypot(w, h) * 0.25);
                double right = side * (w + clearance), up = -h - clearance * 0.65;
                double fore = -l * 0.10;
                px = rx * right + ux * up + fx * fore;
                py = ry * right + uy * up + fy * fore;
                pz = rz * right + uz * up + fz * fore;
                // Aim inboard, upward and forward; never aim farther out from the wing.
                tx = rx * side * w * 0.3 + ux * h * 0.25 + fx * l * 0.35;
                ty = ry * side * w * 0.3 + uy * h * 0.25 + fy * l * 0.35;
                tz = rz * side * w * 0.3 + uz * h * 0.25 + fz * l * 0.35;
                roll = -side * 3;
            }
            case SIDE_LEFT, SIDE_RIGHT -> {
                double side = view == ObserverView.SIDE_LEFT ? -1 : 1;
                px = rx * side * distance - fx * distance * 0.15 + ux * distance * 0.05;
                py = ry * side * distance - fy * distance * 0.15 + uy * distance * 0.05;
                pz = rz * side * distance - fz * distance * 0.15 + uz * distance * 0.05;
            }
            case TOP -> {
                // A small aft offset keeps yaw defined instead of a singular straight-down look.
                px = -hx * distance * 0.18; py = distance; pz = -hz * distance * 0.18;
            }
            case ORBIT -> {
                double angle = Math.toRadians(wrapDegrees(orbitDegrees));
                double forward = Math.cos(angle) * distance, right = Math.sin(angle) * distance;
                px = -hx * forward - hz * right;
                py = distance * 0.25;
                pz = -hz * forward + hx * right;
            }
            default -> throw new AssertionError(view);
        }
        if (Math.hypot(tx - px, tz - pz) < 0.01) {
            // Degenerate orientations must not turn atan2(0,0) into an arbitrary yaw jump.
            // Establish the ray before dollying so zoom does not change its heading.
            px -= hx * Math.max(0.1, radius * 0.1);
            pz -= hz * Math.max(0.1, radius * 0.1);
        }

        // All aim points are inside the hull. Find the exit of their ray through the
        // inflated local box, then scale the remaining gap, preserving the exact look ray.
        double dx = px - tx, dy = py - ty, dz = pz - tz;
        double baseline = length(dx, dy, dz);
        dx /= baseline; dy /= baseline; dz /= baseline;
        double aimR = tx * rx + ty * ry + tz * rz;
        double aimU = tx * ux + ty * uy + tz * uz;
        double aimF = tx * fx + ty * fy + tz * fz;
        double rayR = dx * rx + dy * ry + dz * rz;
        double rayU = dx * ux + dy * uy + dz * uz;
        double rayF = dx * fx + dy * fy + dz * fz;
        double surface = Math.min(exitDistance(aimR, rayR, w),
                Math.min(exitDistance(aimU, rayU, h), exitDistance(aimF, rayF, l)));
        double gap = Math.max(0.05, baseline - surface);
        double dolly = surface + gap * scale + BOUNDARY_EPS;
        px = tx + dx * dolly; py = ty + dy * dolly; pz = tz + dz * dolly;
        return new ObserverPose(cx + px, cy + py, cz + pz, cx + tx, cy + ty, cz + tz, roll);
    }

    /** Exponential half-life smoothing, independent of frame rate for a constant target. */
    public static double smooth(double current, double target, double deltaSeconds, double halfLifeSeconds) {
        if (!Double.isFinite(current)) current = Double.isFinite(target) ? target : 0;
        if (!Double.isFinite(target)) return current;
        if (!Double.isFinite(deltaSeconds) || deltaSeconds <= 0) return current;
        if (!Double.isFinite(halfLifeSeconds) || halfLifeSeconds <= 0) return target;
        double alpha = -Math.expm1(-LN_2 * deltaSeconds / halfLifeSeconds);
        return current * (1 - alpha) + target * alpha;
    }

    /** Shortest-arc smoothing; +180 and -180 have the same canonical representation. */
    public static double smoothAngle(double current, double target, double deltaSeconds, double halfLifeSeconds) {
        if (!Double.isFinite(current)) current = Double.isFinite(target) ? target : 0;
        if (!Double.isFinite(target)) return wrapDegrees(current);
        current = wrapDegrees(current);
        double delta = wrapDegrees(wrapDegrees(target) - current);
        return wrapDegrees(current + smooth(0, delta, deltaSeconds, halfLifeSeconds));
    }

    public static double wrapDegrees(double degrees) {
        if (!Double.isFinite(degrees)) return 0;
        degrees %= 360;
        if (degrees >= 180) degrees -= 360;
        if (degrees < -180) degrees += 360;
        return degrees;
    }

    private static double extent(double value) {
        return bounded(Math.abs(value), 0.35, 1.0e100, 1);
    }

    private static double exitDistance(double origin, double direction, double halfExtent) {
        if (Math.abs(direction) < EPS) return Double.POSITIVE_INFINITY;
        return (halfExtent + MIN_HULL_CLEARANCE - Math.copySign(1.0, direction) * origin) / Math.abs(direction);
    }

    private static double bounded(double value, double min, double max, double fallback) {
        return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
    }

    private static double length(double x, double y, double z) {
        return Math.hypot(Math.hypot(x, y), z);
    }
}
