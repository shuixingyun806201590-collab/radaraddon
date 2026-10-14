package com.yourname.radaraddon.eo;

/**
 * Two-axis pod gimbal in its mount frame: yaw about the mount's up axis (positive turns left, as Minecraft), pitch
 * down-positive. Pitch may pass 90 ("over the top") so a line of sight can sweep through the nadir and on to the
 * rear without the yaw axis having to flip 180 degrees in an instant. Pure doubles, no Minecraft types.
 */
public final class EoGimbalMath {
    private EoGimbalMath() {}

    /** Mount-frame unit direction {x, y, z}; z is the mount's forward, y its up. */
    public static double[] direction(double yawDeg, double pitchDeg) {
        double y = Math.toRadians(yawDeg), p = Math.toRadians(pitchDeg);
        return new double[] {-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)};
    }

    /**
     * Gimbal angles that point along mount-frame direction (x, y, z), choosing the representation (normal or over
     * the top) nearest to the current angles. Outside the limits the nearest reachable direction is used.
     * @return {yaw, pitch, limited ? 1 : 0}
     */
    public static double[] solve(double x, double y, double z, double curYaw, double curPitch,
                                 double maxYaw, double minPitch, double maxPitch) {
        double n = Math.sqrt(x * x + y * y + z * z);
        if (!(n > 1e-12) || !Double.isFinite(n)) return new double[] {curYaw, curPitch, 0};
        x /= n; y /= n; z /= n;
        double h = Math.hypot(x, z);
        double pitch = Math.toDegrees(Math.atan2(-y, h));
        // Straight along the yaw axis any yaw is exact: keep the current one instead of spinning.
        double yaw = h < 1e-6 ? curYaw : Math.toDegrees(Math.atan2(-x, z));
        double[][] candidates = {
                {wrap(yaw), pitch},
                {wrap(yaw + 180), 180 - pitch},
                {wrap(yaw + 180), -180 - pitch}};
        double[] best = null;
        double bestCost = Double.MAX_VALUE;
        for (double[] c : candidates) {
            if (Math.abs(c[0]) > maxYaw + 1e-9 || c[1] < minPitch - 1e-9 || c[1] > maxPitch + 1e-9) continue;
            double cost = Math.hypot(wrap(c[0] - curYaw), c[1] - curPitch);
            if (cost < bestCost) { bestCost = cost; best = c; }
        }
        if (best != null) return new double[] {best[0], best[1], 0};
        // Nothing reachable exactly: the clamped pose whose direction is closest, then the smallest move.
        double bestDot = -2;
        for (double[] c : candidates) {
            double cy = Math.max(-maxYaw, Math.min(maxYaw, c[0])), cp = Math.max(minPitch, Math.min(maxPitch, c[1]));
            double[] d = direction(cy, cp);
            double dot = d[0] * x + d[1] * y + d[2] * z;
            double cost = Math.hypot(wrap(cy - curYaw), cp - curPitch);
            if (dot > bestDot + 1e-9 || Math.abs(dot - bestDot) <= 1e-9 && cost < bestCost) {
                bestDot = dot; bestCost = cost; best = new double[] {cy, cp};
            }
        }
        return new double[] {best[0], best[1], 1};
    }

    /** Degrees into [-180, 180). */
    public static double wrap(double deg) {
        double r = (deg + 180) % 360;
        if (r < 0) r += 360;
        return r - 180;
    }
}
