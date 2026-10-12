package com.yourname.radaraddon.sensor;

public final class SensorMath {
    private SensorMath() {}

    public static double wrapDeg(double a) {
        while (a > 180) a -= 360;
        while (a < -180) a += 360;
        return a;
    }

    public static double wrap360(double a) {
        a %= 360;
        if (a < 0) a += 360;
        return a;
    }

    public static boolean inSector(double bearingDeg, double headingDeg, double halfDeg) {
        if (halfDeg >= 179) return true;
        return Math.abs(wrapDeg(bearingDeg - headingDeg)) <= halfDeg;
    }

    /**
     * CHL / WT searchlight: bearing is on the arc from→to, padded by halfDeg.
     * Near-half-turn spans count as a full revolution so a fast dish does not skip.
     */
    public static boolean onSweptArc(double bearingDeg, double fromDeg, double toDeg, double halfDeg) {
        if (halfDeg >= 179) return true;
        if (Double.isNaN(fromDeg)) return inSector(bearingDeg, toDeg, halfDeg);
        double span = wrapDeg(toDeg - fromDeg);
        if (Math.abs(span) >= 170.0) return true;
        if (Math.abs(span) < 0.35) return inSector(bearingDeg, toDeg, halfDeg);
        double rel = wrapDeg(bearingDeg - fromDeg);
        if (span > 0) return rel >= -halfDeg && rel <= span + halfDeg;
        return rel <= halfDeg && rel >= span - halfDeg;
    }

    public static boolean inDwell(double bearingDeg, RadarQuery q) {
        if (q == null) return true;
        if (!q.dwellPaint) return inSector(bearingDeg, q.headingDeg, q.halfAzDeg);
        return onSweptArc(bearingDeg, q.prevHeadingDeg, q.headingDeg, q.halfAzDeg);
    }

    /** World elevation: +up, 0 = horizon. */
    public static double elDeg(double dx, double dy, double dz) {
        return Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
    }

    /**
     * Elevation gate relative to boresight pitch.
     * Fan: {@code [-elBelow, +halfEl]} ; pencil: symmetric-ish around pitch.
     */
    public static boolean inElevation(double elDeg, double pitchDeg, double halfElDeg, double elBelowDeg) {
        double up = halfElDeg > 0 ? halfElDeg : 12;
        double down = elBelowDeg > 0 ? elBelowDeg : up;
        double d = elDeg - pitchDeg;
        return d <= up + 1.5 && d >= -(down + 1.5);
    }

    public static boolean inElevation(double elDeg, RadarQuery q) {
        if (q == null) return true;
        return inElevation(elDeg, q.pitchDeg, q.halfElDeg, q.elBelowDeg);
    }

    /**
     * Search csc²: more gain near the horizon (far, equal-height targets).
     * Overhead coverage comes from the fan shape, not extra gain at high elevation.
     * Pencil: gaussian around boresight.
     */
    public static double elGain(double elDeg, RadarQuery q) {
        if (q == null) return 1.0;
        double d = elDeg - q.pitchDeg;
        if (q.elPattern == RadarQuery.EL_PENCIL) {
            double w = Math.max(3.0, q.halfElDeg);
            double u = d / w;
            return clamp(Math.exp(-u * u * 0.7), 0.12, 1.0);
        }
        double down = Math.max(1.0, q.elBelowDeg);
        double theta = Math.max(2.5, d + down);
        double ref = 14.0;
        double csc = 1.0 / Math.sin(Math.toRadians(Math.min(85.0, theta)));
        double cscRef = 1.0 / Math.sin(Math.toRadians(ref));
        return clamp((csc * csc) / (cscRef * cscRef), 0.22, 1.55);
    }

    public static double azDeg(double dx, double dz) {
        return wrap360(Math.toDegrees(Math.atan2(dz, dx)));
    }

    public static int floorDiv(int a, int b) {
        int q = a / b;
        int r = a % b;
        if (r != 0 && ((a ^ b) < 0)) q--;
        return q;
    }

    /** Deterministic 0..1 from world seed + tick + id. */
    public static double unit01(long seed, long tick, long id) {
        long h = seed ^ (tick * 0x9E3779B97F4A7C15L) ^ (id * 0xBF58476D1CE4E5B9L);
        h ^= h >>> 30;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 27;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h & 0xFFFFFFFFL) / 4294967296.0;
    }

    public static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static int clampi(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
