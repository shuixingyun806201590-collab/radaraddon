package com.yourname.radaraddon.eo;

/** Gameplay coefficients; independent of shaders, particles and radar propagation. */
public final class OpticalEnvironment {
    private OpticalEnvironment() {}
    public static double quality(OpticalChannel channel, double distance, double daylight,
                                 double rain, double thunder, double fog, double smokeTransmission) {
        if (channel == null || !Double.isFinite(distance) || distance < 0) return 0;
        double extinction = .00008 + clamp(rain) * .00045 + clamp(thunder) * .0005 + clamp(fog) * .0008;
        if (channel == OpticalChannel.THERMAL) extinction *= .65;
        double contrast = channel == OpticalChannel.TV ? .18 + .82 * clamp(daylight) : 1;
        return clamp(contrast * Math.exp(-distance * extinction) * clamp(smokeTransmission));
    }
    public static double clamp(double value) { return Double.isFinite(value) ? Math.max(0, Math.min(1, value)) : 0; }
    public static double daylight(long dayTime) {
        long t = Math.floorMod(dayTime, 24000);
        return t < 12000 ? .55 + .45 * Math.sin(t * Math.PI / 12000) : .1;
    }
}

