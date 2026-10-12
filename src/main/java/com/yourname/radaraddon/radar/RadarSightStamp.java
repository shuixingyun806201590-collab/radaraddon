package com.yourname.radaraddon.radar;

/** Shallow-recorded land column the kernel may use as cover. */
public final class RadarSightStamp {
    public final float x, y, z;

    public RadarSightStamp(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }
}
