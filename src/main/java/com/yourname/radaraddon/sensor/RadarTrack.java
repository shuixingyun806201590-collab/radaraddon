package com.yourname.radaraddon.sensor;

public final class RadarTrack {
    public final long shipId;
    public double x, y, z;
    public double vx, vy, vz;
    public float snr;
    public int coastAge;
    public int lastTick;
    public RadarQueryMode mode;

    public RadarTrack(long shipId, double x, double y, double z, double vx, double vy, double vz,
                      float snr, int tick, RadarQueryMode mode) {
        this.shipId = shipId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.snr = snr;
        this.lastTick = tick;
        this.coastAge = 0;
        this.mode = mode != null ? mode : RadarQueryMode.TWS;
    }
}
