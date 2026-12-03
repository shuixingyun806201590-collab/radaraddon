package com.yourname.radaraddon.sensor;

/**
 * Continuous, bounded airborne altitude candidate. The 1.5 / 2000 defaults are engineering
 * settings, not a fit to the December 2 missile sweeps or a validated live launch envelope.
 * Legacy receivers retain RadarAltitudeGain. This multiplier enters SNR once, as H^4.
 */
public final class AirborneAltitudeModel {
    public static final double DEFAULT_MAX_MULTIPLIER = 1.5;
    public static final double DEFAULT_SCALE_METERS = 2000.0;

    private AirborneAltitudeModel() {}

    public static double rangeMultiplier(double altitudeM, double maxMultiplier, double scaleMeters) {
        if (!Double.isFinite(altitudeM)) return 1.0;
        double h = Math.max(0.0, altitudeM);
        double maximum = Double.isFinite(maxMultiplier) ? Math.max(1.0, maxMultiplier) : DEFAULT_MAX_MULTIPLIER;
        double scale = Double.isFinite(scaleMeters) && scaleMeters > 0.0 ? scaleMeters : DEFAULT_SCALE_METERS;
        return 1.0 + (maximum - 1.0) * (h / (scale + h));
    }

    public static double kernelSnrMultiplier(RadarQuery q, double targetY, double targetHeight, int ground) {
        if (q == null || !Double.isFinite(q.altObsM)) return 1.0;
        double floor = ground == Integer.MIN_VALUE ? q.seaLevel : Math.max(q.seaLevel, ground + 1.0);
        double bottom = targetY - Math.max(0.0, targetHeight) * 0.5;
        if (!RadarAltitudeGain.airByHeight(bottom, floor)) return 1.0;
        double altitude = Math.max(q.altObsM, targetY - q.seaLevel);
        double h = rangeMultiplier(altitude, q.altitudeMaxMultiplier, q.altitudeScaleMeters);
        double h2 = h * h;
        return h2 * h2;
    }
}
