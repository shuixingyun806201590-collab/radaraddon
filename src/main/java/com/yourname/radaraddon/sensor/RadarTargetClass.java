package com.yourname.radaraddon.sensor;

/** Display classification of an observed echo, never a reason to run another sensor query. */
public final class RadarTargetClass {
    public static final int UNKNOWN = 0, GROUND = 1, AIR = 2;
    public static final int SMALL = 1, MEDIUM = 2, LARGE = 3;
    private RadarTargetClass() {}

    /** Same maximum-dimension bands as SensorAabbFaces.classify. */
    public static int size(double dx, double dy, double dz) {
        double max = Math.max(dx, Math.max(dy, dz));
        if (!Double.isFinite(max) || max <= 0) return UNKNOWN;
        return max < 30 ? SMALL : max < 80 ? MEDIUM : LARGE;
    }

    /** Ground includes surface vessels; unknown terrain must not be guessed from sea level. */
    public static int domain(double y, double height, int ground, int seaLevel, boolean ghostAircraft) {
        if (ghostAircraft) return AIR;
        if (!Double.isFinite(y) || !Double.isFinite(height) || height <= 0 || ground == Integer.MIN_VALUE)
            return UNKNOWN;
        return RadarAltitudeGain.airByHeight(y - height * 0.5, Math.max(seaLevel, ground + 1.0)) ? AIR : GROUND;
    }

    public static boolean matches(int domainFilter, int sizeFilter, int domain, int size) {
        return (domainFilter == 0 || domainFilter == domain) && (sizeFilter == 0 || sizeFilter == size);
    }
}
