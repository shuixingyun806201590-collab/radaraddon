package com.yourname.radaraddon.sensor;

/** Engineering source defaults for the unified receiver, not real-world EW equipment claims. */
public final class RadarEmitterModel {
    public static final double POD_NOISE_AT_10KM = 2.8;
    public static final double GROUND_NOISE_AT_10KM = 3.2;
    public static final double POD_MIN_GHZ = 4.0;
    public static final double GROUND_MIN_GHZ = 1.0;
    public static final double MAX_GHZ = 18.0;
    public static final long SOURCE_MAX_AGE_TICKS = 2;

    private RadarEmitterModel() {}

    public static boolean activePod(boolean powered, boolean beamLive, boolean attackMode, long now, long updated) {
        long age = now - updated;
        return powered && beamLive && attackMode && age >= 0 && age <= SOURCE_MAX_AGE_TICKS;
    }

    /** The existing solved beam supplies geometry; old range/closing penalties do not supply power. */
    public static SensorJamSource pod(SensorJamSource beam) {
        return unified(beam, POD_NOISE_AT_10KM, POD_MIN_GHZ);
    }

    public static SensorJamSource ground(SensorJamSource station) {
        return unified(station, GROUND_NOISE_AT_10KM, GROUND_MIN_GHZ);
    }

    private static SensorJamSource unified(SensorJamSource source, double power, double minimumGHz) {
        if (source == null) return null;
        // There is no 480 m propagation cut: active, already-loaded receivers get one-way R^-2 noise.
        return new SensorJamSource(source.kind, source.shipId, source.x, source.y, source.z,
                power, Double.POSITIVE_INFINITY, source.ox, source.oy, source.oz,
                source.halfDeg, Double.POSITIVE_INFINITY, source.jammerKnown,
                source.jx, source.jy, source.jz, source.jvx, source.jvy, source.jvz,
                0.0, source.iff, 0.0, minimumGHz, MAX_GHZ, SensorJamSource.MODEL_UNIFIED);
    }
}
