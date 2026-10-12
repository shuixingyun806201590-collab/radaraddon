package com.yourname.radaraddon.radar;

/** First kernel return / knife-edge sample. */
public final class RadarSightHit {
    public static final byte LAND = 0;
    public static final byte UNKNOWN = 1;
    public static final byte RIDGE = 2;
    /** Ground clutter splash along a pitched ray. */
    public static final byte CLUTTER = 3;
    /** EA sparkle around a jammed radar. 新取值，不改包形。 */
    public static final byte JAM_SPARK = 4;
    public static final byte SKIP = 5;
    public static final byte DUCT = 6;

    public final float ox, oy, oz;
    public final float hx, hy, hz;
    public final byte kind;
    /** Kernel ridgeClarity toward a probe at viz range (1 = clear). */
    public final float clarity;

    public RadarSightHit(float ox, float oy, float oz, float hx, float hy, float hz, byte kind) {
        this(ox, oy, oz, hx, hy, hz, kind, kind == UNKNOWN ? 1f : 0f);
    }

    public RadarSightHit(float ox, float oy, float oz, float hx, float hy, float hz, byte kind, float clarity) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.hx = hx;
        this.hy = hy;
        this.hz = hz;
        this.kind = kind;
        this.clarity = clarity;
    }
}
