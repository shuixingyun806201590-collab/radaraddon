package com.yourname.radaraddon.sensor;

/** Shared reference calibration. The existing radar equation still owns the sole R^-4 term. */
public final class RadarSignalModel {
    public static final double AIRBORNE_REFERENCE_METERS = 10000.0;
    public static final double REFERENCE_SIGMA_M2 = 48.0;
    public static final double REFERENCE_PROC_GAIN = 900.0;
    public static final double REFERENCE_POWER = 0.35;
    public static final double REFERENCE_GAIN = 18.0;
    public static final double REFERENCE_LAMBDA = 0.03;
    public static final double REFERENCE_THRESHOLD = 0.85;

    private RadarSignalModel() {}

    public static boolean enabled(RadarQuery q) {
        return q != null && Double.isFinite(q.referenceRangeM) && q.referenceRangeM > 0.0;
    }

    /** S/T=1 for the standard echo at its reference, before beam/environment/EW effects. */
    public static double calibration(RadarQuery q, double equationScale) {
        if (!enabled(q)) return 1.0;
        double sigma = positive(q.referenceSigmaM2, REFERENCE_SIGMA_M2);
        double processing = positive(q.referenceProcGain, REFERENCE_PROC_GAIN);
        double r2 = q.referenceRangeM * q.referenceRangeM;
        return REFERENCE_THRESHOLD * r2 * r2
                / (equationScale * REFERENCE_POWER * REFERENCE_GAIN * REFERENCE_GAIN
                * REFERENCE_LAMBDA * REFERENCE_LAMBDA * sigma * processing);
    }

    private static double positive(double value, double fallback) {
        return Double.isFinite(value) && value > 0.0 ? value : fallback;
    }
}
