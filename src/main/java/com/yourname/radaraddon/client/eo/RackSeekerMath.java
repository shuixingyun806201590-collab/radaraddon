package com.yourname.radaraddon.client.eo;

/**
 * Rack seeker geometry, the same convention as the server's EoRackDevice: yaw to the right of the rack's forward,
 * pitch positive downward, both limited to ±60°. Plain double[3] vectors so it is testable without Minecraft.
 */
public final class RackSeekerMath {
    public static final float LIMIT = 60f;
    /** The weapon's own lock gate from boresight (server updateWeapon); beyond it a lock only cues the round. */
    public static final float WEAPON_LOCK = 40f;

    private RackSeekerMath() {}

    public static float clamp(float deg) { return Math.max(-LIMIT, Math.min(LIMIT, deg)); }

    /** Look direction from the rack frame (forward f, right r, up u) and head angles. */
    public static double[] direction(double[] f, double[] r, double[] u, float yawDeg, float pitchDeg) {
        double y = Math.toRadians(clamp(yawDeg)), p = Math.toRadians(clamp(pitchDeg));
        double cy = Math.cos(y), sy = Math.sin(y), cp = Math.cos(p), sp = Math.sin(p);
        double[] d = new double[3];
        for (int i = 0; i < 3; i++) d[i] = f[i] * cy * cp + r[i] * sy * cp - u[i] * sp;
        return normalize(d);
    }

    /** Head angles that point the seeker along world direction d (inverse of {@link #direction}), clamped. */
    public static float[] angles(double[] f, double[] r, double[] u, double[] d) {
        d = normalize(d);
        float yaw = (float) Math.toDegrees(Math.atan2(dot(d, r), dot(d, f)));
        float pitch = (float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, dot(d, u)))));
        return new float[] {clamp(yaw), clamp(pitch)};
    }

    /**
     * Where world direction t falls in a square picture looking along d with the given full field of view; null when
     * behind or outside. Returns {x, y} in -1..1 (y up).
     */
    public static double[] project(double[] d, double[] up, double[] t, double fovDeg) {
        d = normalize(d); t = normalize(t);
        double[] right = normalize(cross(d, up));
        double[] u = cross(right, d);
        double z = dot(t, d);
        if (z <= 1e-6) return null;
        double k = Math.tan(Math.toRadians(fovDeg * 0.5));
        double x = dot(t, right) / z / k, y = dot(t, u) / z / k;
        return Math.abs(x) > 1 || Math.abs(y) > 1 ? null : new double[] {x, y};
    }

    static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
    static double[] normalize(double[] a) {
        double l = Math.sqrt(dot(a, a));
        return l < 1e-12 ? new double[] {0, 0, 1} : new double[] {a[0] / l, a[1] / l, a[2] / l};
    }
}
