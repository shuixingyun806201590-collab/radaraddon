package com.yourname.radaraddon.cannon;

/** Shared flight parameters and the integral magazine capacity. */
public final class AircraftCannonRules {
    public static final int CAPACITY = 250;
    public static final int LIFETIME = 120;
    public static final double SPEED = 8.5;
    public static final double HALF_BARREL = 18.0 / 16.0;
    private AircraftCannonRules() {}

    public static int remaining(int n) { return Math.max(0, Math.min(CAPACITY, n)); }
    public static boolean canFire(int left, long tick, long ready) { return left > 0 && tick >= ready; }
    public static double spread(int fired) { return .35 + .40 * Math.min(20, Math.max(0, fired)) / 20; }

}
