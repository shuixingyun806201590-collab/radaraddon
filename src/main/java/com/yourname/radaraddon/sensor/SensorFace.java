package com.yourname.radaraddon.sensor;

/** Outward scatter face in body-local meters (offset from CoM). */
public final class SensorFace {
    public final double ox, oy, oz;
    public final double nx, ny, nz;
    public final double area;

    public SensorFace(double ox, double oy, double oz, double nx, double ny, double nz, double area) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-9) {
            this.nx = 1;
            this.ny = 0;
            this.nz = 0;
        } else {
            this.nx = nx / len;
            this.ny = ny / len;
            this.nz = nz / len;
        }
        this.area = Math.max(0.01, area);
    }
}
