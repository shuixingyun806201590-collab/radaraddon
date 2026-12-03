package com.yourname.radaraddon.sensor;

public final class SensorJamSource {
    public static final int KIND_NOISE = 0;
    public static final int KIND_VICTIM = 1;
    public static final int KIND_DOME = 2;
    public static final int MODEL_BOTH = 0;
    public static final int MODEL_LEGACY = 1;
    public static final int MODEL_UNIFIED = 2;

    public final int kind;
    public final long shipId;
    public final double x, y, z;
    public final double power;
    public final double range;
    public final double ox, oy, oz;
    public final double halfDeg;
    public final double length;
    public final boolean jammerKnown;
    public final double jx, jy, jz;
    public final double jvx, jvy, jvz;
    public final double hdnClosing;
    public final int iff;
    public final double burnRadius;
    /** GHz; 0..infinity retains the historical broadband source contract. */
    public final double minFrequencyGHz, maxFrequencyGHz;
    public final int receiverModel;

    public SensorJamSource(long shipId, double x, double y, double z, double power, double range) {
        this(KIND_NOISE, shipId, x, y, z, power, range,
                x, y, z, 0, range,
                false, 0, 0, 0, 0, 0, 0,
                0, 0, 0);
    }

    public SensorJamSource(int kind, long shipId, double x, double y, double z, double power, double range,
                           double ox, double oy, double oz, double halfDeg, double length,
                           boolean jammerKnown, double jx, double jy, double jz,
                           double jvx, double jvy, double jvz,
                           double hdnClosing, int iff, double burnRadius) {
        this(kind, shipId, x, y, z, power, range, ox, oy, oz, halfDeg, length,
                jammerKnown, jx, jy, jz, jvx, jvy, jvz, hdnClosing, iff, burnRadius,
                0.0, Double.POSITIVE_INFINITY);
    }

    public SensorJamSource(int kind, long shipId, double x, double y, double z, double power, double range,
                           double ox, double oy, double oz, double halfDeg, double length,
                           boolean jammerKnown, double jx, double jy, double jz,
                           double jvx, double jvy, double jvz,
                           double hdnClosing, int iff, double burnRadius,
                           double minFrequencyGHz, double maxFrequencyGHz) {
        this(kind, shipId, x, y, z, power, range, ox, oy, oz, halfDeg, length,
                jammerKnown, jx, jy, jz, jvx, jvy, jvz, hdnClosing, iff, burnRadius,
                minFrequencyGHz, maxFrequencyGHz, MODEL_BOTH);
    }

    public SensorJamSource(int kind, long shipId, double x, double y, double z, double power, double range,
                           double ox, double oy, double oz, double halfDeg, double length,
                           boolean jammerKnown, double jx, double jy, double jz,
                           double jvx, double jvy, double jvz,
                           double hdnClosing, int iff, double burnRadius,
                           double minFrequencyGHz, double maxFrequencyGHz, int receiverModel) {
        this.kind = kind;
        this.shipId = shipId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.power = Math.max(0, power);
        this.range = Math.max(1, range);
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.halfDeg = Math.max(0, halfDeg);
        this.length = Math.max(1, length);
        this.jammerKnown = jammerKnown;
        this.jx = jx;
        this.jy = jy;
        this.jz = jz;
        this.jvx = jvx;
        this.jvy = jvy;
        this.jvz = jvz;
        this.hdnClosing = hdnClosing;
        this.iff = iff;
        this.burnRadius = burnRadius;
        this.minFrequencyGHz = Math.max(0.0, minFrequencyGHz);
        this.maxFrequencyGHz = maxFrequencyGHz > 0.0 ? maxFrequencyGHz : Double.POSITIVE_INFINITY;
        this.receiverModel = receiverModel;
    }

    public SensorJamSource forReceiverModel(int model) {
        return new SensorJamSource(kind, shipId, x, y, z, power, range, ox, oy, oz, halfDeg, length,
                jammerKnown, jx, jy, jz, jvx, jvy, jvz, hdnClosing, iff, burnRadius,
                minFrequencyGHz, maxFrequencyGHz, model);
    }
}
