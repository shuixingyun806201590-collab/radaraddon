package com.yourname.radaraddon.sensor;

public final class SensorJamSource {
    public final long shipId;
    public final double x, y, z;
    public final double power;
    public final double range;

    public SensorJamSource(long shipId, double x, double y, double z, double power, double range) {
        this.shipId = shipId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.power = Math.max(0, power);
        this.range = Math.max(1, range);
    }
}
