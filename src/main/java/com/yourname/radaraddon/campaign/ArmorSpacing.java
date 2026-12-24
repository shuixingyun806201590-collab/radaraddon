package com.yourname.radaraddon.campaign;

/** Horizontal distances in blocks. Clearance is measured between hulls, not VS origins. */
final class ArmorSpacing {
    private ArmorSpacing() {}

    // Eight directions around the hull. A corner, opposed walls or several obstacles
    // qualify, while a single tree, pillar or distant building does not.
    static boolean covered(int mask) {
        mask &= 255;
        int across = (mask >>> 4) | (mask << 4);
        int corner = (mask >>> 2) | (mask << 6);
        return Integer.bitCount(mask) >= 3 || (mask & (across | corner)) != 0;
    }

    static double gap(boolean covered) {
        return covered ? 5.0 : 50.0;
    }

    static double extent(double dx, double dz, double minX, double maxX, double minZ, double maxZ) {
        return Math.max(0, dx * (dx > 0 ? maxX : minX) + dz * (dz > 0 ? maxZ : minZ));
    }

    static double brake(double speed, double otherClosing, double deceleration) {
        double v = Math.max(0, speed);
        double a = Math.max(0.5, Math.min(2.0, deceleration * 0.65));
        return 1.5 + 0.35 * v + v * v / (2 * a)
                + Math.max(0, otherClosing) * Math.min(1.5, 0.35 + v / a);
    }

    static boolean hold(double available, double braking, boolean holding) {
        return available <= braking + (holding ? 5 : 0);
    }

    static double step(double available) {
        return Math.max(0, Math.min(36, available - 1));
    }
}
