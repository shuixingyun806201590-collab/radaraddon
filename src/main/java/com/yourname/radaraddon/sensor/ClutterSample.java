package com.yourname.radaraddon.sensor;

/** Polar clutter bin in world azimuth (same atan2 as PPI). */
public final class ClutterSample {
    public static final int AZ_BINS = 48;
    public static final int RNG_BINS = 24;

    public final byte azBin;
    public final byte rangeBin;
    public final byte power;

    public ClutterSample(int azBin, int rangeBin, int power) {
        this.azBin = (byte) SensorMath.clampi(azBin, 0, AZ_BINS - 1);
        this.rangeBin = (byte) SensorMath.clampi(rangeBin, 0, RNG_BINS - 1);
        this.power = (byte) SensorMath.clampi(power, 0, 255);
    }

    public int az() {
        return azBin & 0xFF;
    }

    public int rng() {
        return rangeBin & 0xFF;
    }

    public int pwr() {
        return power & 0xFF;
    }
}
