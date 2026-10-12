package com.yourname.radaraddon.sensor;

/** Neutral 3-vector. No Minecraft types. */
public final class SensorVec3 {
    public final double x, y, z;

    public SensorVec3(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static final SensorVec3 ZERO = new SensorVec3(0, 0, 0);

    public double length() {
        return Math.sqrt(x * x + y * y + z * z);
    }

    public double lengthSqr() {
        return x * x + y * y + z * z;
    }

    public SensorVec3 add(double dx, double dy, double dz) {
        return new SensorVec3(x + dx, y + dy, z + dz);
    }

    public SensorVec3 scale(double s) {
        return new SensorVec3(x * s, y * s, z * s);
    }

    public double dist(SensorVec3 o) {
        double dx = x - o.x, dy = y - o.y, dz = z - o.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
