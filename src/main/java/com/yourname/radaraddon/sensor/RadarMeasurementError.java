package com.yourname.radaraddon.sensor;

/** Deterministic, smooth receiver/target measurement error; no per-tick white-noise redraw. */
public final class RadarMeasurementError {
    public static final int CORRELATION_TICKS = 40;

    private RadarMeasurementError() {}

    public static float positionScale(double rangeM, double margin, double precision) {
        double scale = (2.0 + Math.max(0.0, rangeM) * 0.002 / Math.sqrt(Math.max(0.10, margin)))
                / validPrecision(precision);
        return (float) SensorMath.clamp(scale, 0.5, 2000.0);
    }

    public static float velocityScale(double margin, double precision) {
        double scale = (1.5 + 6.0 / Math.sqrt(Math.max(0.10, margin))) / validPrecision(precision);
        return (float) SensorMath.clamp(scale, 0.25, 120.0);
    }

    /** Unit component in [-1,1]. Repeating a query at the same tick returns the same error. */
    public static double component(RadarQuery q, long targetId, int axis) {
        long receiver = q.measurementKey != 0L ? q.measurementKey : q.ownId;
        long identity = mix(q.worldSeed ^ mix(q.dimKey) ^ mix(receiver) ^ mix(targetId)
                ^ (0x9E3779B97F4A7C15L * (axis + 1L)));
        long knot = Math.floorDiv(q.worldTick, CORRELATION_TICKS);
        double t = Math.floorMod(q.worldTick, CORRELATION_TICKS) / (double) CORRELATION_TICKS;
        double smooth = t * t * (3.0 - 2.0 * t);
        double a = unit(identity ^ mix(knot));
        double b = unit(identity ^ mix(knot + 1));
        return a + (b - a) * smooth;
    }

    private static double validPrecision(double precision) {
        return Double.isFinite(precision) && precision > 0.0 ? precision : 1.0;
    }

    private static double unit(long value) {
        return ((mix(value) >>> 11) * 0x1.0p-53) * 2.0 - 1.0;
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }
}
