package com.yourname.radaraddon.radar;

/** Radar origin → contact. */
public final class RadarSightContact {
    public static final byte PAINT = 0;
    public static final byte COAST = 1;
    public static final byte LOCK = 2;
    public static final byte FRIEND = 3;
    public static final byte MASKED = 4;
    public static final byte FOLD = 5;
    /** EP/GST 虚目标。新取值，不改包形。 */
    public static final byte DECOY = 6;
    /** EA 受害雷达。新取值，不改包形。 */
    public static final byte JAM = 7;

    public static final byte FLAG_MTI_NOTCH = 1;
    public static final byte FLAG_HDN = 2;
    public static final byte FLAG_LOOKDOWN = 4;

    public final float ox, oy, oz;
    public final float tx, ty, tz;
    public final byte kind;
    public final float snr;
    public final float pd;
    public final int coastAge;
    /** Closing radial speed, blocks/tick. */
    public final float vrBpt;
    public final byte flags;

    public RadarSightContact(float ox, float oy, float oz, float tx, float ty, float tz, byte kind) {
        this(ox, oy, oz, tx, ty, tz, kind, 0f, 0f, 0);
    }

    public RadarSightContact(float ox, float oy, float oz, float tx, float ty, float tz, byte kind,
                             float snr, float pd, int coastAge) {
        this(ox, oy, oz, tx, ty, tz, kind, snr, pd, coastAge, 0f, (byte) 0);
    }

    public RadarSightContact(float ox, float oy, float oz, float tx, float ty, float tz, byte kind,
                             float snr, float pd, int coastAge, float vrBpt, byte flags) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.tx = tx;
        this.ty = ty;
        this.tz = tz;
        this.kind = kind;
        this.snr = snr;
        this.pd = pd;
        this.coastAge = Math.max(0, coastAge);
        this.vrBpt = vrBpt;
        this.flags = flags;
    }

    public boolean mtiNotch() {
        return (flags & FLAG_MTI_NOTCH) != 0;
    }

    public boolean hdn() {
        return (flags & FLAG_HDN) != 0;
    }

    public boolean lookDown() {
        return (flags & FLAG_LOOKDOWN) != 0;
    }
}
