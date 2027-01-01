package com.yourname.radaraddon.bread.procedures;

/** Distance to the nearest point on an entity's box, before applying blast cover. */
final class LegacyBlastFalloff {
    private static final double CORE_RADIUS = 1.5;

    private LegacyBlastFalloff() {}

    static double factor(double distance, double radius) {
        return factor(distance, radius, 0.25);
    }

    static double factor(double distance, double radius, double edge) {
        if (!(radius > 0) || !Double.isFinite(radius) || !(distance >= 0 && distance <= radius)) return 0;
        if (distance <= CORE_RADIUS) return 1;
        double t = (distance - CORE_RADIUS) / (radius - CORE_RADIUS);
        return 1 - (1 - edge) * t * t * (3 - 2 * t);
    }
}
