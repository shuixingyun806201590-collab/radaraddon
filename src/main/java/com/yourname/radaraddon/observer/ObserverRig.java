package com.yourname.radaraddon.observer;

/**
 * Stateless cinematic framing. Inputs are world-space centre, forward/up directions and
 * local half extents (right/up/forward). Forward cross up is right. The caller supplies
 * interpolated target transforms, applies world collision clipping and smooths the returned
 * pose; this class does not read a world, load a chunk or allocate game objects.
 */
public final class ObserverRig {
    private static final double LN_2 = Math.log(2.0);
    private static final double EPS = 1.0e-12;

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
        double scale = bounded(distanceScale, 0.35, 6, 1);
        double fov = bounded(fovDegrees, 25, 100, 70);
        double distance = Math.max(radius + 1.5,
                radius * 1.15 / Math.sin(Math.toRadians(fov * 0.5)) * scale);
        double px, py, pz, tx = 0, ty = 0, tz = 0, roll = 0;
        if (view == null) view = ObserverView.CHASE;
        switch (view) {
            case CHASE -> {
                px = -hx * distance; py = distance * 0.28; pz = -hz * distance;
                ty = h * 0.15;
            }
            case FRONT -> {
                px = hx * distance; py = distance * 0.16; pz = hz * distance;
            }
            case WING_LEFT, WING_RIGHT -> {
                double side = view == ObserverView.WING_LEFT ? -1 : 1;
                double clearance = Math.max(0.75, Math.hypot(w, h) * 0.25) * scale;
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
                px = rx * side * distance - hx * distance * 0.2;
                py = ry * side * distance + distance * 0.12;
                pz = rz * side * distance - hz * distance * 0.2;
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
        // Guarantee an exterior position in the actual target-local box, including a rolled
        // aircraft where horizon-aligned presets need different clearance.
        double localR = px * rx + py * ry + pz * rz;
        double localU = px * ux + py * uy + pz * uz;
        double localF = px * fx + py * fy + pz * fz;
        double outside = Math.max(Math.abs(localR) / (w + 0.25),
                Math.max(Math.abs(localU) / (h + 0.25), Math.abs(localF) / (l + 0.25)));
        if (outside < 1) {
            double expand = 1.01 / Math.max(outside, EPS);
            px *= expand; py *= expand; pz *= expand;
        }
        if (Math.hypot(tx - px, tz - pz) < 0.01) {
            // Degenerate orientations must not turn atan2(0,0) into an arbitrary yaw jump.
            px -= hx * Math.max(0.1, radius * 0.1);
            pz -= hz * Math.max(0.1, radius * 0.1);
        }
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

    private static double bounded(double value, double min, double max, double fallback) {
        return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
    }

    private static double length(double x, double y, double z) {
        return Math.hypot(Math.hypot(x, y), z);
    }
}
