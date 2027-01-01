package com.yourname.radaraddon.campaign.soldier;

/** Physical exposure after an unobstructed sight check. */
final class SoldierFlashProfile {
    static final double RADIUS = 30;
    static final double FULL = 12;
    static final int DURATION = 80;

    private SoldierFlashProfile() {}

    static float intensity(double distance, double facing) {
        if (!Double.isFinite(distance) || !Double.isFinite(facing) || distance < 0 || distance >= RADIUS) return 0;
        double proximity = 1 - smooth((distance - FULL) / (RADIUS - FULL));
        double view = smooth((facing + .1) / .8);
        return (float) (proximity * (.18 + .82 * view));
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    static int stunTicks(float strength) {
        return strength <= 0 ? 0 : Math.max(1, Math.round(DURATION * Math.min(1, strength)));
    }

    static int slowTicks(float strength) {
        return strength <= 0 ? 0 : 4 + Math.round(28 * strength);
    }
}
