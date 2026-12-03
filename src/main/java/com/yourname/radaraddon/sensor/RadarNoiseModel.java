package com.yourname.radaraddon.sensor;

/**
 * Unified receiver noise. Source power is J/N at 10 km on the main receive lobe;
 * propagation is one-way R^-2. The target echo keeps its separate R^-4 path.
 * Only already active snapshot sources are evaluated. Velocity never grants immunity.
 */
public final class RadarNoiseModel {
    public static final double POWER_REFERENCE_METERS = 10000.0;
    /** Finite receive sidelobe for gameplay; this is not a model-specific ECCM claim. */
    public static final double RECEIVE_SIDELOBE = 0.02;

    private RadarNoiseModel() {}

    public static double noise(SensorSnapshot snapshot, RadarQuery q) {
        if (snapshot == null || q == null) return 0.0;
        double total = 0.0;
        for (SensorJamSource source : snapshot.jams) total += contribution(snapshot, source, q);
        return total;
    }

    public static double contribution(SensorSnapshot snapshot, SensorJamSource source, RadarQuery q) {
        if (source == null || q == null || source.receiverModel == SensorJamSource.MODEL_LEGACY
                || !Double.isFinite(source.power) || source.power <= 0.0
                || q.isOwn(source.shipId) || !bandMatches(source, q.lambda)) return 0.0;
        if (source.kind == SensorJamSource.KIND_DOME) {
            if (!q.jamAirPlatform && q.mode != RadarQueryMode.PITBULL) return 0.0;
            if (source.iff != 0 && source.iff == q.jamOwnIff) return 0.0;
        }
        double x = sourceX(source), y = sourceY(source), z = sourceZ(source);
        double dx = x - q.ox, dy = y - q.oy, dz = z - q.oz;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!Double.isFinite(distance) || !transmitterCovers(source, q, distance)) return 0.0;
        double receive = receiveGain(q, dx, dy, dz);
        double path = 1.0;
        if (snapshot != null) {
            path = RadarKernelWork.ridgeClarity(snapshot, q, x, y, z);
            // The radar echo helpers include an outward and return path; jammer noise has one.
            path *= Math.sqrt(PropagationChannel.rainMul(snapshot, q, distance)
                    * PropagationChannel.fogMul(snapshot, q, distance));
        }
        double ratio = POWER_REFERENCE_METERS / Math.max(1.0, distance);
        return source.power * ratio * ratio * receive * path;
    }

    public static RadarJamVerdict verdict(SensorJamSource[] sources, RadarQuery q) {
        boolean beam = false, dome = false;
        double total = 0.0, strongest = 0.0;
        long id = 0L;
        if (sources != null) for (SensorJamSource source : sources) {
            double noise = contribution(null, source, q);
            if (!(noise > 0.0)) continue;
            total += noise;
            beam |= source.kind == SensorJamSource.KIND_VICTIM;
            dome |= source.kind == SensorJamSource.KIND_DOME;
            if (noise > strongest) { strongest = noise; id = source.shipId; }
        }
        return new RadarJamVerdict(beam, false, dome, false,
                (float) Math.min(Float.MAX_VALUE, total), id, true);
    }

    private static boolean bandMatches(SensorJamSource source, double lambda) {
        double ghz = 0.299792458 / (lambda > 1e-4 ? lambda : 0.10);
        return ghz >= source.minFrequencyGHz && ghz <= source.maxFrequencyGHz;
    }

    private static boolean transmitterCovers(SensorJamSource source, RadarQuery q, double distance) {
        if (source.kind != SensorJamSource.KIND_VICTIM || source.halfDeg < 0.5) {
            return distance <= source.range;
        }
        if (distance > source.length) return false;
        if (distance < 1.0) return true;
        double ax = source.x - source.ox, ay = source.y - source.oy, az = source.z - source.oz;
        double length = Math.sqrt(ax * ax + ay * ay + az * az);
        if (length < 1e-4) return false;
        double cosine = ((q.ox - source.ox) * ax + (q.oy - source.oy) * ay + (q.oz - source.oz) * az)
                / (distance * length);
        return cosine >= Math.cos(Math.toRadians(source.halfDeg));
    }

    private static double receiveGain(RadarQuery q, double dx, double dy, double dz) {
        if (dx * dx + dy * dy + dz * dz < 1.0) return 1.0;
        double az = SensorMath.wrapDeg(SensorMath.azDeg(dx, dz) - q.headingDeg);
        double el = SensorMath.elDeg(dx, dy, dz) - q.pitchDeg;
        double azHalf = Math.max(2.0, Math.min(60.0, q.halfAzDeg));
        double elHalf = Math.max(2.0, Math.min(30.0, Math.max(q.halfElDeg, q.elBelowDeg)));
        double pattern = Math.exp(-Math.log(2.0) * (az * az / (azHalf * azHalf) + el * el / (elHalf * elHalf)));
        return RECEIVE_SIDELOBE + (1.0 - RECEIVE_SIDELOBE) * pattern;
    }

    private static double sourceX(SensorJamSource s) {
        return s.kind == SensorJamSource.KIND_VICTIM ? (s.halfDeg < 0.5 && s.jammerKnown ? s.jx : s.ox) : s.x;
    }

    private static double sourceY(SensorJamSource s) {
        return s.kind == SensorJamSource.KIND_VICTIM ? (s.halfDeg < 0.5 && s.jammerKnown ? s.jy : s.oy) : s.y;
    }

    private static double sourceZ(SensorJamSource s) {
        return s.kind == SensorJamSource.KIND_VICTIM ? (s.halfDeg < 0.5 && s.jammerKnown ? s.jz : s.oz) : s.z;
    }
}
