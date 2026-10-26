package com.yourname.radaraddon.ecs2;

/** Small pure geometry used by the plan display (predicted intercept point). */
public final class EcsGeometry {
    private EcsGeometry() {}

    /**
     * Constant-speed intercept of a constant-velocity target.
     * @return {t, x, y, z} with t in ticks, or null when the interceptor cannot catch it
     */
    public static double[] intercept(double px, double py, double pz, double speed,
                                     double tx, double ty, double tz, double vx, double vy, double vz) {
        double rx = tx - px, ry = ty - py, rz = tz - pz;
        double a = vx * vx + vy * vy + vz * vz - speed * speed;
        double b = 2 * (rx * vx + ry * vy + rz * vz);
        double c = rx * rx + ry * ry + rz * rz;
        double t;
        if (Math.abs(a) < 1e-9) {
            if (Math.abs(b) < 1e-9) return null;
            t = -c / b;
        } else {
            double disc = b * b - 4 * a * c;
            if (disc < 0) return null;
            double s = Math.sqrt(disc);
            double t1 = (-b - s) / (2 * a), t2 = (-b + s) / (2 * a);
            t = Math.min(t1, t2) > 0 ? Math.min(t1, t2) : Math.max(t1, t2);
        }
        if (!(t > 0) || t > 20 * 120 || !Double.isFinite(t)) return null;
        return new double[]{t, tx + vx * t, ty + vy * t, tz + vz * t};
    }

    /** Compass bearing (0 = north / -Z, clockwise) from a to b. */
    public static double bearingDeg(double ax, double az, double bx, double bz) {
        double deg = Math.toDegrees(Math.atan2(bx - ax, -(bz - az)));
        return deg < 0 ? deg + 360 : deg;
    }
}
