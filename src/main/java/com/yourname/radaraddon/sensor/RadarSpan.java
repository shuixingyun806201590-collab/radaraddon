package com.yourname.radaraddon.sensor;

/** Authoritative extended target for PPI: azimuth span + RCS-weighted centroid. */
public final class RadarSpan {
    public final long shipId;
    public final float minAz, maxAz;
    public final float minRange, maxRange;
    public final float peakPower;
    public final float snr;
    public final double cx, cy, cz;
    public final double vx, vy, vz;
    public final double dx, dy, dz;
    public final double volume;
    public final String type;
    public final boolean friend;
    public final boolean pdPass;
    public final boolean clutterMasked;
    /** Per-dwell detect probability used this query (0–1). */
    public final float pd;

    public RadarSpan(long shipId, float minAz, float maxAz, float minRange, float maxRange,
                     float peakPower, float snr, double cx, double cy, double cz,
                     double vx, double vy, double vz, double dx, double dy, double dz,
                     double volume, String type, boolean friend, boolean pdPass, boolean clutterMasked) {
        this(shipId, minAz, maxAz, minRange, maxRange, peakPower, snr, cx, cy, cz,
                vx, vy, vz, dx, dy, dz, volume, type, friend, pdPass, clutterMasked,
                pdPass ? 1f : 0f);
    }

    public RadarSpan(long shipId, float minAz, float maxAz, float minRange, float maxRange,
                     float peakPower, float snr, double cx, double cy, double cz,
                     double vx, double vy, double vz, double dx, double dy, double dz,
                     double volume, String type, boolean friend, boolean pdPass, boolean clutterMasked,
                     float pd) {
        this.shipId = shipId;
        this.minAz = minAz;
        this.maxAz = maxAz;
        this.minRange = minRange;
        this.maxRange = maxRange;
        this.peakPower = peakPower;
        this.snr = snr;
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.volume = volume;
        this.type = type != null ? type : "小型目标";
        this.friend = friend;
        this.pdPass = pdPass;
        this.clutterMasked = clutterMasked;
        this.pd = pd;
    }

    public double distance(double ox, double oy, double oz) {
        double x = cx - ox, y = cy - oy, z = cz - oz;
        return Math.sqrt(x * x + y * y + z * z);
    }

    public RadarSpan integrated(float newPd, boolean newPass) {
        return new RadarSpan(shipId, minAz, maxAz, minRange, maxRange, peakPower, snr,
                cx, cy, cz, vx, vy, vz, dx, dy, dz, volume, type, friend, newPass, clutterMasked, newPd);
    }
}
